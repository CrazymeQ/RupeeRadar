# Indian SMS Expense Classifier — Training Pack

A complete starter kit for building an offline, on-device expense categorizer
for Indian UPI/bank SMS messages.

## What's in this pack

| File | Purpose |
|---|---|
| `sms_training_data.xlsx` | Multi-sheet workbook (training data + merchant dict + bank IDs + stats) |
| `training_data.csv` | 3,090 labeled SMS samples — main ML training file |
| `merchant_dictionary.csv` | ~280 merchants mapped to categories — for Stage 2 lookup |
| `train_classifier.py` | Trains TF-IDF + Logistic Regression model (98% accuracy, 268 KB) |
| `sms_parser.py` | Stage 1 regex parser — extracts amount, merchant, type from SMS |
| `generate_data.py` | The generator script — modify and re-run to add more samples |
| `model.pkl` | Pre-trained model from the included data |

## Categories (10)

`Bank charges`, `Dining`, `Entertainment`, `Food`, `Fuel`, `Grocery`,
`Healthcare`, `Investment`, `Shopping`, `Transfer`

## Recommended pipeline

```
Incoming SMS
    ↓
Stage 1 — sms_parser.py (regex)
    extracts: amount, type, account, merchant_raw, ref_no, balance
    ↓
Stage 2 — Merchant dictionary lookup (fast, deterministic)
    if merchant_raw matches → category found, done
    ↓
Stage 3 — ML classifier (only for unknowns)
    TF-IDF + Logistic Regression on full SMS text
    ↓
Stage 4 — Optional user correction
    Wrong category? Append to dataset, retrain on-device
```

## Quick start

```bash
pip install scikit-learn pandas openpyxl

# Train the classifier
python3 train_classifier.py
# → 98% accuracy, model saved as model.pkl (268 KB)

# Test the regex parser
python3 sms_parser.py
# → Shows extracted fields for sample messages

# Add more synthetic data (edit SAMPLES_PER_CATEGORY first)
python3 generate_data.py
```

## Important caveats

**Synthetic data has limits.** The 3,090 samples here use realistic templates
based on actual Indian bank SMS formats, but real SMS has more noise:
- Truncated messages
- Bank-specific quirks
- New merchant names every month
- Promotional/spam mixed in

**Best approach: combine your 556 real messages with this synthetic set.**
Real messages give the model true distribution; synthetic data fills coverage
gaps (long-tail merchants, rare categories).

## Getting more real data

1. **SMS Backup & Restore** (Android app) — exports all SMS to XML; filter by
   bank sender IDs from the "Bank Sender IDs" sheet.
2. **Friends & family** — anonymize account numbers/refs and add their messages.
3. **Bootstrap with cloud LLM, deploy small** — use Claude/GPT API ONCE during
   development to bulk-label your 556 real messages + thousands more, then ship
   only the small on-device classifier in production. Cloud API costs are tiny
   for one-time labeling.

## On-device deployment

| Approach | Size | Accuracy | Notes |
|---|---|---|---|
| TF-IDF + Logistic Regression | 268 KB | ~98% (synth) | Reimplement in Kotlin/Swift, ~50 lines |
| Convert sklearn → ONNX | ~500 KB | same | Use `skl2onnx`, run with ONNX Runtime Mobile |
| TinyBERT INT8 | ~15 MB | ~97-99% | Use TensorFlow Lite |
| Gemini Nano (Pixel/Samsung only) | 0 MB app size | very high | Google AI Edge SDK |

For Android, **skl2onnx → ONNX Runtime Mobile** is the simplest path:

```python
from skl2onnx import to_onnx
import numpy as np
onnx_model = to_onnx(pipe, np.array(X_train[:1]))
with open("expense_classifier.onnx", "wb") as f:
    f.write(onnx_model.SerializeToString())
```

## Improving accuracy further

1. **Per-bank parsing**: Detect bank from sender ID, then route to bank-specific
   regex. SBI's format differs significantly from HDFC's.
2. **Merchant name normalization**: Map "SWIGGY BANGALORE", "SWIGGY*ORDER123",
   "SWIGGY-12345" all to canonical "SWIGGY".
3. **VPA suffix signals**: `@paytm-merchant`, `@okhdfcbank` etc. carry weak
   signal (merchant vs P2P).
4. **MCC codes**: If your SMS includes MCC codes (some card txns do), they
   directly encode category — use them as a cheat code.
5. **Continuous learning**: Every user correction = 1 new labeled sample.
   Retrain weekly on-device — sklearn LogReg retrains in <1 second.

## Why these categories sometimes overlap

`Food` vs `Dining` is a fuzzy line:
- Food = delivery (Swiggy, Zomato, Blinkit) + QSR chains
- Dining = sit-down restaurants, cafes, bars

Consider merging if your users find this confusing — or expose it as a
sub-category under "Eating out".
