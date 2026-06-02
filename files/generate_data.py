"""
Synthetic training data generator for Indian UPI/Bank SMS expense classifier.
Generates realistic SMS variations across 10 categories and major Indian banks.
"""
import random
import csv
import json
from itertools import product

random.seed(42)

# ==========================================================================
# MERCHANT DICTIONARY - directly usable for rule-based lookup AND ML training
# ==========================================================================
MERCHANTS = {
    "Food": [
        # Food delivery
        "SWIGGY", "SWIGGY BANGALORE", "SWIGGY INSTAMART", "ZOMATO", "ZOMATO ONLINE",
        "ZOMATO PVT LTD", "BLINKIT", "ZEPTO", "DUNZO", "EATSURE", "FAASOS", "FRESHMENU",
        "BOX8", "REBEL FOODS", "BEHROUZ BIRYANI", "OVENSTORY",
        # QSR/Chains often used as food
        "DOMINOS", "DOMINOS PIZZA", "PIZZA HUT", "MCDONALDS", "MCD", "KFC INDIA",
        "BURGER KING", "SUBWAY", "WOW MOMO", "HALDIRAMS", "BIKANERVALA",
    ],
    "Dining": [
        # Sit-down restaurants, cafes, bars
        "BARBEQUE NATION", "MAINLAND CHINA", "SOCIAL", "TGIF", "TGI FRIDAYS",
        "OLIVE BISTRO", "FARZI CAFE", "STARBUCKS", "STARBUCKS COFFEE", "CAFE COFFEE DAY",
        "CCD", "BLUE TOKAI", "THIRD WAVE COFFEE", "CHAI POINT", "CHAYOS",
        "TOIT BREWPUB", "BEER CAFE", "HARD ROCK CAFE", "BIG CHILL", "PAPER BOAT COLLECTIVE",
        "ABSOLUTE BARBECUE", "BEHROUZ", "PUNJAB GRILL", "COPPER CHIMNEY",
        "SAVERA RESTAURANT", "PARADISE BIRYANI", "SHAH GHOUSE", "BAWARCHI", "PISTA HOUSE",
        "RAYALASEEMA RUCHULU", "MEHFIL RESTAURANT", "OHRI'S", "JONATHAN'S KITCHEN",
        "FLECHAZO", "ABSOLUTE BBQ", "PRASADAM",
    ],
    "Fuel": [
        "BPCL", "HPCL", "IOCL", "INDIAN OIL", "BHARAT PETROLEUM", "HINDUSTAN PETROLEUM",
        "SHELL", "SHELL INDIA", "RELIANCE PETROLEUM", "RELIANCE BP", "NAYARA ENERGY",
        "ESSAR OIL", "JIO BP", "IOC RETAIL", "BHARAT GAS", "HP PETROL PUMP",
        "INDIAN OIL CORP", "BPCL FILLING STATION", "HPCL OUTLET", "IOCL PETROL PUMP",
        "SAI PETROLEUM", "BALAJI FILLING STATION", "SRI VENKATESWARA FUELS",
        "ANNAPURNA PETROLEUM", "VIJAYA PETROLEUM",
    ],
    "Grocery": [
        "BIGBASKET", "BIG BASKET", "BB DAILY", "BBNOW", "DMART", "D-MART", "AVENUE SUPERMARTS",
        "RELIANCE FRESH", "RELIANCE SMART", "RELIANCE RETAIL", "MORE SUPERMARKET",
        "MORE RETAIL", "SPENCERS RETAIL", "STAR BAZAAR", "NATURES BASKET", "JIOMART",
        "JIO MART", "GROFERS", "AMAZON FRESH", "FLIPKART SUPERMART", "EASYDAY",
        "HERITAGE FRESH", "RATNADEEP", "Q MART", "VIJETHA SUPERMARKET", "PURE-O-NATURALS",
        "ORGANIC INDIA", "24 SEVEN", "SUGUNA DAILY FRESH", "KARACHI BAKERY",
    ],
    "Shopping": [
        # E-commerce
        "AMAZON", "AMAZON PAY", "AMAZON IN", "AMAZON SELLER SERVICES", "FLIPKART",
        "FLIPKART INTERNET", "MYNTRA", "AJIO", "MEESHO", "NYKAA", "NYKAA FASHION",
        "TATA CLIQ", "SNAPDEAL", "FIRSTCRY", "PEPPERFRY", "URBAN LADDER", "IKEA",
        # Fashion & apparel
        "H&M", "ZARA", "UNIQLO", "MAX FASHION", "WESTSIDE", "PANTALOONS", "LIFESTYLE",
        "SHOPPERS STOP", "RELIANCE TRENDS", "FBB", "CENTRAL", "BRAND FACTORY",
        "DECATHLON", "PUMA", "NIKE", "ADIDAS", "ALLEN SOLLY", "PETER ENGLAND", "VAN HEUSEN",
        "RAYMOND", "JOCKEY",
        # Electronics
        "CROMA", "RELIANCE DIGITAL", "VIJAY SALES", "BAJAJ ELECTRONICS", "POORVIKA MOBILES",
        "SANGEETHA MOBILES", "APPLE STORE",
    ],
    "Healthcare": [
        # Hospitals
        "APOLLO HOSPITALS", "APOLLO PHARMACY", "MAX HOSPITAL", "FORTIS HOSPITAL",
        "MEDANTA", "AIIMS", "MANIPAL HOSPITAL", "NARAYANA HEALTH", "CARE HOSPITALS",
        "KIMS HOSPITAL", "YASHODA HOSPITAL", "CONTINENTAL HOSPITAL", "STAR HOSPITAL",
        "ASTER HOSPITAL", "RAINBOW CHILDRENS HOSPITAL", "AIG HOSPITAL",
        # Pharmacy & Medical
        "1MG", "TATA 1MG", "PHARMEASY", "NETMEDS", "MEDPLUS", "WELLNESS FOREVER",
        "MEDLIFE", "GUARDIAN PHARMACY", "FRANK ROSS PHARMACY",
        # Diagnostics & Telemedicine
        "PRACTO", "DOCSAPP", "LYBRATE", "CULT FIT", "CULT.FIT", "HEALTHIFYME",
        "DR LAL PATHLABS", "METROPOLIS HEALTHCARE", "SRL DIAGNOSTICS", "VIJAYA DIAGNOSTIC",
        "THYROCARE", "REDCLIFFE LABS", "PHARMEASY DIAGNOSTICS",
    ],
    "Entertainment": [
        # OTT
        "NETFLIX", "NETFLIX COM", "AMAZON PRIME", "PRIME VIDEO", "DISNEY HOTSTAR",
        "HOTSTAR", "SONY LIV", "SONYLIV", "ZEE5", "JIOCINEMA", "JIO CINEMA", "VOOT",
        "AHA VIDEO", "MX PLAYER", "ALT BALAJI", "DISCOVERY PLUS", "APPLE TV",
        # Music & Audio
        "SPOTIFY", "GAANA", "JIOSAAVN", "WYNK MUSIC", "YOUTUBE PREMIUM", "YOUTUBE MUSIC",
        "AUDIBLE",
        # Movies & Events
        "BOOKMYSHOW", "BMS", "PVR CINEMAS", "PVR LTD", "INOX LEISURE", "INOX MOVIES",
        "CINEPOLIS", "MIRAJ CINEMAS", "ASIAN CINEMAS", "PRASADS MULTIPLEX",
        # Gaming
        "STEAM", "STEAMGAMES", "PLAYSTATION", "SONY PLAYSTATION", "XBOX", "EPIC GAMES",
        "GOOGLE PLAY", "APP STORE", "DREAM11", "MPL", "RUMMY CIRCLE", "ROBLOX",
    ],
    "Investment": [
        # Brokers
        "ZERODHA", "ZERODHA BROKING", "GROWW", "NEXTBILLION TECHNOLOGY", "UPSTOX",
        "RKSV SECURITIES", "ANGEL ONE", "ANGEL BROKING", "ICICI DIRECT", "ICICIDIRECT",
        "HDFC SECURITIES", "KOTAK SECURITIES", "SBI SECURITIES", "AXIS DIRECT",
        "SHAREKHAN", "MOTILAL OSWAL", "5PAISA", "IIFL SECURITIES",
        # Mutual Funds & SIP
        "SIP REGISTRATION", "MUTUAL FUND", "BSE STAR MF", "NSE MF", "MF INVESTMENT",
        "HDFC MUTUAL FUND", "SBI MUTUAL FUND", "ICICI PRUDENTIAL", "AXIS MUTUAL FUND",
        "NIPPON INDIA MF", "ADITYA BIRLA SUN LIFE", "KOTAK MAHINDRA MF",
        # Crypto & Gold
        "COINDCX", "COINSWITCH", "WAZIRX", "ZEBPAY", "MMTC PAMP", "SAFEGOLD",
        "GULLAK", "JAR APP", "INDMONEY", "INDMONEY SAVE", "SMALLCASE", "PAYTM MONEY",
        # Insurance (treated as investment)
        "LIC OF INDIA", "HDFC LIFE", "ICICI PRU LIFE", "SBI LIFE", "MAX LIFE INSURANCE",
        "POLICYBAZAAR", "ACKO",
    ],
    "Transfer": [
        # P2P transfer indicators - usually personal names or generic transfers
        "NEFT TRANSFER", "IMPS TRANSFER", "UPI TRANSFER", "FUND TRANSFER",
        "RAHUL SHARMA", "PRIYA PATEL", "AMIT KUMAR", "SNEHA REDDY", "VIKRAM SINGH",
        "ANJALI GUPTA", "SURESH RAO", "DEEPIKA NAIR", "ARJUN MEHTA", "POOJA VERMA",
        "RAVI TEJA", "KIRAN KUMAR", "LAKSHMI DEVI", "VENKAT REDDY", "SAI PRASAD",
        "MANOJ TIWARI", "NEHA AGARWAL", "ROHIT YADAV", "SWATI MISHRA", "ASHOK PILLAI",
        "FAMILY TRANSFER", "SELF TRANSFER", "OWN ACCOUNT", "SALARY CREDIT", "REFUND",
        "REIMBURSEMENT",
    ],
    "Bank charges": [
        # These are generated differently - bank-imposed fees
        "SMS CHARGES", "SMS ALERT CHARGES", "ATM WITHDRAWAL CHARGE", "ATM TXN CHARGE",
        "DEBIT CARD AMC", "DEBIT CARD ANNUAL FEE", "ACCOUNT MAINTENANCE CHARGE",
        "MIN BALANCE CHARGE", "NON MAINTENANCE CHARGE", "NEFT CHARGES", "IMPS CHARGES",
        "RTGS CHARGES", "CHEQUE BOUNCE CHARGE", "CHQ RETURN CHARGE", "LATE PAYMENT FEE",
        "GST ON CHARGES", "PROCESSING FEE", "OD INTEREST", "OVERDRAFT CHARGES",
        "CARD REPLACEMENT FEE", "STATEMENT CHARGES", "DD CHARGES", "ECS RETURN CHARGE",
        "ANNUAL MAINTENANCE FEE",
    ],
}

