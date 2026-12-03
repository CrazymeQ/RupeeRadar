# RupeeRadar v2 — Improvement Program

You are working on RupeeRadar, an offline Android expense tracker (Kotlin, Jetpack Compose, Material 3, Room, WorkManager, package `com.expensetracker`, minSdk 26). It auto-logs transactions from bank SMS and UPI app notifications and categorizes them with a 3-stage on-device pipeline (merchant dictionary, TF-IDF + logistic regression exported as JSON, user-taught rules).

This is a multi-phase program. You will do ONE phase per session, then stop.

## Step 1 (first session only)
1. Save this entire prompt verbatim to `docs/IMPROVEMENTS_SPEC.md`.
2. Create `docs/PROGRESS.md` with a checklist of all phases below, each unchecked.
3. Add the "Non-negotiables" section below to `CLAUDE.md` (create it if missing; keep any existing content).
4. Do Phase 0.

## Every session after that
Read `CLAUDE.md`, `docs/IMPROVEMENTS_SPEC.md` and `docs/PROGRESS.md`. Do the first unchecked phase only.

## Workflow for each phase
1. Explore the relevant existing code first. Adapt to the real names, packages and patterns already in the codebase; don't invent a parallel architecture.
2. Present a short plan: files to create/change and any decisions. Wait for my approval.
3. Implement. Keep the app compiling after each logical step.
4. Write or update tests (unit tests for logic, MigrationTestHelper for schema changes).
5. Run `./gradlew testDebugUnitTest assembleDebug`. Fix failures before stopping.
6. Update `docs/PROGRESS.md`: tick the phase and add 3–6 bullet notes covering what was built, deviations from spec, and known gaps.
7. Stop and give me a summary: what changed, how to test it manually on device, anything I must decide.
Do NOT start the next phase on your own.

## Non-negotiables (also copy into CLAUDE.md)
- Never add the INTERNET permission or any library that needs it (analytics, crash reporting, ads, Firebase).
- All money is `Long` paise. No Float/Double for amounts anywhere: entities, DAOs, UI state, or parsing.
- Every Room schema change ships with an explicit `Migration` and a `MigrationTestHelper` test. Never use `fallbackToDestructiveMigration`. Export schemas (`room.schemaLocation`).
- SMS/notification parsers and the merchant normalizer are pure Kotlin functions with fixture-based unit tests. Every parsing bug fixed adds a fixture.
- All spend/income totals (home, budgets, analytics, insights) come from ONE shared DAO query/view (`SpendView` or similar). No screen re-implements the inclusion filter.
- Never overwrite a transaction where `isUserEdited = true` during re-sync or re-categorization.
- Prefer small, focused files. No new heavy dependencies without asking me first.

---

## Phase 0 — Audit (no feature code)
- Map the current architecture: entities, DAOs, DB version, parsers, categorizer pipeline, screens, ViewModels, WorkManager jobs.
- Write `docs/ARCHITECTURE_NOTES.md` with that map plus a list of risks you see (e.g., Double amounts, amount-based rules, missing indices, missing tests).
- Set up the test scaffolding: a `test/resources/sms_fixtures/` folder and a parameterized parser test. Seed it with fixtures derived from parser formats already in the code (anonymize any real numbers).
- Propose any adjustments to later phases based on what you found.

## Phase 1 — Schema v2 + migration
New or changed entities (adapt names to existing code):
- `Account`: id, institution, last4, kind (SAVINGS, CREDIT_CARD, WALLET, CASH), nickname, isHidden, billingDay?, dueDay?, creditLimitPaise?, lastKnownBalancePaise?, balanceAsOf?
- Transaction gains: amountPaise (Long), direction (DEBIT/CREDIT), type (EXPENSE, INCOME, TRANSFER, CC_BILL_PAYMENT, REFUND, INVESTMENT), method (UPI, CREDIT_CARD, DEBIT_CARD, NET_BANKING, AUTO_DEBIT, WALLET, CASH, UNKNOWN), accountId?, merchantKey?, merchantDisplay?, categorizedBy (USER_RULE, DICTIONARY, MODEL, USER_MANUAL, NONE), confidence?, refNo?, source (SMS, NOTIFICATION, MANUAL, IMPORT), sourceHash?, linkedTxnId?, parentId? (splits), recurringId?, note?, tags?, excludeFromStats, isUserEdited, status (POSTED, FAILED, REVERSED).
- `MerchantRule`: id, merchantKey, matchType (EXACT, CONTAINS), categoryId, minAmountPaise?, maxAmountPaise?, hitCount, createdAt.
- `MerchantAlias`: alias → merchantKey.
- `Recurring`: id, merchantKey, label, expectedPaise, tolerancePct, dayOfMonth, accountId?, status (DETECTED, CONFIRMED, DISMISSED).
- Indices on txnTime, merchantKey, refNo, accountId, type.

