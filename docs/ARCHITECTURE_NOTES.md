# RupeeRadar — Architecture Notes (Phase 0 audit)

Snapshot of branch `v2/phase-0` at commit `b74c29f`, after the Ollama removal and the
capture/dedup/learning fixes. Paths below are under `app/src/main/java/com/expensetracker/`
unless noted.

## 1. Map

### Database (Room) — `data/db/`
- `ExpenseDatabase` — **version 1**, `exportSchema = true`, schema at
  `app/schemas/com.expensetracker.data.db.ExpenseDatabase/1.json`. No migrations yet;
  `fallbackToDestructiveMigration` deliberately absent. DB file `expense_tracker.db` (not SQLCipher).
- Entities:

| Entity | Table | Key fields | Indices |
|---|---|---|---|
| `TransactionEntity` | `transactions` | `raw_source` (SMS/NOTIFICATION/MANUAL), `raw_sender`, `raw_body`, `amount: Double` (always positive), `currency`, `occurred_at`, `merchant`, `account_tail`, `category_id?` (no FK), `confidence: Float`, `needs_review`, `is_expense`, `hash` | `hash` UNIQUE, `occurred_at`, `category_id`, `needs_review` |
| `CategoryEntity` | `categories` | `name`, `color_hex`, `icon_key`, `is_system` | — |
| `CategoryRuleEntity` | `category_rules` | `match_type` (MERCHANT_EXACT / MERCHANT_CONTAINS / BODY_REGEX / SENDER), `pattern`, `category_id` (FK CASCADE), `priority` (SEED 10, USER_TAUGHT 100), `source` | `category_id`, `priority` |
| `BudgetEntity` | `budgets` | `category_id?` (null = overall; FK CASCADE, UNIQUE), `monthly_limit: Double` | `category_id` UNIQUE |

- Projections (`Projections.kt`): `CategorySum`, `DailySpend`, `CategoryWeekSpend` (all `Double` totals).
- DAOs: `TransactionDao` (insert/IGNORE, update, category updates, `applyRuleToUncategorised`,
  `applyUserRule`, observe by date/category/review, 4 `SUM(amount)` aggregates, CSV
  `findByAmountAndDay`, `countFuzzyDuplicates`), `CategoryDao`, `CategoryRuleDao`
  (`getUserTaughtSync`, `getAllSync` sorted by priority), `BudgetDao`.
- Repositories (`data/repo/`): thin wrappers — `TransactionRepository`, `CategoryRepository`,
  `RuleRepository`, `BudgetRepository`.

### Capture → ingestion
```
SmsReceiver (SMS_RECEIVED) ─┐
ExpenseNotificationListener ─┼─► TransactionIngestionPipeline.ingest(body, sender, ts, source)
SmsBackfillWorker → SmsBackfill (365 d / 5,000 msgs, once) ─┘
CsvImporter (Settings → Import CSV) ──► matches by amount+day, merges or inserts MANUAL
AddTransactionScreen ──► manual insert
```
`TransactionIngestionPipeline`:
1. `TransactionParser.parse()` (pure JVM, `parser/`): currency filter → `AmountExtractor` →
   `DirectionClassifier` (DEBIT/CREDIT/IRRELEVANT keyword scoring) → `MerchantExtractor`
   (VPA, at/to/towards/for, `;` ICICI, `Info:`) → `AccountTailExtractor` → `TimestampParser`
   (only to score confidence) → `HashComputer` (amount | arrival minute | tail | merchant).
2. User-taught rules only (`RuleEngine` over `getUserTaughtSync`) — priority 100.
3. Else `sms/ExpenseCategorizer`: credits by keyword (salary/refund/self/personal); debits →
   hard-coded body regexes (wallet top-up, self-transfer, utilities, transport) →
   `MerchantDictionary` (`assets/merchant_dictionary.csv`, ~280 keys) → `MlClassifier`
   (`assets/model.json`, TF-IDF + LogReg, 10 classes, review if < 0.35).
