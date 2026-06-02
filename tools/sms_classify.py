#!/usr/bin/env python3
"""
One-time SMS classification using Ollama (llama3.2).

Usage:
    python3 tools/sms_classify.py

Requirements:
    - adb in PATH, device connected
    - Ollama running locally with llama3.2

Output:
    - classified_sms.json (local)
    - Pushed to /sdcard/Android/data/com.expensetracker/files/classified_sms.json
      (no extra Android permissions needed — app's own external files dir)

After running: open the app → Settings → "Import AI Classifications"
"""

import subprocess, json, hashlib, re, sys, time, os
from datetime import datetime, timezone
from typing import Optional
from urllib.request import urlopen, Request
from urllib.error import URLError

# ── Config ────────────────────────────────────────────────────────────────────

OLLAMA_URL   = "http://localhost:11434/api/generate"
MODEL        = "llama3.2"
LOOKBACK_DAYS = 365
OUTPUT_FILE  = "classified_sms.json"
DEVICE_PATH  = "/sdcard/Android/data/com.expensetracker/files/classified_sms.json"

CATEGORIES = [
    "Food", "Groceries", "Rent", "Utilities", "Transport",
    "Shopping", "Entertainment", "Health", "Investment",
    "Family", "Salary", "Refund", "Other"
]

# ── Quick pre-filter (skip obvious non-transactions before hitting Ollama) ────

_HAS_AMOUNT_RE  = re.compile(r'(?:Rs\.?|INR|₹)\s*[\d,]+', re.IGNORECASE)
_KNOWN_BANKS_RE = re.compile(
    r'(HDFC|ICICI|SBI|AXIS|KOTAK|PNB|BOB|CANARA|UNION|IDFC|YES.?BANK|'
    r'INDUSIND|FEDERAL|KARUR|SOUTH.?INDIAN|UCO|BANDHAN|'
    r'PAYTM|GPAY|PHONEPE|BHIM|UPI|NACH|NEFT|IMPS|RTGS)',
    re.IGNORECASE
)

# Mirrors IRRELEVANT_SUBSTRINGS from DirectionClassifier.kt
IRRELEVANT_SUBS = [
    "otp","one time password","one-time password","verification code",
    "do not share","do not disclose",
    "click here","promo code","offer valid","coupon","use code",
    "flexipay","enjoy zero processing",
    "get flat","flat off","flat discount","% off",
    "save rs","save ₹","save upto","save up to",
    "cashback offer","win rs","win ₹","earn rs","earn ₹",
    "upto rs","upto ₹","up to rs","up to ₹",
    "shop now","order now","book now","apply now",
    "limited time","limited offer","exclusive offer","special offer",
    "download app","install app",
    "refer and earn","refer a friend",
    "congratulations","you have won","lucky winner",
    "activate now","subscribe now",
    "reward points","reward rs","reward ₹",
    "discount of rs","discount of ₹",
    "off on your next","off on min",
    "t&c apply","tnc apply","terms apply",
    "will expire","is expiring","expiring on","expires on",
    "plan expire","validity expire","expiry date","before it expires",
    "recharge reminder","reminder to recharge","recharge now",
    "please recharge","recharge to avoid","recharge to continue",
    "recharge due","due for renewal","last date to recharge",
    "recharge before","prepaid plan","prepaid pack",
    "will be debited","to be debited","scheduled debit",
    "bill is due","bill due on","emi is due","emi due on",
    "minimum amount due","minimum due","due date is","due date:",
    "payment due on","pay your bill","pay now to avoid",
    "kindly pay","please pay",
    "traded value","trade confirmation","trading account","contract note",
    "digital rupee",
    "insufficient balance","account blocked",
    "service suspended","service interrupted","low balance alert",
]

DEBIT_SUBS = [
    "debited","debit","spent","paid","payment done","payment successful",
    "successfully paid","purchase","purchased","charged","withdrawn",
    "withdrawal","deducted","you paid","sent to","transferred to",
    "auto-debited","auto debited","auto debit","mandate executed",
    "transaction successful","txn successful",
]

CREDIT_SUBS = [
    "credited","received","money received","amount received","funds received",
    "refund","cashback","reversed","deposited","added to","you received",
    "salary","salary credit","transferred to your","payment received",
    "credit alert","credit of rs","credit of ₹",
    # bare "credit" intentionally omitted — falsely matches "Credit Card"
]

# Devanagari Unicode range (Hindi script)
_DEVANAGARI_RE = re.compile(r'[\u0900-\u097F]')

NO_KEYWORD_REMINDER = [
    "due on","due by","due date","expir","reminder","renewal",
    "alert: your","alert: dear",
]