Migration requirements:
- Convert existing amounts to paise with correct rounding.
- Backfill accounts from existing bank/card identifiers where possible.
- Drop all existing amount-based learned rules. Before dropping, if every transaction a rule matched shares one merchant, convert it to a MerchantRule.
- Default existing rows: type EXPENSE/INCOME by direction, method UNKNOWN, isUserEdited false.
- Create the shared `SpendView` query: counts type EXPENSE (net of linked REFUNDs) with status POSTED, excludeFromStats = 0, and split children instead of split parents. Income uses the same rules for INCOME.
- Point all existing totals and charts at it.
- Tests: migration test from the current version with sample data, and SpendView inclusion/exclusion tests.

## Phase 2 — Merchant normalization, rule engine, transaction editing
`MerchantNormalizer` (pure function):
- Extract the UPI VPA when present; use its handle part (before @) cleaned of digits/suffixes as the key candidate.
- Otherwise clean the merchant text: lowercase; strip UPI/POS/IMPS/NEFT tokens, ref numbers, masked card digits, bank codes (YESB, HDFC…), city suffixes, and legal suffixes (pvt, ltd, private, limited, india, technologies, media); collapse whitespace.
- Resolve through `MerchantAlias`. Seed aliases from the existing merchant dictionary (e.g., "blink commerce" → blinkit, "bundl technologies" → swiggy, "zomato media" → zomato).
- Flag person-to-person payees: VPA is a phone number, or the name looks like a person and is not in the dictionary.
- Fixtures: at least 40 normalization cases.

Categorizer order: user MerchantRule → alias/dictionary → ML model.
- Below 0.6 model confidence → category unset, shown in "Needs review".
- Record categorizedBy and confidence.
- P2P payees default to TRANSFER and never auto-learn.

Learning flow: when the user changes a category, show a bottom sheet:
- Text: "Always categorize {Merchant} as {Category}? Applies to N past transactions". Checkbox on by default; for P2P payees it's off by default.
- If confirmed: create the rule, back-apply to non-user-edited matches, and show a snackbar with undo.

Transaction edit sheet (replace the read-only detail sheet):
- Editable: amount, merchant display name, category, type, method, account, date/time, note, tags.
- Actions: Split (children must sum to the parent), Exclude from stats, Mark as recurring, Link to transaction, Delete (with undo).
- "Why this category?" line: e.g., "Your rule", "Dictionary", "AI · 82%".
- Saving sets isUserEdited.

Multi-select on the Transactions list: bulk recategorize, change type, exclude, delete.

## Phase 3 — Linking, deduplication, credit card statements
- Dedup: same refNo/UTR → merge. Otherwise same amount + same account + within ±2 min + different source (SMS vs NOTIFICATION) + exactly one candidate → merge. Never merge two SMS with each other. Add a manual "These are duplicates" action.
- CC bill payment detection: keywords (credit card payment, CC payment, CRED, BillDesk CC, autopay card, "card ending XXXX", "payment received towards your card"). Mark as CC_BILL_PAYMENT and link the savings debit to the card-side credit SMS.
- Self-transfer pairing: debit in one owned account + credit of the same amount in another owned account within 10 min → both TRANSFER, linked.
- Refunds: credit SMS with refund/reversal wording → REFUND, linked to the most likely original (same merchantKey, amount ≤ original, within 60 days).
- Failed/reversed: "failed", "reversed", "credited back" → set the original's status to FAILED/REVERSED.
- Wallet top-ups (Paytm wallet, UPI Lite, FASTag recharge) → TRANSFER.
- Card setup screen: per card, set billingDay, dueDay, creditLimit (all optional).
- Card statement screen:
  - cycle picker (e.g., 16 Nov – 15 Dec)
  - billed vs unbilled amounts, utilization bar, due date, payments made against the cycle
  - itemized list
