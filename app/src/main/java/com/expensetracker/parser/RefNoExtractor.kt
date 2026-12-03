package com.expensetracker.parser

/**
 * Bank reference number (UPI RRN, IMPS, NEFT/RTGS UTR, card RRN) from a message.
 * The same payment reported twice (SMS + app notification, or two SMS from
 * different banks) carries the same reference, so it is the strongest dedup key.
 *
 * Pure Kotlin; fixture-tested via `ref_no:` in sms_fixtures.
 */
object RefNoExtractor {

    private val PATTERNS = listOf(
        // "UPI:401234567890", "IMPS:612345678901", "NEFT:…"
        Regex("""(?i)\b(?:UPI|IMPS|NEFT|RTGS)\s*[:/-]\s*([A-Za-z0-9]{8,22})"""),
        // "UPI Ref No. 123", "Ref No 123", "Ref no.: 123", "Retrieval Ref No.123", "RRN 123", "UTR 123"
        Regex("""(?i)\b(?:ref(?:erence)?\.?\s*(?:no|number|id)?|rrn|utr(?:\s*no)?|txn\s*id|transaction\s*id)\s*[.:#-]*\s*([A-Za-z0-9]{8,22})\b"""),
        // "Ref No./XUTR/IDFB0000M0000000" (Central Bank NEFT)
        Regex("""(?i)\bref\.?\s*no\.?\s*/(?:[A-Za-z]{2,6}/)?([A-Za-z0-9]{8,22})"""),
        // "InfoRTGS*ICICR12025070800001"
        Regex("""(?i)\b(?:RTGS|NEFT)\*([A-Za-z0-9]{8,22})""")
    )

    fun extract(body: String): String? {
        for (re in PATTERNS) {
            val m = re.find(body) ?: continue
            val v = m.groupValues[1]
            // A reference must contain at least 6 digits (rules out words like "Retrieval").
            if (v.count(Char::isDigit) >= 6) return v.uppercase()
        }
        return null
    }
}