4. Fuzzy dedup (±5 min, same amount/direction/compatible tail, different source or sender, or exact same instant).
5. Insert; UNIQUE hash drops exact repeats.

### Learning
`data/usecase/LearnCategoryUseCase`: confirm txn → upsert USER_TAUGHT `MERCHANT_CONTAINS`
rule → `applyUserRule` re-categorises every matching past txn. `reapplyAllMerchantRules`
(seed + user MERCHANT_CONTAINS → uncategorised rows only) runs after backfill.

### UI (Compose, single activity) — `ui/`
- `MainActivity` — FLAG_SECURE, biometric gate (re-locks after 30 s background).
- `nav/AppNavHost` + `AppDestination`: bottom nav **Home / Transactions / Analytics / Settings**;
  nested Onboarding, AddTransaction, Review, Settings → Categories, Rules, Budgets,
  Notification sources, Backup/Restore.
- Screens / ViewModels: `dashboard/` (DashboardScreen + DashboardViewModel), `transactions/`
  (TransactionsScreen + TransactionDetailSheet [read-only + recategorise] + TransactionsViewModel),
  `analytics/` (AnalyticsScreen [MPAndroidChart pie/line, CSV export] + AnalyticsViewModel),
  `review/`, `addtransaction/`, `onboarding/`, `settings/` (SettingsScreen + 5 sub-screens,
  one `SettingsViewModel`).
- Shared: `common/` (CategoryIcon, HeroCard, TimeframeSelector, TransactionRow),
  `util/` (FormatUtils, MonthRange, Timeframe), `theme/` (tokens, colors, gradients, type).

### Background work (WorkManager)
- `capture/SmsBackfillWorker` — one-time unique work; done-flag in prefs (`done_v365`).
- `security/DriveAutoBackupWorker` — daily periodic, writes `JSON` snapshot to a SAF folder;
  `AppContainer.seedIfEmpty` auto-restores from it on an empty DB.

### Security / storage
`security/`: `CryptoHelper` (AES-256-GCM + PBKDF2, passphrase), `BackupManager` (manual
encrypted backup/restore, JSON export), `EncryptedPrefs` (EncryptedSharedPreferences, falls
back to plain prefs), `AppLockPrefs`, `BiometricHelper`. Manifest has no INTERNET permission.

### DI
`di/AppContainer` built in `ExpenseApp.onCreate`; seeds `CategorySeed` (16) + `RuleSeed`
(~150 rules) on first launch.

## 2. Risks (→ phase that addresses it)
1. **Money is `Double`** — `TransactionEntity.amount`, `BudgetEntity.monthlyLimit`, all
   projections, `SUM(amount)` queries, `AmountExtractor`, Dashboard/AddTransaction/Budget UI,
   `BackupManager` JSON, `FormatUtils`, CSV matching (`findByAmountAndDay(amount: Double)`).
   Entity KDoc claims "negative = credit" but code uses positive amounts + `is_expense`. → **Phase 1**
2. **Totals computed in many places with different filters.** DAO aggregates
   (`getSpendByCategory`, `getDailySpend`, `getCategoryWeeklySpend`; `getTotalSpend` is unused)
   filter only `is_expense = 1`; `DashboardViewModel` re-sums in Kotlin (7 `sumOf`s, bank filter,
   **drops uncategorised rows** from category spend); `TransactionsScreen` sums a header total.
   Self-transfers, CC bill payments and refunds all count as spend/income everywhere. → **Phase 1 `SpendView`, Phase 3 types**
3. **No protection for user edits.** No `isUserEdited`; `applyUserRule` (this session's
   learning fix) overwrites every matching row, including ones the user set by hand. → **Phase 1 column, Phase 2 guard**
