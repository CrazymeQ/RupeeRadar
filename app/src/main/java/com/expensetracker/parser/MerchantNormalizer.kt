package com.expensetracker.parser

/**
 * Turns a raw merchant string (and the message body) into a stable
 * `merchantKey` used by rules, aliases and the dictionary.
 *
 *  1. If the body carries a UPI VPA, its handle (before `@`) is the key
 *     candidate, cleaned of digits and gateway suffixes ("swiggy.rzp" → "swiggy").
 *     Generic QR / aggregator handles ("paytmqr…", "q1234…", "bharatpe…") are
 *     ignored in favour of the merchant text.
 *  2. Otherwise the merchant text is cleaned: lowercase, strip rail tokens
 *     (UPI/POS/IMPS/NEFT…), ref numbers, masked card digits, bank codes, city
 *     suffixes and legal suffixes; collapse whitespace.
 *  3. The candidate is resolved through [aliases] (exact, then the longest
 *     alias that is a whole-word prefix).
 *  4. Person-to-person payees are flagged: the VPA is a phone number, or the
 *     name looks like a person and [isKnownMerchant] doesn't know it.
 *
 * Pure Kotlin — fixture-tested in `MerchantNormalizerFixtureTest`.
 */
object MerchantNormalizer {

    data class Result(
        /** Lowercase key ("swiggy", "9876543210"), or null when nothing usable. */
        val key: String?,
        /** Human-friendly name for display ("Swiggy", "Rahul Sharma"). */
        val displayName: String?,
        /** Payment to an individual rather than a business. */
        val isP2p: Boolean
    )

    private val VPA = Regex("""(?i)\b([a-z0-9][a-z0-9._\-]{1,48})@([a-z][a-z0-9]{1,20})\b""")
    private val PHONE_HANDLE = Regex("""^(?:\+?91)?[6-9]\d{9}$""")

    /** Handle prefixes that identify a payment aggregator QR, not the merchant. */
    private val GENERIC_HANDLE = Regex(
        """^(paytmqr|paytm-?\d|q\d{5,}|bharatpe|gpay-?\d|mab\.|ombk|upiqr|phonepeqr|""" +
        """yespay|ezetap|pinelabs|mswipe|razorpayqr|bqr|sbipay|ibkpos|qr\d|stq)"""
    )

    /** Tokens dropped from VPA handles. */
    private val HANDLE_NOISE = setOf(
        "rzp", "razorpay", "payu", "pay", "payment", "payments", "upi", "store", "stores",
        "online", "order", "orders", "merchant", "in", "india", "ccavenue", "billdesk", "cf",
        "cashfree", "juspay", "paytm", "ybl", "axl", "ibl", "biz", "official", "app", "com", "www"
    )

    /** Tokens dropped from merchant text. */
    private val TEXT_NOISE = setOf(
        // rails / channels
        "upi", "pos", "imps", "neft", "rtgs", "ach", "nach", "ecom", "vps", "mmt", "bil", "onl",
        "txn", "trf", "transfer", "payment", "ref", "refno", "rrn", "via", "the",
        // bank codes & UPI handles
        "yesb", "hdfc", "hdfcbank", "icic", "icici", "sbin", "sbi", "utib", "axis", "kkbk", "kotak",
        "pytm", "ybl", "axl", "ibl", "okaxis", "oksbi", "okhdfcbank", "okicici", "apl", "axb",
        "barb", "pnb", "punb", "idfb", "indb", "fdrl", "airp", "jupiteraxis",
        // amounts / balances / dates / account words
        "rs", "inr", "avl", "avbl", "bal", "balance", "no", "ac", "acct", "to", "for",
        "jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "sept", "oct", "nov", "dec",
        // legal suffixes
        "pvt", "ltd", "private", "limited", "india", "technologies", "technology", "media",
        "llp", "inc", "pvtltd", "co"
    )

    private val CITIES = setOf(
        "bangalore", "bengaluru", "mumbai", "delhi", "new delhi", "gurgaon", "gurugram", "noida",
        "pune", "hyderabad", "chennai", "kolkata", "ahmedabad", "jaipur", "lucknow", "chandigarh",
        "indore", "kochi", "thane", "navi mumbai"
    )

    /** Results that name no merchant at all (old parser leftovers like "Debit", "FD NO"). */
    private val GENERIC_ONLY = setOf(
        "debit", "credit", "debited", "credited", "dispute", "null", "na", "unknown", "info",
        "fd", "rd", "card", "account", "bank", "f", "sh"
    )