# Common UPI VPA suffixes - very useful for the merchant detection
VPA_SUFFIXES = {
    "Food": ["@hdfcbank", "@okhdfcbank", "@paytm", "@ybl", "@axl", "@ibl"],
    "Generic_merchant": ["@paytm-merchant", "@hdfcbank", "@okaxis", "@okicici",
                        "@okhdfcbank", "@oksbi", "@ybl", "@axl", "@ibl", "@upi",
                        "@axisbank", "@kotak", "@idfcbank", "@yesbank"],
    "P2P": ["@oksbi", "@okhdfcbank", "@okaxis", "@okicici", "@ybl", "@paytm", "@axl"],
}

# Banks and their typical SMS sender IDs (for reference, not used in body)
BANKS = ["HDFC", "SBI", "ICICI", "AXIS", "KOTAK", "YES BANK", "INDUSIND",
         "PNB", "BOB", "CANARA", "IDFC FIRST", "FEDERAL", "RBL", "AU BANK"]

# ==========================================================================
# SMS TEMPLATES - real-world variations across banks
# Placeholders: {amt}, {merchant}, {acc}, {date}, {ref}, {bal}, {vpa}, {time}
# ==========================================================================

# DEBIT templates (UPI, Card, NEFT/IMPS) - used for category transactions
DEBIT_TEMPLATES = [
    # HDFC style
    "Sent Rs.{amt} From HDFC Bank A/C *{acc} To {merchant} On {date} Ref {ref} Not You? Call 18002586161/SMS BLOCK UPI to 7308080808",
    "Rs.{amt} debited from a/c **{acc} on {date} to VPA {merchant}{vpa} (UPI Ref no {ref}). Avl bal: Rs.{bal}",
    "Update! Rs.{amt} debited from HDFC Bank A/c XX{acc} on {date} to {merchant}. Bal Rs.{bal}",
    "INR {amt} debited from A/c **{acc} on {date} towards {merchant}. UPI Ref: {ref}",

    # SBI style
    "Dear SBI User, A/c X{acc}-debited by Rs.{amt} on {date} transfer to {merchant} Ref No {ref}. If not done by you, fwd this SMS to 9223008333 or call 1800111109",
    "Dear Customer, Rs.{amt} debited frm A/c X{acc} on {date} to {merchant} (UPI/{ref}). Avl Bal Rs.{bal}-SBI",
    "Your A/c XXXX{acc} debited INR {amt} on {date} txn ID {ref} to {merchant}. Bal Rs.{bal}",

    # ICICI style
    "ICICI Bank Acct XX{acc} debited for Rs {amt} on {date}; {merchant} credited. UPI:{ref}. Call 18002662 for dispute or SMS BLOCK 29 to 9215676766.",
    "Acct XX{acc} debited with Rs {amt} on {date}. Info: UPI/{merchant}/{ref}. Avl Bal: Rs {bal}-ICICI Bank",
    "Dear Customer, Acct XX{acc} debited Rs.{amt} on {date}; {merchant} credited. UPI/{ref}.",

    # Axis Bank
    "INR {amt} debited from A/c no. XX{acc} on {date} {time}. Info- UPI/P2A/{ref}/{merchant}. Avl Bal- INR {bal}. SMS BLOCKUPI Cust ID to 9951860002 to block UPI - Axis Bank",
    "Spent Rs.{amt} on AXIS Bank Card XX{acc} at {merchant} on {date}. Avl Lmt: Rs.{bal}. SMS BLOCK 271 to 919951860002 if not done by you.",
    "Thx for using Axis Bank A/c XX{acc} for Rs.{amt} on {date} to {merchant}. UPI Ref: {ref}",

    # Kotak
    "Sent Rs.{amt} from Kotak Bank AC X{acc} to {merchant} on {date}. UPI Ref {ref}. Not you, kotak.com/fraud",
    "Rs {amt} debited from Kotak A/c x{acc} & UPI Ref no: {ref} sent to {merchant}{vpa} on {date}-Kotak Bank",
    "Dear Customer, your A/c X{acc} is debited with INR {amt} on {date}. Info: UPI/{merchant}.",

    # Yes Bank
    "INR {amt} debited from YES BANK A/C *{acc} on {date} towards UPI/{ref}/{merchant}. Bal: INR {bal}",
    "Yes Bank: Rs.{amt} debited a/c X{acc} on {date} via UPI to {merchant}. Ref {ref}",

    # IndusInd
    "Acct XX{acc} debited Rs.{amt} on {date} to {merchant}; UPI Ref {ref}. Bal Rs.{bal}-INDUSIND",
    "INR {amt} debited from a/c **{acc} on {date} info UPI-{merchant}-{ref}. IndusInd",

    # PNB / BoB / Canara - Public sector style (more terse)
    "Ac X{acc} debited Rs.{amt} on {date} TRF TO {merchant} REF {ref} BAL Rs.{bal}- PNB",
    "BOB-Rs {amt} dr from A/C X{acc} dt {date} ref {ref} {merchant}. Bal {bal}",
    "Canara Bank: A/c X{acc} debited Rs.{amt} on {date} UPI/{merchant}/{ref}",
    "Union Bank- A/c X{acc} dr INR {amt} on {date} to {merchant} UPI/{ref} Bal {bal}",

    # IDFC First
    "Money Sent! Rs {amt} from IDFC FIRST Bank A/c XX{acc} to {merchant} on {date}. Ref: {ref}",
    "Rs.{amt} debited from your IDFC FIRST a/c X{acc} on {date} via UPI. Beneficiary: {merchant}.",

    # Federal Bank / RBL / AU
    "Federal Bank: Rs.{amt} debited from A/c X{acc} on {date} via UPI to {merchant}. Ref {ref}",
    "RBL Bank: Rs {amt} debited from A/C XX{acc} on {date} to {merchant} (UPI Ref {ref})",
    "AU Bank: A/c X{acc} debited Rs.{amt} on {date} info {merchant} UPI/{ref}",

    # Card payments (less UPI-specific)
    "Thank you for using your card ending {acc} for Rs {amt} at {merchant} on {date}. Avl Bal Rs {bal}.",
    "Rs.{amt} spent on Credit Card XX{acc} at {merchant} on {date}. Available limit Rs.{bal}",
    "Your HDFC Credit Card XX{acc} was used for Rs.{amt} at {merchant} on {date}. Not you? Call 18002586161",
    "Alert: Rs.{amt} debited via debit card XX{acc} at {merchant} on {date}. Bal Rs.{bal}",

    # E-mandate / Auto debit (often subscriptions)
    "Rs.{amt} will be debited from your A/c XX{acc} on {date} towards auto pay to {merchant}. To stop, visit netbanking.",
    "Auto-debit: Rs.{amt} debited from A/c X{acc} on {date} for {merchant} subscription. Ref {ref}",
    "E-mandate: Rs.{amt} debited from a/c XX{acc} for {merchant} on {date}. UMN {ref}",

    # Generic UPI app messages (PhonePe, GPay, Paytm)
    "You paid Rs.{amt} to {merchant} via UPI on {date}. UPI transaction ID: {ref}",
    "Payment of Rs.{amt} to {merchant} successful. UPI Ref No: {ref}. {date}",
    "Paid Rs.{amt} to {merchant}{vpa} on {date}. UTR: {ref}",
    "Sent Rs.{amt} to {merchant} via PhonePe on {date}. Txn ID {ref}",
    "Rs.{amt} paid to {merchant} via Google Pay on {date}",
    "You paid Rs.{amt} to {merchant} from Paytm UPI on {date}. UPI Ref {ref}",
]

