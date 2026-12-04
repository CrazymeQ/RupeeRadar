# RupeeRadar (ExpenseTracker)

Offline Android expense tracker — Kotlin, Jetpack Compose, Material 3, Room, WorkManager.
Package `com.expensetracker`, minSdk 26. Manual DI in `di/AppContainer.kt` (no Hilt).

- Build + unit tests: `./gradlew testDebugUnitTest assembleDebug`
  (Gradle runs on `/opt/homebrew/opt/openjdk@17`, set in `gradle.properties`).
- Improvement program: `docs/IMPROVEMENTS_SPEC.md`; progress in `docs/PROGRESS.md`;
  architecture map + risks in `docs/ARCHITECTURE_NOTES.md`. Do one phase per session.
- Agreed UI behaviour is in `docs/UI_REQUIREMENTS.md`; any UI change or redesign must keep it. UI work goes
  page by page: agree functionality first, then visuals.
- Parser fixtures: `app/src/test/resources/sms_fixtures/` (run by `SmsFixtureTest`); merchant normaliser
  fixtures: `app/src/test/resources/merchant_fixtures/cases.txt` (run by `MerchantNormalizerFixtureTest`).

## Non-negotiables
- Never add the INTERNET permission or any library that needs it (analytics, crash reporting, ads, Firebase).
- All money is `Long` paise. No Float/Double for amounts anywhere: entities, DAOs, UI state, or parsing.
- Every Room schema change ships with an explicit `Migration` and a `MigrationTestHelper` test. Never use `fallbackToDestructiveMigration`. Export schemas (`room.schemaLocation`).
- SMS/notification parsers and the merchant normalizer are pure Kotlin functions with fixture-based unit tests. Every parsing bug fixed adds a fixture.
- All spend/income totals (home, budgets, analytics, insights) come from ONE shared DAO query/view (`SpendView` or similar). No screen re-implements the inclusion filter.
- Never overwrite a transaction where `isUserEdited = true` during re-sync or re-categorization.
- Prefer small, focused files. No new heavy dependencies without asking me first.
