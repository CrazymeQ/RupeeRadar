# RupeeRadar v2 — Progress

Spec: `docs/IMPROVEMENTS_SPEC.md`. One phase per session; tick it and add 3–6 notes when done.

- [x] **Phase 0 — Audit (no feature code)**
  - Wrote `docs/ARCHITECTURE_NOTES.md`: map of the DB (v1, 4 entities), parser, categoriser, learning, screens, workers, plus 13 risks and 7 proposed phase adjustments.
  - Added `app/src/test/resources/sms_fixtures/` (44 anonymised fixtures: 32 parse, 12 reject) and `SmsFixtureTest` (JUnit4 `Parameterized`, no new dependency). Plain-text header + `---` + body format, because `org.json` isn't available in JVM unit tests.
  - Amounts in fixtures are already `amount_paise`; the test rounds the parser's `Double` until Phase 1.
  - Known gap: `sbi_debit_vpa_netflix` is skipped because `AccountTailExtractor` misses "A/c No. XXXX1234".
  - Deviation: the same session first committed the Ollama removal, dead-code cleanup and six bug fixes (`b74c29f`), done before the spec arrived.
  - Not verified: the instrumented DAO/use-case tests can't run here (no device; `androidx.test.ext:junit` not cached).
- [x] **Phase 1 — Schema v2 + migration**
  - DB v2: transactions now store `amount_paise` (Long, always positive) + `direction`, `type`, `method`, `account_id`, `merchant_key`, `categorized_by`, `ref_no`, `linked_txn_id`, `parent_id`, `recurring_id`, `note`, `tags`, `exclude_from_stats`, `is_user_edited`, `status`; new `accounts`, `merchant_rules`, `merchant_aliases`, `recurring` tables; budgets use `monthly_limit_paise`. `money/Money.kt` does all parsing/formatting without floating point (charts get a Float only at render time).
  - `MIGRATION_1_2` (`Migrations.kt` + pure `MigrationSql1To2.kt`): table rebuild (minSdk 26 has no RENAME COLUMN), `ROUND(amount*100)`, type from `is_expense`, defaults UNKNOWN / NONE / POSTED / not-edited, accounts backfilled from (sender → institution, account tail) with the same `AccountIdentity` used by live capture. Amount-based rule drop is a no-op (v1 has none).
  - `spend_view` is the single inclusion filter: POSTED, not excluded, EXPENSE (split parents replaced by children, linked refunds netted negatively into the original's category) and INCOME. Dashboard, Transactions day headers, Analytics, budgets all read it via `SpendDao`/`SpendRepository`; the old SUM queries are gone.
  - `is_user_edited` guard: manual category edits set it; rule application, learned-rule reapply and CSV merge skip such rows. Manual entries are created user-edited with `note` stored in its own column. Hashes keep the v1 "500.00" text so existing rows still dedupe (HashComputerTest).
  - Verified: 157 JVM tests (incl. schema-equality check of every migration statement against `2.json`, AccountIdentity, hash compatibility); migration SQL run with sqlite3 on a v1 DB with sample data → schema identical to a fresh v2 DB. **Not run**: `MigrationV1toV2Test` and `SpendViewTest` (instrumented, compile only — no device here). Backups are now format v3 (paise + accounts); v2 backups still restore.
  - Deviations: kept column names `raw_source`/`hash`/`merchant`; `confidence` stays non-null; no FOREIGN KEYs on the new link columns (avoids cascade surprises; revisit in Phase 3). Sub-paise v1 values round on the stored binary double (e.g. 0.285 → 28 paise); real SMS amounts have ≤ 2 decimals.
- [x] **Phase 2 — Merchant normalization, rule engine, transaction editing**
  - `parser/MerchantNormalizer` (pure): VPA handle → key (gateway suffixes/digits stripped, aggregator QR handles ignored), else cleaned text (rails, refs, masked digits, bank codes, cities, legal suffixes); resolved via `merchant_aliases` (seeded from new `assets/merchant_aliases.csv`); person-to-person = phone VPA or person-like name not in the dictionary. 46 fixtures in `test/resources/merchant_fixtures/cases.txt`.
  - Categoriser is now pure `sms/CategoryDecider`: user merchant rule → credits heuristics → P2P (→ "Transfers - Personal", type TRANSFER, Needs review) → alias/dictionary → body keywords → ML ≥ 0.6 (below: unset + review, confidence kept). Hard-coded transport/utility merchants moved into `merchant_dictionary.csv`; short dictionary keys now need a whole-word match ("kolappan" ≠ Ola). `categorized_by` + confidence recorded on every row.
  - RuleSeed and RuleEngine deleted. One-time `MerchantSetup` (startup, pref-flagged, no schema change): seeds aliases, moves USER_TAUGHT merchant rules from `category_rules` to `merchant_rules` by key, clears `category_rules`, backfills `merchant_key`. Backup format v4 stores merchant rules and converts old `rules` on restore.
  - Learning: `LearnRuleSheet` ("Always categorize X as Y? Applies to N past transactions"; off by default for people) → rule upsert + back-apply to non-user-edited rows → snackbar Undo (restores rows and the previous rule). Used by Review, the edit sheet and bulk recategorise. Moving a TRANSFER into a non-transfer category makes it an expense/income again.
  - `TransactionEditSheet` replaces the read-only sheet: amount, merchant, category, type, method, account, date/time, note, tags; Split (children must sum; parent replaced by children in totals), Exclude, Mark recurring (creates a `recurring` row only), Link, Delete with Undo; "Why this category?" line. Multi-select: recategorise, change type, exclude/include, delete with Undo.
  - Verified: 205 JVM tests pass (normaliser fixtures, CategoryDecider order/threshold/P2P, SplitRules, Labels, alias seed, rule mapping). Instrumented `LearnCategoryUseCaseTest` (rewritten), `TransactionEditorTest`, DAO guard tests compile but were **not run** (no device). Known gaps / deviations: existing rows keep their type (P2P → TRANSFER only applies to new captures); dismissing the learn sheet cancels only the category change (other edits are saved); `category_rules` table stays until a later migration drops it.
- [ ] **Phase 3 — Linking, deduplication, credit card statements**
- [ ] **Phase 4 — Recurring payments and reminders**
- [ ] **Phase 5 — Accuracy and capture**
- [ ] **Phase 6 — Insights and organization**
- [ ] **Phase 7 — Performance, size, polish**

### Device fixes after Phase 2 (2026-12-03, OnePlus with real v1 data)
- 60/60 instrumented tests pass on device (Moto edge 50 fusion). Real v1→v2 upgrade on OnePlus: integrity ok, old totals preserved exactly.
- Bug: dedup hash includes parsed merchant, so improved parsing made the history re-scan re-insert ~763 old SMS. Fix: pipeline also skips identical message text within ±2 min (`hasSameMessage`); one-time `DuplicateCleanup` (pure `plan()`, unit-tested) removes existing copies, keeping user-edited/older rows.
- Parser: ICICI "debited for Rs X on DATE; NAME credited" stored "Rs X" as merchant (312 rows). Extractor now rejects amount-like names; normalizer rejects junk ("APR", "Debit", "FD NO"). 2 SMS fixtures + 8 merchant fixtures. Startup re-extracts junk merchants on non-edited rows.
- Old "Rs 139"-style rules (423 of 489) dropped during the rule move; 66 real ones kept.
- Card "Statement is sent to…" SMS now rejected (fixture added).
- Known, for Phase 3: own-account IMPS/RTGS and iWish deposits (~₹X) count as spend until self-transfer detection lands.