# CREDIT templates (received money - usually transfer or refund or salary)
CREDIT_TEMPLATES = [
    "Rs.{amt} credited to A/c **{acc} on {date} from {merchant}. Ref {ref}. Avl Bal: Rs.{bal}",
    "Dear Customer, Rs.{amt} credited to a/c X{acc} on {date} by {merchant} (UPI/{ref}). Bal Rs.{bal}-SBI",
    "Received Rs.{amt} in HDFC Bank A/C XX{acc} on {date} from VPA {merchant}{vpa} (UPI Ref {ref})",
    "Acct XX{acc} credited with Rs.{amt} on {date}. Info: UPI/{merchant}/{ref}. Avl Bal: Rs.{bal}-ICICI",
    "INR {amt} credited to A/c no. XX{acc} on {date}. Info- UPI/P2A/{ref}/{merchant}. Avl Bal- INR {bal} - Axis Bank",
    "You have received Rs.{amt} from {merchant} via UPI on {date}. UPI Ref: {ref}",
    "Salary credit of Rs.{amt} to A/c XX{acc} on {date} from {merchant}. Bal Rs.{bal}",
    "Money received! Rs.{amt} credited to your a/c XX{acc} from {merchant} on {date}",
    "Refund of Rs.{amt} credited to A/c XX{acc} on {date} from {merchant}. Ref {ref}",
    "Credit Alert: Rs.{amt} received in A/c X{acc} from {merchant} on {date}-Kotak",
]