4. **Dead seed rules.** `RuleSeed` stores ~150 rules but ingestion evaluates only USER_TAUGHT rules;
   seed `MERCHANT_CONTAINS` rules run only post-backfill on uncategorised rows, and seed
   `BODY_REGEX` rules (fuel, utilities, investments, bank fees) are **never evaluated**. Overlaps
   `merchant_dictionary.csv`. → **Phase 2**
5. **No amount-based rules exist.** `CategoryRule` has no amount fields; Phase 1's "drop
   amount-based learned rules" has nothing to drop (none of the BODY_REGEX patterns match on amounts).
6. **Hard-coded categoriser shortcuts** (`ExpenseCategorizer` transport/utilities/wallet/self
   regexes) run before the dictionary and model and contradict the spec's order. → **Phase 2**
7. **Drive auto-backup is plaintext JSON** in a cloud-synced folder, and auto-restores into an
   empty DB without asking. Not covered by the spec. → proposal 6 below
8. **Indices**: none on `merchant`, `account_tail`, `raw_sender` (bank filter does `LIKE`-style
   matching in Kotlin over all rows). → **Phase 1**
9. **Performance**: Dashboard/Transactions load full `observeAll()` lists and filter in Kotlin. → **Phase 1 queries, Phase 7 Paging**
10. **Parser gaps** (fixtures with `known_gap`): `A/c No. XXXX1234` loses the account tail.
    Rejection reason "OTP or promotional message" is also returned for "no debit/credit keyword",
    which hides the real cause in logs. → fix + fixture when touched (Phase 2/5)
11. **Tests**: JVM unit tests cover parser, rule engine, crypto, fixtures. DAO/use-case tests are
    instrumented and have never run on this machine (`androidx.test.ext:junit` not cached);
    no `MigrationTestHelper` (`room-testing` dependency exists); no UI tests. → **Phase 1** adds the first migration test
12. **Model retraining is broken**: `files/generate_data.py` / `train_classifier.py` hard-code
    `/home/claude/expense_data/` paths. Low priority.
13. **Untracked clutter in repo root**: `classified_sms.json` (real bank SMS), `files.zip`,
    `files (1).zip`, `files (1)/` — all git-ignored. Owner decision pending.

## 3. Proposed adjustments to later phases (need approval)
1. **Phase 1** — Treat "drop amount-based rules" as a verified no-op (risk 5). Add indices on
   `merchantKey` and `accountId`, as the spec lists. Migrate `BudgetEntity.monthlyLimit` to paise as well.
2. **Phase 1** — Map `is_expense` → `direction` and keep amounts positive; fix the misleading
   entity KDoc.
3. **Phase 2** — Retire `RuleSeed`: seed `MerchantAlias` from `merchant_dictionary.csv` and delete
   the seeded `category_rules` rows in the migration (one merchant source).
4. **Phase 2** — Move `ExpenseCategorizer`'s hard-coded regexes into dictionary entries or
   `type` detection so the order user rule → dictionary → model actually holds.
5. **Phase 3** — Replace the interim fuzzy dedup (±5 min, different source/sender) with the spec
   rule (refNo, else ±2 min + different source + exactly one candidate).
6. **New (Phase 5 or 7)** — Encrypt the Drive auto-backup with a Keystore-held passphrase and ask
   for it on auto-restore, or remove auto-backup.
7. **Phase 5** — Build the first-launch history scan on the existing `SmsBackfill`/`SmsBackfillWorker`
   (already 365 d, once) instead of a new scanner.

## 4. After Phase 1 (schema v2)