def quick_skip(body: str, sender: str) -> bool:
    """Return True if the message is obviously not a bank transaction."""
    if len(body) < 15:
        return True
    lower = body.lower()
    # Must have a currency amount OR come from a known bank/UPI sender
    if not _HAS_AMOUNT_RE.search(body) and not _KNOWN_BANKS_RE.search(sender):
        return True
    # Hard IRRELEVANT patterns
    if any(p in lower for p in IRRELEVANT_SUBS):
        return True
    # Hindi/Devanagari with no transaction keyword → telecom reminder
    debit_match  = any(p in lower for p in DEBIT_SUBS)
    credit_match = any(p in lower for p in CREDIT_SUBS)
    if not debit_match and not credit_match:
        if _DEVANAGARI_RE.search(body):
            return True
        if any(p in lower for p in NO_KEYWORD_REMINDER):
            return True
    return False


PROMPT_TEMPLATE = """\
Classify this Indian bank/UPI SMS. Output valid JSON only, no explanation.

Sender: {sender}
Message: {body}

Rules:
- is_transaction=true ONLY if money already moved right now (debited/credited/paid/received)
- is_transaction=false for: reminders, alerts, OTP, recharge reminders, bill due notices, statements, balance updates
- direction: "debit" (money left the user) or "credit" (money came to user)
- amount: the TRANSACTION amount as a number — NOT balance, NOT outstanding, NOT available balance
- merchant: the shop/service/person paid or received from (null if bank transfer between own accounts)
- account_tail: last 4 digits of the card/account number if shown, else null
- category choices and when to use them:
    Food=restaurants/cafes/food delivery, Groceries=supermarket/kirana,
    Rent=rent/housing payments, Utilities=electricity/gas/water/phone bill paid,
    Transport=cab/metro/fuel/toll, Shopping=retail/ecommerce/clothing,
    Entertainment=movies/streaming/gaming, Health=hospital/pharmacy/doctor,
    Investment=stocks/MF/SIP/insurance premium, Family=to family members,
    Salary=salary/income CREDITED to account (not debited),
    Refund=refund/cashback CREDITED, Other=anything else

JSON response:"""

# ── SMS extraction ─────────────────────────────────────────────────────────────

def adb_shell(cmd: str, timeout=30) -> str:
    """Run a command via `adb shell '<cmd>'`."""
    result = subprocess.run(['adb', 'shell', cmd],
                            capture_output=True, text=True, timeout=timeout)
    return result.stdout

def pull_sms() -> list[dict]:
    """Pull SMS inbox via adb. Handles multiline bodies correctly."""
    cutoff = int(time.time() * 1000) - LOOKBACK_DAYS * 86_400_000

    # No --where filter: the SMS content provider ignores it on many devices.
    # We do the date filter ourselves.
    raw = adb_shell(
        "content query --uri content://sms/inbox "
        "--projection _id,address,body,date "
        "--sort 'date DESC'"
    )

    # Group lines into per-row blocks (each block starts with "Row:")
    blocks: list[str] = []
    current: list[str] = []
    for line in raw.splitlines():
        if re.match(r'^Row:\s*\d+', line):
            if current:
                blocks.append('\n'.join(current))
            current = [line]
        else:
            current.append(line)
    if current:
        blocks.append('\n'.join(current))

    rows = []
    for block in blocks:
        row = _parse_block(block)
        if row and row['date'] >= cutoff:
            rows.append(row)
    return rows

def _parse_block(block: str) -> Optional[dict]:
    """
    Parse a (possibly multiline) content-query block.

    Format (first line):
        Row: N _id=X, address=Y, body=Z...   (body may continue on following lines)
    The LAST occurrence of ', date=<digits>' on the first line ends the record.
    """
    lines = block.splitlines()
    if not lines:
        return None

    first = lines[0]
    # Strip leading "Row: N "
    first = re.sub(r'^Row:\s*\d+\s+', '', first)

    # date is always at the end of the first line
    date_m = re.search(r',\s*date=(\d+)\s*$', first)
    if not date_m:
        return None
    date_val = int(date_m.group(1))
    before_date = first[:date_m.start()]

    body_tag = ', body='
    body_idx = before_date.find(body_tag)
    if body_idx == -1:
        return None

    # Body on first line + any continuation lines
    body_first_line = before_date[body_idx + len(body_tag):]
    continuation    = lines[1:]          # lines after the first belong to the body
    body = body_first_line + ('\n' + '\n'.join(continuation) if continuation else '')

    id_addr = before_date[:body_idx]
    id_m = re.match(r'_id=(\d+),\s*address=(.*)', id_addr)
    if not id_m:
        return None

    return {
        'id':      int(id_m.group(1)),
        'address': id_m.group(2).strip(),
        'body':    body.strip(),
        'date':    date_val,
    }

# ── Ollama classification ──────────────────────────────────────────────────────

