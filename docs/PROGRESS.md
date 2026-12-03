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
- [ ] **Phase 2 — Merchant normalization, rule engine, transaction editing**
- [ ] **Phase 3 — Linking, deduplication, credit card statements**
- [ ] **Phase 4 — Recurring payments and reminders**
- [ ] **Phase 5 — Accuracy and capture**
- [ ] **Phase 6 — Insights and organization**
- [ ] **Phase 7 — Performance, size, polish**