# BANK CHARGES templates - distinct format
BANK_CHARGE_TEMPLATES = [
    "Rs.{amt} debited from A/c XX{acc} on {date} towards {merchant}. Avl Bal Rs.{bal}",
    "Dear Customer, Rs.{amt} has been debited from A/c X{acc} on {date} towards {merchant} + GST. Bal {bal}",
    "{merchant} of Rs.{amt} debited from A/c XX{acc} on {date}. - HDFC Bank",
    "Charge of Rs.{amt} ({merchant}) debited from A/C X{acc} on {date}. Bal Rs.{bal} - SBI",
    "INR {amt} debited towards {merchant} from a/c XX{acc} on {date}. Bal: INR {bal}",
    "Rs.{amt} debited as {merchant} from your A/c X{acc} on {date}. ICICI Bank",
    "AXIS BANK: Rs.{amt} debited from A/c XX{acc} on {date} towards {merchant}. Bal Rs.{bal}",
    "Dear Customer, an amount of Rs.{amt} has been debited from your A/c X{acc} on {date} as {merchant}.",
    "{merchant}: Rs.{amt} + GST Rs.{gst} debited from A/c XX{acc} on {date}. Total Rs.{total}.",
    "Service charge of Rs.{amt} for {merchant} debited from A/c X{acc} on {date}",
]