- Parse the bank's "statement generated / total due / due by" SMS. Show "App total vs bank total" with the mismatch highlighted.
- Export the statement as CSV and as PDF (Android `PdfDocument`, no library) via the share sheet.
- Show TRANSFER/CC_BILL_PAYMENT rows in the ledger with a neutral grey badge.
- Tests for every linking rule.

## Phase 4 — Recurring payments and reminders
- Weekly WorkManager detector:
  - Keyword path: SIP, NACH, ACH, AUTOPAY, MANDATE, ECS, standing instruction, e-mandate.
  - Pattern path: same merchantKey in ≥2 of the last 3 months (≥3 of 4 for weaker matches), day-of-month within ±4 days, amount within tolerance (default 10%, exact for SIP).
- SIPs/mutual funds → type INVESTMENT, shown separately from expenses.
- Home section "Monthly commitments":
  - total per month
  - horizontally scrolling cards with paid ✓ (matched this cycle) or amber "Due in N days"
  - CC due dates and EMIs included
- Users can confirm, dismiss (never suggest again) or add recurring items manually, including from the edit sheet.
- Reminder notifications 3 days before the expected date (WorkManager, not exact alarms). Toggle in Settings.
- Track credit card EMIs/no-cost EMI as recurring items with months remaining.

## Phase 5 — Accuracy and capture
- Unrecognized SMS inbox: bank-looking SMS that failed to parse. The user taps to mark amount, merchant and direction; save as a sender-specific template applied to future and past SMS from that sender. Auto-delete raw text after 30 days.
- Parse "Avl Bal" / "available balance" into Account.lastKnownBalancePaise. Show an Accounts card with balances.
- Cash entry: a FAB with a calculator keypad. Recent-category chips; category and amount suggested from the last entry with that merchant.
- Home-screen widget (Jetpack Glance): today's spend, safe-to-spend, "+ Cash" button.
- Quick Settings tile that opens cash entry.
- Search and filters on Transactions: text (merchant/note/tags), amount range, account, method, type, date range. Save named filters.
- First-launch history scan with a progress screen and a result summary ("1,243 transactions across 4 accounts").
- Bank statement CSV import with a column-mapping screen. Imported rows get source = IMPORT and are deduped against existing ones.
- Listener health: warn on Home if no SMS/notification has been processed for 3+ days, or if access is revoked. Add per-OEM battery-optimization help.

## Phase 6 — Insights and organization
- Salary-based month: detect recurring salary credits and offer "Start my month on payday". All monthly views respect this setting.
- Safe-to-spend today = (monthly budget − remaining recurring this cycle − spent this cycle) ÷ days left in cycle. Big number on Home.
- Month-end forecast: current run rate plus remaining recurring.
- Plain-language insight cards, computed on-device:
  - category vs its 3-month average (only show deviations above 25%)
  - top merchant this month by orders and spend
  - subscription total
  - savings rate = (income − expense) ÷ income
- Calendar heatmap of daily spend. Period comparison (this vs last month, custom ranges).
- Monthly report card notification at cycle start.
- Category hierarchy (parent/child) with rolled-up totals and drill-down. Migrate existing categories as top-level.
- Tags view: total per tag (trips, events).
- Lend/borrow ledger: entries for people, created manually or from a split's "owed to me" part. Mark settled, optionally linking the repayment transaction.
- Savings goals: name, target, manual contributions, progress bar.

## Phase 7 — Performance, size, polish
- Transactions list on Paging 3 with sticky date headers preserved.
- Replace MPAndroidChart with Compose Canvas charts (bar, line, donut), then remove the dependency.
- Release build: R8 full mode, `isShrinkResources = true`, baseline profile for startup and the transaction list.
- Merchant avatars: colored initials (color derived from the merchantKey hash), with the category icon as a badge.
- Indian number formatting (₹1,00,000) everywhere, with an optional L/Cr compact mode.
- Pure-black dark theme option, haptics on swipe actions, teaching empty states.
- Accessibility pass: content descriptions, large-font layouts, charts with a "view as list" alternative.
- Report APK size before and after this phase.