    /** Words that mark a business, so the name is not a person. */
    private val BUSINESS_WORDS = setOf(
        "store", "stores", "mart", "enterprises", "enterprise", "traders", "trading", "shop",
        "services", "service", "cafe", "restaurant", "hotel", "medical", "medicals", "pharma",
        "pharmacy", "chemist", "foods", "food", "kitchen", "bakery", "agency", "agencies",
        "center", "centre", "hospital", "clinic", "petrol", "fuel", "motors", "electronics",
        "general", "kirana", "super", "market", "bazaar", "bazar", "dhaba", "sweets", "fashion",
        "garments", "jewellers", "salon", "studio", "travels", "tours", "academy", "school",
        "college", "solutions", "infotech", "systems", "industries", "company", "corporation",
        "bank", "finance", "insurance", "securities", "wallet", "recharge", "bill", "society",
        "milk", "dairy", "vegetables", "fruits", "provision", "provisions", "auto", "garage",
        "corp", "group", "ventures", "labs", "works", "international", "global", "digital",
        "retail", "logistics", "exports", "associates", "consultants", "builders", "realty"
    )

    private val PERSON_NAME = Regex("""^[a-z]{2,15}(?: [a-z]{1,15}){1,3}$""")

    fun normalize(
        rawMerchant: String?,
        body: String?,
        aliases: Map<String, String> = emptyMap(),
        isKnownMerchant: (String) -> Boolean = { false }
    ): Result {
        // ── 1. VPA handle ────────────────────────────────────────────────────
        val handle = body?.let { VPA.find(it)?.groupValues?.get(1)?.lowercase() }
            ?: rawMerchant?.let { VPA.find(it)?.groupValues?.get(1)?.lowercase() }

        if (handle != null && PHONE_HANDLE.matches(handle.substringBefore('.').substringBefore('-'))) {
            val phone = handle.substringBefore('.').substringBefore('-').takeLast(10)
            val textKey = cleanText(rawMerchant)?.takeIf { !it.all(Char::isDigit) && !PHONE_HANDLE.matches(it) }
            return Result(key = phone, displayName = textKey?.let(::titleCase) ?: phone, isP2p = true)
        }

        val handleKey = handle?.takeUnless { GENERIC_HANDLE.containsMatchIn(it) }?.let(::cleanHandle)
        val textKey   = cleanText(rawMerchant)

        // Prefer whichever resolves to something known; else the handle; else the text.
        val candidates = listOfNotNull(handleKey, textKey).distinct()
        val resolved = candidates.map { resolveAlias(it, aliases) }
        val key = resolved.firstOrNull { isKnownMerchant(it) } ?: resolved.firstOrNull()
            ?: return Result(null, rawMerchant?.trim()?.takeIf { it.isNotEmpty() }, false)

        val known  = isKnownMerchant(key) || key in aliases.values
        val isP2p  = !known && looksLikePerson(textKey ?: key)
        val display = if (isP2p) titleCase(textKey ?: key) else titleCase(key)
        return Result(key = key, displayName = display, isP2p = isP2p)
    }

    // ── Cleaning ─────────────────────────────────────────────────────────────

    /** "swiggy.rzp" → "swiggy", "zomato-order1" → "zomato", "netflix.upi" → "netflix". */
    fun cleanHandle(handle: String): String? {
        val tokens = handle.lowercase()
            .split('.', '-', '_')
            .map { it.trimEnd { c -> c.isDigit() } }
            .filter { it.length >= 2 && it !in HANDLE_NOISE && !it.all(Char::isDigit) }
        return tokens.joinToString(" ").trim().ifEmpty { null }
    }

    /** Cleans free-text merchant names. Returns null when nothing meaningful is left. */
    fun cleanText(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        var s = raw.lowercase()
        s = s.replace(Regex("""\S+@\S+"""), " ")                       // stray VPAs
        s = s.replace(Regex("""\b(?:x{2,}|\*{2,})\d{2,6}\b"""), " ")   // masked card / a/c
        s = s.replace(Regex("""[x*]{2,}\d*"""), " ")
        s = s.replace(Regex("""\b(?:ref|rrn|utr)\s*(?:no\.?)?\s*:?\s*\d+"""), " ")
        s = s.replace(Regex("""\d{3,}"""), " ")                         // ref numbers, ids
        s = s.replace(Regex("""[^a-z0-9& ]"""), " ")
        s = s.replace(Regex("""\s+"""), " ").trim()
        for (city in CITIES.sortedByDescending { it.length }) {
            if (s.endsWith(" $city")) s = s.removeSuffix(" $city").trim()
        }
        val tokens = s.split(' ').filter { it.isNotEmpty() && it !in TEXT_NOISE }
        val out = tokens.filter { !it.all(Char::isDigit) }
            .joinToString(" ").replace(Regex("""\s+"""), " ").trim()
        return out.takeIf { it.length >= 2 && it !in GENERIC_ONLY }
    }

    private fun resolveAlias(candidate: String, aliases: Map<String, String>): String {
        aliases[candidate]?.let { return it }
        val prefix = aliases.keys
            .filter { candidate.startsWith("$it ") }
            .maxByOrNull { it.length }
        return prefix?.let { aliases.getValue(it) } ?: candidate
    }

    private fun looksLikePerson(name: String): Boolean {
        if (!PERSON_NAME.matches(name)) return false
        return name.split(' ').none { it in BUSINESS_WORDS }
    }

    private fun titleCase(s: String): String =
        s.split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercaseChar() } }
}