def random_amount(category):
    """Generate realistic amounts per category."""
    ranges = {
        "Food": (80, 1500),
        "Dining": (300, 5000),
        "Fuel": (200, 5000),
        "Grocery": (150, 8000),
        "Shopping": (199, 25000),
        "Healthcare": (100, 15000),
        "Entertainment": (49, 3000),
        "Investment": (500, 100000),
        "Transfer": (100, 50000),
        "Bank charges": (10, 750),
    }
    lo, hi = ranges.get(category, (100, 5000))
    val = round(random.uniform(lo, hi), 2)
    # Sometimes round to whole rupees
    if random.random() < 0.4:
        val = round(val)
    return val


def random_acc():
    return f"{random.randint(1000, 9999)}"


def random_ref():
    return f"{random.randint(100000000000, 999999999999)}"


def random_date():
    d = random.randint(1, 28)
    m = random.choice(["Jan", "Feb", "Mar", "Apr", "May", "Jun",
                       "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"])
    y = random.choice(["24", "25", "26"])
    fmts = [
        f"{d:02d}-{m}-{y}",
        f"{d:02d}/{m}/{y}",
        f"{d:02d}{m}{y}",
        f"{d:02d}-{random.randint(1,12):02d}-{y}",
        f"{d:02d}/{random.randint(1,12):02d}/20{y}",
    ]
    return random.choice(fmts)