- **Money**: `money/Money.kt` — `parseToPaise`, `format`, `formatCompact`, `toPlainRupees`, `toChartValue` (render-only Float). Entities, DAOs, UI state hold `Long` paise.
- **DB v2** (`ExpenseDatabase` version 2, `Migrations.ALL`): `transactions` (+ type/direction/status/linking columns), `accounts`, `merchant_rules`, `merchant_aliases`, `recurring`, view `spend_view`.
- **Totals**: `SpendView` → `SpendDao` → `SpendRepository`. Dashboard and Transactions bucket `observeRows`; Analytics uses the aggregate queries. Nothing else may sum `transactions`.
- **Accounts**: `parser/AccountIdentity` (sender → institution, body → kind) shared by `AccountRepository.resolve` (live capture) and the migration backfill.
- **Categorisation provenance**: `categorized_by` = USER_RULE / DICTIONARY (incl. keyword shortcuts) / MODEL / USER_MANUAL / NONE (v1 rows).
- **Backup format v3**: paise + all v2 fields + accounts; reader accepts v2 (rupees, `is_expense`, `monthly_limit`).
- Risks closed: Double money (R1), scattered totals (R2), no user-edit guard (R3, guard in place — editing UI is Phase 2), missing indices.

## 5. After Phase 2 (merchants, rules, editing)

- **Merchant identity**: `parser/MerchantNormalizer` + `MerchantAliases` (asset `merchant_aliases.csv`) + `MerchantDictionary.isKnown` → `MerchantRepository.normalize`. `transactions.merchant` holds the display name; `merchant_key` is what rules match.
- **Categorisation**: pipeline = parse → normalise → `merchant_rules` lookup → `CategoryDecider` (pure) → fuzzy dedup → account → insert. `ExpenseCategorizer` is only the Android wrapper (category map, dictionary, ML).
- **Rules**: `merchant_rules` (EXACT on key, one per key, `hit_count`). `category_rules` / `RuleRepository` remain only for the one-time move and old backups.
- **Learning + undo**: `LearnCategoryUseCase` (preview / setCategory / undo / reapply) behind `ui/common/CategoryChangeFlow` + `LearnRuleSheet`.
- **Editing**: `TransactionEditor` (save, split via pure `SplitRules`, exclude, type, recurring, link, delete/restore) used by `TransactionEditSheet` + `EditDialogs` and the multi-select bar.
- **One-time setup**: `MerchantSetup` (prefs `merchant_setup`), run from `AppContainer.seedIfEmpty` before the SMS backfill.

## 6. After Phase 3 (linking, dedup, cards — schema v3)

