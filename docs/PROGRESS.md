# RupeeRadar v2 — Progress

Spec: `docs/IMPROVEMENTS_SPEC.md`. One phase per session; tick it and add 3–6 notes when done.

- [x] **Phase 0 — Audit (no feature code)**
  - Wrote `docs/ARCHITECTURE_NOTES.md`: map of the DB (v1, 4 entities), parser, categoriser, learning, screens, workers, plus 13 risks and 7 proposed phase adjustments.
  - Added `app/src/test/resources/sms_fixtures/` (44 anonymised fixtures: 32 parse, 12 reject) and `SmsFixtureTest` (JUnit4 `Parameterized`, no new dependency). Plain-text header + `---` + body format, because `org.json` isn't available in JVM unit tests.
  - Amounts in fixtures are already `amount_paise`; the test rounds the parser's `Double` until Phase 1.
  - Known gap: `sbi_debit_vpa_netflix` is skipped because `AccountTailExtractor` misses "A/c No. XXXX1234".
  - Deviation: the same session first committed the Ollama removal, dead-code cleanup and six bug fixes (`b74c29f`), done before the spec arrived.
  - Not verified: the instrumented DAO/use-case tests can't run here (no device; `androidx.test.ext:junit` not cached).
- [ ] **Phase 1 — Schema v2 + migration**
- [ ] **Phase 2 — Merchant normalization, rule engine, transaction editing**
- [ ] **Phase 3 — Linking, deduplication, credit card statements**
- [ ] **Phase 4 — Recurring payments and reminders**
- [ ] **Phase 5 — Accuracy and capture**
- [ ] **Phase 6 — Insights and organization**
- [ ] **Phase 7 — Performance, size, polish**