def random_time():
    return f"{random.randint(0,23):02d}:{random.randint(0,59):02d}"


def random_bal():
    return f"{random.uniform(100, 250000):.2f}"


def random_vpa(category):
    """Pick a realistic VPA suffix."""
    if category == "Transfer" and random.random() < 0.7:
        return random.choice(VPA_SUFFIXES["P2P"])
    return random.choice(VPA_SUFFIXES["Generic_merchant"])


def messify(text):
    """Add real-world noise: case variation, extra spaces, truncations."""
    r = random.random()
    if r < 0.15:
        text = text.upper()
    elif r < 0.25:
        # Occasional double-space
        text = text.replace(" ", "  ", 1)
    return text


def generate_sample(category):
    """Generate one realistic SMS for the given category."""
    if category == "Bank charges":
        merchant = random.choice(MERCHANTS["Bank charges"])
        template = random.choice(BANK_CHARGE_TEMPLATES)
        amt = random_amount(category)
        gst = round(amt * 0.18, 2)
        total = round(amt + gst, 2)
        sms = template.format(
            amt=amt, merchant=merchant, acc=random_acc(),
            date=random_date(), ref=random_ref(), bal=random_bal(),
            gst=gst, total=total
        )
        return messify(sms)

    # Pick merchant
    merchant = random.choice(MERCHANTS[category])

    # Most categories use debit templates
    template = random.choice(DEBIT_TEMPLATES)
    sms = template.format(
        amt=random_amount(category),
        merchant=merchant,
        acc=random_acc(),
        date=random_date(),
        ref=random_ref(),
        bal=random_bal(),
        vpa=random_vpa(category),
        time=random_time(),
    )
    return messify(sms)