- **Capture order** (`TransactionIngestionPipeline`): ignored message? → statement SMS (`StatementParser` → `CardRepository.saveStatement`) → parse (refund notices rejected) → merchant → categorise → same message text ±2 min → `LinkRules.duplicateOf` (refNo / SMS+notification ±2 min, exactly one) → insert → `Linker.afterInsert`.
- **Linking**: pure `TxnKindDetector` + `LinkRules` + `LinkPass` (in memory, idempotent, skips `isUserEdited`); `Linker` loads rows (±60 d) and writes changes. History: `Linker.runHistoryOnce` (prefs `linker`), and `runAll` after each SMS backfill and after "is my account".
- **Owned accounts** = `accounts` with ≥3-digit last4, not hidden. ICICI masks to 3 digits ("XX701"); `AccountTailExtractor` accepts 3 digits only after an X/* mask; `LinkRules.isOwnedTail` compares suffixes.
- **Deleted stays deleted**: `TransactionEditor.delete` writes `ignored_messages` (sha256 of source|sender|body); restore removes it; backup v5 carries it.
- **Cards**: `CardRepository` (settings, statements; fills billing/due day from the first statement), `BillingCycle` (statement day inclusive; short months clamp), `CardSummary` (bank-view ledger: posted card debits − card credits; payments = CC_BILL_PAYMENT credits until the next cycle end; bank total = statement SMS within ±5 d of cycle end), `StatementPdf` (`PdfDocument`), `ShareFile`. The card ledger is the bank's view of the account, NOT a spend total — spend still comes only from `spend_view`.

## 7. After Phase 4 (recurring + reminders — schema v4)

- **Pure** (`data/recurring/`): `RecurringDetector`, `RecurringSchedule` (paid/due computed on read — never written into transactions), `TrendReminders`, `SipReclassify`, `RecurringDraft`, `MonthMath`.
- **Android**: `RecurringService` (prefs `recurring`: `upgrade_version`, `detected_at`, `detector_version`, `reminders_enabled`, `trend_sent`, `sent_card:<id>`), `RecurringWorker` (daily periodic, KEEP), `ReminderNotifier` (channel `payment_reminders`, no exact alarms). Startup: `linker.runHistoryOnce()` → `recurringService.upgradeOnce()` → `detectIfDue()` → schedule worker.
- **Statuses**: DETECTED = suggestion (refreshed each detection run; stale ones dropped), CONFIRMED = tracked, DISMISSED = never suggest (also "Stop tracking"). Bump `DETECTOR_VERSION` when detector rules change.
- **Exception on record**: `SipReclassify` changes `type` on user-edited rows once (user-approved 2026-12-03). Everything else still skips `isUserEdited`.
- Commitments are not spend totals; spend still comes only from `spend_view`.

## 8. After Phase 5 (capture accuracy, entry, filters — schema v5)

- **Pipeline order**: ignored-hash → statement → parse → (rejected: sender templates → else record balance + park in `unrecognized_messages` if `UnrecognizedFilter.isCandidate`) → normalize → categorize → dedup → account → insert → `recordBalance` (not for cards) → linker.
- **Pure**: `BalanceExtractor`, `UnrecognizedFilter`, `BankSender`, `SmsTemplate`, `MessageTokens`, `CsvTable`/`CsvMapping`/`CsvRowMapper`/`ImportDedup`, `Calculator`, `TxFilter`, `EntrySuggestions`, `CaptureHealth`, `SafeToSpend`.
- **Android**: `UnrecognizedStore`/`UnrecognizedInbox` (cleanup at startup + daily in `RecurringWorker`), `CaptureHealthStore` (prefs `capture_health`, `markSeen` from receiver/listener), `BalanceBackfill` (prefs `balance_backfill`, once), `SavedFilterStore` (prefs `saved_filters`), `SpendWidgetProvider` + `CashTileService` + `CashEntry` (intent extra `open=add_cash`, MainActivity `singleTop`, consumed by `AppNavHost` only after unlock and onboarding).
- Widget numbers come from `SpendRepository` (spend_view), like every other total. Filters only choose which rows are shown; day totals still sum spend_view rows for the shown ids.
- `Linker.VERSION` = 2 (history re-run after the account-tail fix). Bump it when account/linking rules change.

## 9. After Phase 6 (salary-day month, insights, organization — schema v6)

- **Month**: `MonthCycle.startDay` (prefs `month_cycle`, loaded in `ExpenseApp.onCreate`) → `PayCycle.of(now, day)`. `Timeframe.ThisMonth.toRange()` uses it; Dashboard/Transactions/Analytics combine `MonthCycle.startDay` so they recompute on change. `MonthRange` is now calendar-only (labels). Tests use `MonthCycle.overrideForTest` (in-memory only, never the app's prefs).
- **Pure**: `PayCycle`, `SalaryDetector`, `SpendPlan`, `Insights`, `ReportCard`, `Heatmap`, `PeriodCompare`, `CategoryTree`, `TagTotals`, `LedgerMath`, `GoalMath`.
- **Android**: `InsightService` (plan/snapshot/salary/report from `SpendRepository.rows` — spend_view only), `ReportCardSender` (prefs `report_card`: `enabled`, `sent_for`; run from `RecurringWorker`), `LedgerService`, `GoalDao`. Widget reads `InsightService.plan` (same numbers as Home).
- **Ledger rule**: an "owed to me" split part and a linked repayment are set to `TRANSFER` (the repayment also `isUserEdited`), so lending never shows as spend or income. Re-splitting / removing a split deletes only *unsettled* entries from the old parts.
- **Categories**: one level of nesting (`CategoryTree.moveError`); roll-ups happen in view models from spend_view rows, never in SQL filters.