def classify(body: str, sender: str) -> Optional[dict]:
    prompt = PROMPT_TEMPLATE.format(
        sender=sender or 'unknown',
        body=body.replace('"', "'").replace('\n', ' ')[:500],
        categories=', '.join(CATEGORIES)
    )
    payload = json.dumps({
        "model":   MODEL,
        "prompt":  prompt,
        "stream":  False,
        "format":  "json",
        "options": {"temperature": 0, "num_predict": 256}
    }).encode()

    try:
        req = Request(OLLAMA_URL, data=payload,
                      headers={"Content-Type": "application/json"})
        with urlopen(req, timeout=45) as resp:
            data = json.loads(resp.read())
            text = data.get("response", "").strip()
            # Ollama sometimes wraps in markdown fences
            text = re.sub(r'^```json\s*', '', text)
            text = re.sub(r'\s*```$', '', text)
            return json.loads(text)
    except (URLError, json.JSONDecodeError, KeyError) as e:
        print(f"    ⚠ Ollama: {e}", file=sys.stderr)
        return None

# ── Hash (must match HashComputer.kt exactly) ─────────────────────────────────

def compute_hash(amount: float, occurred_at: int,
                 account_tail: Optional[str], merchant: Optional[str]) -> str:
    minute_bucket = occurred_at // 60_000
    s = "{:.2f}|{}|{}|{}".format(
        amount,
        minute_bucket,
        (account_tail or '').strip(),
        (merchant or '').strip().lower()
    )
    return hashlib.sha256(s.encode('utf-8')).hexdigest()

# ── Main ───────────────────────────────────────────────────────────────────────

def main():
    # Sanity-check Ollama
    try:
        with urlopen("http://localhost:11434/api/tags", timeout=5) as r:
            r.read()
    except Exception:
        print("ERROR: Ollama is not running. Start it with: ollama serve")
        sys.exit(1)

    print(f"Pulling SMS (last {LOOKBACK_DAYS} days) from device…")
    sms_list = pull_sms()
    if not sms_list:
        print("No SMS found. Is the device connected? (adb devices)")
        sys.exit(1)
    print(f"Found {len(sms_list)} messages\n")

    transactions = []
    n_skip = 0

    for i, sms in enumerate(sms_list):
        prefix = f"[{i+1:4}/{len(sms_list)}] {sms['address'][:20]:<22}"
        sys.stdout.write(prefix)
        sys.stdout.flush()

        if quick_skip(sms['body'], sms['address']):
            print(" skip (pre-filter)")
            n_skip += 1
            continue

        result = classify(sms['body'], sms['address'])
        if result is None:
            print(" ERROR — skipped")
            n_skip += 1
            continue

        if not result.get('is_transaction'):
            print(" skip")
            n_skip += 1
            continue

        try:
            amount = float(result['amount'])
        except (TypeError, ValueError, KeyError):
            print(" skip (no amount)")
            n_skip += 1
            continue

        if amount <= 0:
            print(" skip (amount ≤ 0)")
            n_skip += 1
            continue

        direction    = str(result.get('direction') or 'debit').lower()
        merchant     = result.get('merchant') or None
        account_tail = result.get('account_tail') or None
        category     = result.get('category') or 'Other'
        if category not in CATEGORIES:
            category = 'Other'

        tx_hash = compute_hash(amount, sms['date'], account_tail, merchant)

        transactions.append({
            "raw_source":   "SMS",
            "raw_sender":   sms['address'],
            "raw_body":     sms['body'],
            "amount":       amount,
            "currency":     "INR",
            "occurred_at":  sms['date'],
            "merchant":     merchant,
            "account_tail": account_tail,
            "is_expense":   direction == 'debit',
            "category_name": category,
            "confidence":   0.95,
            "needs_review": False,
            "hash":         tx_hash
        })
        dir_label = "DEBIT " if direction == 'debit' else "CREDIT"
        print(f" {dir_label}  ₹{amount:<10.2f}  {merchant or '':25}  [{category}]")

    print(f"\n{'─'*60}")
    print(f"  Transactions : {len(transactions)}")
    print(f"  Skipped      : {n_skip}")
    print(f"{'─'*60}\n")

    output = {
        "version":       1,
        "classified_at": datetime.now(timezone.utc).isoformat(),
        "model":         MODEL,
        "transactions":  transactions
    }

    with open(OUTPUT_FILE, 'w', encoding='utf-8') as f:
        json.dump(output, f, indent=2, ensure_ascii=False)
    print(f"Written → {OUTPUT_FILE}")

    # Push to device (app's own external files dir — no extra permissions needed)
    print("Pushing to device…")
    subprocess.run(['adb', 'shell',
                    'mkdir -p /sdcard/Android/data/com.expensetracker/files'],
                   capture_output=True)
    r = subprocess.run(['adb', 'push', OUTPUT_FILE, DEVICE_PATH],
                       capture_output=True, text=True)
    if r.returncode == 0:
        print("✓ Pushed to device")
        print("\nNext: open the app → Settings → 'Import AI Classifications'")
    else:
        print(f"Push failed: {r.stderr}")
        print(f"You can manually push with:\n  adb push {OUTPUT_FILE} {DEVICE_PATH}")

if __name__ == '__main__':
    main()