def generate_credit_sample():
    """Generate a credit/transfer-in SMS - labeled as Transfer."""
    merchant = random.choice(MERCHANTS["Transfer"])
    template = random.choice(CREDIT_TEMPLATES)
    sms = template.format(
        amt=random_amount("Transfer"),
        merchant=merchant,
        acc=random_acc(),
        date=random_date(),
        ref=random_ref(),
        bal=random_bal(),
        vpa=random_vpa("Transfer"),
        time=random_time(),
    )
    return messify(sms)


# ==========================================================================
# GENERATE THE DATASET
# ==========================================================================
SAMPLES_PER_CATEGORY = {
    "Food": 350,
    "Dining": 300,
    "Fuel": 280,
    "Grocery": 300,
    "Shopping": 350,
    "Healthcare": 280,
    "Entertainment": 300,
    "Investment": 280,
    "Transfer": 400,  # mix of debit transfers and credit
    "Bank charges": 250,
}

dataset = []

for category, count in SAMPLES_PER_CATEGORY.items():
    for _ in range(count):
        if category == "Transfer" and random.random() < 0.5:
            sms = generate_credit_sample()
        else:
            sms = generate_sample(category)
        dataset.append({"sms": sms, "category": category})

random.shuffle(dataset)

# Write CSV
with open("/home/claude/expense_data/training_data.csv", "w", newline="", encoding="utf-8") as f:
    writer = csv.DictWriter(f, fieldnames=["sms", "category"])
    writer.writeheader()
    writer.writerows(dataset)

# Write merchant dictionary CSV
with open("/home/claude/expense_data/merchant_dictionary.csv", "w", newline="", encoding="utf-8") as f:
    writer = csv.writer(f)
    writer.writerow(["merchant_keyword", "category"])
    for cat, items in MERCHANTS.items():
        for m in items:
            writer.writerow([m, cat])

# Print stats
print(f"Total samples: {len(dataset)}")
from collections import Counter
counts = Counter(d["category"] for d in dataset)
for cat, n in sorted(counts.items()):
    print(f"  {cat}: {n}")

# Show 3 samples per category for verification
print("\n--- SAMPLE PER CATEGORY ---")
seen = set()
for d in dataset:
    if d["category"] not in seen:
        print(f"\n[{d['category']}]")
        print(f"  {d['sms'][:200]}")
        seen.add(d["category"])
    if len(seen) == 10:
        break
