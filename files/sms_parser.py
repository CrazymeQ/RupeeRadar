"""
Stage 1 parser: extracts structured data from Indian bank/UPI SMS.
Run BEFORE the ML classifier. The classifier only needs the merchant + raw text.

Returns: {
    "amount": float | None,
    "type": "debit" | "credit" | None,
    "account_last4": str | None,
    "merchant_raw": str | None,    # Cleaned merchant name
    "ref_no": str | None,
    "balance": float | None,
}
"""
import re
from typing import Optional, Dict, Any

# Trigger words to determine debit/credit
DEBIT_WORDS = re.compile(
    r"\b(debited|deducted|spent|sent|paid|withdrawn|purchase|"
    r"debit|payment of|trf to|transferred to|charged)\b",
    re.IGNORECASE,
)
CREDIT_WORDS = re.compile(
    r"\b(credited|received|deposited|refund|salary credit|cr by|"
    r"money received|credit alert)\b",
    re.IGNORECASE,
)

# Amount: handles Rs.123.45, INR 123, Rs 1,234.56
# Note: put unbounded [0-9]+ FIRST so 50000 doesn't get matched as 500
AMOUNT_RE = re.compile(
    r"(?:Rs\.?|INR|₹)\s?(\d+(?:,\d{3})*(?:\.\d{1,2})?)",
    re.IGNORECASE,
)

# Account last 4 digits
ACC_RE = re.compile(
    r"(?:a/c|acc(?:t|ount)?|card)\s*(?:no\.?\s*)?[*xX]+\s*(\d{4})",
    re.IGNORECASE,
)

# Reference number (UPI ref, txn id, etc.)
REF_RE = re.compile(
    r"(?:ref(?:erence)?\s*(?:no\.?|#)?|txn\s*id|upi\s*ref|utr)\s*[:.]?\s*(\d{6,})",
    re.IGNORECASE,
)

# Balance
BAL_RE = re.compile(
    r"(?:avl?\s*bal|balance|bal)\.?\s*[:.]?\s*(?:Rs\.?|INR)?\s*"
    r"(\d+(?:,\d{3})*(?:\.\d{1,2})?)",
    re.IGNORECASE,
)

# Merchant extraction: try common patterns, in order
MERCHANT_PATTERNS = [
    # "to MERCHANT@vpa" or "to MERCHANT on/via"
    re.compile(r"(?:to|@|towards)\s+([A-Z][A-Z0-9 &.\-']{2,40}?)(?:\s*@|\s+on\s|\s+via\s|\s+UPI|\s+Ref|\s+\(|\.|$)",
               re.IGNORECASE),
    # "at MERCHANT on" (card transactions)
    re.compile(r"\bat\s+([A-Z][A-Z0-9 &.\-']{2,40}?)\s+on\b", re.IGNORECASE),
    # "UPI/MERCHANT/REF" or "UPI/P2A/REF/MERCHANT" - merchant continues until next slash or end
    re.compile(r"UPI/(?:P2[AM]/)?(?:\d+/)?([A-Z][A-Z0-9 &.\-']{2,40}?)(?:/|\.|\s+Bal|\s+Ref|\s+Avl|$)", re.IGNORECASE),
    # "Info: MERCHANT" or "Info- UPI-MERCHANT"
    re.compile(r"Info[:\-]\s*(?:UPI[/\-])?([A-Z][A-Z0-9 &.\-']{2,40}?)(?:[/\-]|\.|\s+Bal|$)", re.IGNORECASE),
    # "Beneficiary: MERCHANT"
    re.compile(r"Beneficiary[:\s]+([A-Z][A-Z0-9 &.\-']{2,40}?)(?:\.|$)", re.IGNORECASE),
]

# Common false-positive merchant tokens to discard
JUNK_MERCHANTS = {
    "UPI", "REF", "BAL", "AVL", "BAL.", "AVAILABLE", "BALANCE", "CALL",
    "SMS", "BLOCK", "CUST", "ID", "INR", "RS", "BANK", "A/C", "AC",
    "VPA", "REF NO", "TXN ID", "PAID", "SENT", "DEBITED", "CREDITED",
    "ACCT", "ACCOUNT", "OUTLET", "TRANSACTION",
}


def _to_float(s: str) -> Optional[float]:
    try:
        return float(s.replace(",", ""))
    except (ValueError, AttributeError):
        return None


def _clean_merchant(m: str) -> Optional[str]:
    if not m:
        return None
    m = m.strip().rstrip(".,;:-/")
    # Strip leading/trailing junk tokens
    tokens = m.split()
    while tokens and tokens[0].upper() in JUNK_MERCHANTS:
        tokens.pop(0)
    while tokens and tokens[-1].upper() in JUNK_MERCHANTS:
        tokens.pop()
    if not tokens:
        return None
    cleaned = " ".join(tokens)
    if len(cleaned) < 2 or cleaned.isdigit():
        return None
    return cleaned


def parse_sms(sms: str) -> Dict[str, Any]:
    out = {
        "amount": None, "type": None, "account_last4": None,
        "merchant_raw": None, "ref_no": None, "balance": None,
    }

    # Type
    is_credit = bool(CREDIT_WORDS.search(sms))
    is_debit = bool(DEBIT_WORDS.search(sms))
    if is_credit and not is_debit:
        out["type"] = "credit"
    elif is_debit:
        out["type"] = "debit"

    # Amount - take the FIRST one (usually the transaction amount, not balance)
    am = AMOUNT_RE.search(sms)
    if am:
        out["amount"] = _to_float(am.group(1))

    # Account
    ac = ACC_RE.search(sms)
    if ac:
        out["account_last4"] = ac.group(1)

    # Ref no
    rf = REF_RE.search(sms)
    if rf:
        out["ref_no"] = rf.group(1)

    # Balance
    bl = BAL_RE.search(sms)
    if bl:
        out["balance"] = _to_float(bl.group(1))

    # Merchant - try patterns in order
    for pat in MERCHANT_PATTERNS:
        m = pat.search(sms)
        if m:
            cleaned = _clean_merchant(m.group(1))
            if cleaned:
                out["merchant_raw"] = cleaned
                break

    return out


# ---------- Quick test ----------
if __name__ == "__main__":
    tests = [
        "Sent Rs.450.00 From HDFC Bank A/C *1234 To SWIGGY BANGALORE On 12-May-25 Ref 123456789012 Not You? Call 18002586161",
        "Rs.2500 debited from a/c **9876 on 10-May-25 to VPA bpcl@paytm-merchant (UPI Ref no 987654321098). Avl bal: Rs.45000.00",
        "Acct XX5555 debited with Rs 149 on 05-May-25. Info: UPI/NETFLIX/123456789. Avl Bal: Rs 12000.50-ICICI Bank",
        "INR 50 debited towards SMS CHARGES from a/c XX2222 on 01-May-25. Bal: INR 8500.00",
        "Acct XX1111 credited with Rs.50000 on 09-May-25. Info: UPI/RAJESH KUMAR/555666777888.",
        "Spent Rs.3499 on AXIS Bank Card XX4444 at MYNTRA DESIGNS on 03-May-25. Avl Lmt: Rs.85000",
        "Rs 18000 debited from A/c XX3333 on 02-May-25 towards SIP HDFC MUTUAL FUND. Ref 111222333444",
    ]
    for t in tests:
        print(f"\nSMS: {t[:90]}...")
        for k, v in parse_sms(t).items():
            print(f"  {k:14s}: {v}")
