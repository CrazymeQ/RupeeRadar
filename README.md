# RupeeRadar — Offline AI Expense Tracker

> Your money, tracked automatically. **No cloud. No subscription. No manual work.**

A fully offline Android app for Indian users that auto-logs every bank transaction by reading SMS messages and UPI app notifications, then categorizes each one into 16 spend categories using a 3-stage on-device ML pipeline — all without ever requesting an internet permission.

## Why this exists

Every expense tracker on the Play Store either (a) requires manual entry for every transaction, (b) syncs your financial data to a cloud service, or (c) is locked behind a subscription. RupeeRadar fixes all three: it silently reads the SMS your bank already sends you, classifies each transaction with ~98% accuracy, and one-tap recategorization lets you teach the app new rules that immediately back-apply to all past and future similar transactions. The app's manifest declares **no internet permission at all** — meaning no future bug or update can accidentally exfiltrate financial data.

## How categorization works

A 3-stage offline pipeline runs entirely on-device:

```
   Incoming SMS / UPI notification
              │
              ▼
   ┌─────────────────────────────┐    catches the common case in microseconds
   │ 1. Merchant dictionary      │    (deterministic, no false positives)
   └─────────────────────────────┘
              │  miss
              ▼
   ┌─────────────────────────────┐    handles the long tail
   │ 2. TF-IDF + logistic        │    (model bundled in app)
   │    regression               │
   └─────────────────────────────┘
              │
              ▼
   ┌─────────────────────────────┐    one-tap override → rule learned
   │ 3. User-taught rules        │    → back-applies to all matching past/future txns
   └─────────────────────────────┘    (highest priority)
              │
              ▼
   Categorized transaction (one of 16)
```

## Tech stack

- **Language:** Kotlin
- **UI:** Jetpack Compose · Material 3 · dynamic Material You · full light/dark mode
- **Storage:** Room (SQLite)
- **Background work:** WorkManager
- **Charts:** MPAndroidChart
- **ML:** scikit-learn (training, exported via `pickle` → on-device inference)
- **Optional historical bootstrap:** Ollama running `llama3.2` locally on user's laptop, piped to the device via ADB
- **Backup:** AES-256 encrypted local file + optional sync to Google Drive / Dropbox via Storage Access Framework
- **Min SDK:** 26 (Android 8+)
- **Package:** `com.expensetracker`

## Key engineering decisions

- **Zero internet permission** — declared at the manifest level, not as a runtime preference. No SDK can ever phone home.
- **One-time Ollama bootstrap** (`tools/sms_classify.py`) — to populate a new install with the user's full historical transaction database, run a one-time script that uses ADB to pull all SMS from the connected Android device, classifies them with a locally-hosted `llama3.2` instance, and pushes the resulting `classified_sms.json` into the app's sandboxed external files directory. The user then taps "Import AI Classifications" in Settings. No SMS ever touches a remote service.
- **3-stage pipeline degrades gracefully** — deterministic dictionary in microseconds for common merchants, TF-IDF for the long tail, user rules that immediately rewrite history when triggered.
- **Privacy-respecting backups** — AES-256 encryption locally; cloud sync routes through Android's folder-picker API so the user picks which cloud (or none).

## App surface

| Tab | Contents |
|---|---|
| **Home (Dashboard)** | Expense/income toggle, bank filter chips, summary stat cards (Today / Week / Month / Total), weekly bar chart, needs-review banner, budget bars, top categories, recent transactions |
| **Transactions** | Date-grouped list with sticky headers, category filter chips, multi-select delete, transaction detail bottom sheet with one-tap recategorization |
| **Analytics** | Category pie chart, trend line, CSV export via share sheet |
| **Settings** | Categories (16 system + user-added), learned rules (swipe to delete), budgets (overall + per-category), backup/restore, app lock (biometric/PIN), wipe all data |

## Repository layout

```
ExpenseTracker/
├── app/                          # Android module (Kotlin + Compose)
│   ├── src/main/
│   │   ├── java/com/expensetracker/
│   │   ├── res/
│   │   └── AndroidManifest.xml
│   └── build.gradle.kts
├── files/                        # ML training code (data files gitignored)
│   ├── train_classifier.py       # scikit-learn training
│   ├── export_model.py           # pickle → JSON for on-device
│   ├── sms_parser.py
│   ├── generate_data.py
│   └── merchant_dictionary.csv
├── tools/
│   └── sms_classify.py           # One-time Ollama bootstrap via ADB
├── PRODUCT_DESIGN_BRIEF.md       # Full PRD
└── build.gradle.kts
```

## Quick start

```bash
# Build the Android app
./gradlew assembleDebug

# Install on connected device
adb install app/build/outputs/apk/debug/app-debug.apk

# (Optional) bootstrap historical SMS using local Ollama
ollama pull llama3.2
ollama serve &
python3 tools/sms_classify.py
# Then in the app: Settings → Import AI Classifications
```

## What's NOT in this repo (gitignored)

- `classified_sms.json` — real bank SMS data
- `files/sms_training_data.xlsx` / `files/training_data.csv` — real SMS used for model training
- `files/model.pkl` / `files/model.json` — trained model derived from personal data
- `local.properties` — local SDK paths
- All build artifacts

## License

MIT
