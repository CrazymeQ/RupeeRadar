# RupeeRadar — Product Design Brief
### Android Expense Tracker · Jetpack Compose · Material 3

---

## 1. What This App Does

**RupeeRadar** is a fully offline, AI-powered personal finance app for Indian Android users. It automatically reads bank SMS messages and UPI app notifications to silently log every debit and credit — no manual entry needed. A 3-stage offline ML pipeline (merchant dictionary → TF-IDF logistic regression → user-taught rules) categorises each transaction with ~98% accuracy. Users can recategorise any transaction with one tap, and the app immediately learns and applies that rule to all similar future and past transactions.

**Core value proposition:** "Your money, tracked automatically. No cloud. No subscription. No manual work."

**Tech stack:** Kotlin + Jetpack Compose, Room (SQLite), WorkManager, no internet permission, minSdk 26 (Android 8+).

---

## 2. User & Context

- **Primary user:** Urban Indian professional, 22–40, uses UPI daily (PhonePe, GPay, Paytm, ICICI/SBI/HDFC bank SMS)
- **Use case:** Check "where did my money go this month?" in 10 seconds
- **Pain points with existing apps:** Too much manual entry, ugly UI, requires subscription, syncs to cloud

---

## 3. Complete Screen Inventory

### 3.1 Onboarding (one-time, 3 steps)
- **Step 1 — Welcome:** App name, tagline, "Auto-tracks from your bank SMS & UPI apps"
- **Step 2 — Permissions:** Request READ_SMS + RECEIVE_SMS. Explains why (show/hide SMS body preview). Skip option.
- **Step 3 — Notification Access:** Deep-link to Android Notification Access settings. Skip option.
- CTA: "Get Started" → navigates to Dashboard

### 3.2 Dashboard (Home tab)
**Top controls:**
- Segmented button: `Expenses | Income` — switches entire view
- Horizontal scrollable filter chips: `All Banks | ICICI | SBI | HDFC | Axis | Other`

**Summary stat cards (horizontal row of 4):**
- Today / Yesterday / This Week / Total (for selected timeframe)
- Each shows a compact rupee amount (₹1.2K format)

**Weekly bar chart:**
- 7 bars (Mon–Sun), today highlighted in accent colour
- ← → navigation to previous/next weeks
- Tap a bar → shows "Wednesday: ₹2,340" above chart
- Uses MPAndroidChart library

**Timeframe selector (horizontal chips):**
- `This Week | This Month | Last Month | This Year | All Time`

**Hero card:**
- Large display of total spent / earned for selected timeframe + label
- e.g. "₹ 18,420 · Total Spent · This Month"

**Needs-Review banner (conditional, red/error):**
- Only shown when unreviewed transactions exist
- "3 transactions need your review · Tap to categorise"
- Tapping opens Review screen

**Budget progress bars:**
- One bar per configured budget (category name + ₹spent/₹limit + coloured progress bar)
- Turns red when over budget, amber when > 80%

**Top Categories (up to 5):**
- Circle icon + category name + % of total spend + amount
- Each category has its own colour

**Recent Transactions (last 5–10):**
- Circle icon + merchant name + category + amount + time
- Tapping opens Transaction Detail bottom sheet

---

### 3.3 Transactions Screen (Transactions tab)
**Timeframe selector** at top (same as Dashboard).

**Category filter chips** (horizontal scroll):
- `All | Food Delivery | Dining | Shopping | Transport | ...` (all 16 categories)

**Grouped transaction list:**
- Sticky date headers (e.g. "Thu, 08 May · ₹ 890 spent")
- Each row: circle icon + merchant + category + amount (red for expense, green for income) + time
- Long-press → enters multi-select mode
- Multi-select: top bar shows count + delete icon

**Empty state:** "No transactions for This Month"

**Transaction Detail bottom sheet** (slides up on tap):
- Header: category icon circle + merchant name + category name
- Detail rows: Amount, Date, Account (last 4 digits), Source (SMS/UPI), Sender
- "Change category" button → expands 3-column grid of all categories
  - Each cell: icon + name, highlighted when selected
  - "Always categorise [merchant] this way" toggle switch (default ON)
  - Save / Cancel buttons
- "Delete transaction" button (red, with confirmation dialog)

---

### 3.4 Analytics Screen (Analytics tab)
- **Timeframe selector** at top
- **Pie chart** — category-wise spend breakdown (MPAndroidChart)
- **Category legend** — list of categories with colour dot + name + amount + %
- **Trend line chart** — daily spend over the selected timeframe
- **Export CSV button** — exports all transactions via Android share sheet

---

### 3.5 Review Screen (accessed from Dashboard banner)
- Transaction cards shown one-at-a-time or as a list
- Each: merchant, amount, date, SMS body preview
- Category picker (same grid as detail sheet)
- "Skip" and "Confirm" actions
- Counter: "2 of 7 reviewed"

---

### 3.6 Add Transaction (FAB on Dashboard/Transactions/Analytics)
Manual entry form:
- Amount field (numeric, ₹ prefix)
- Date + time picker
- Merchant / Description field
- Category picker (same grid)
- Type toggle: Expense / Income
- Note field (optional)
- Save button

---

### 3.7 Settings Screen (Settings tab)
Grouped list with sections:

**Categorisation**
- Categories (X categories) → CategoryList screen
- Rules (X rules) → RuleList screen

**Budgets**
- Monthly Budgets → BudgetList screen

**Import Transactions**
- Import from CSV → opens file picker (supports: date, amount, merchant, category, note columns)

**Data Sources**
- Notification Sources → toggle which UPI apps to monitor
- Re-scan SMS Inbox → re-reads all historical SMS
- Import AI Classifications → import from Ollama classification file

**Cloud Backup (Google Drive / Dropbox)**
- Configure backup folder → opens Android folder picker (Drive/Dropbox etc.)
- Back up now → immediate snapshot
- Remove backup folder

**Security**
- App Lock toggle (biometric / PIN, optional)

**Backup & Restore**
- AES-256 encrypted local backup to file
- Restore from file

**Data**
- Wipe All Transactions (red, confirmation dialog)

---

### 3.8 CategoryList Screen
- Grid or list of all 16 categories (system + user-created)
- Each: coloured icon circle + name + "System" badge if seeded
- FAB: "Add Category"
- Add Category sheet: name input + colour picker (swatches) + icon picker (grid of 45 icons)
- Long-press or edit button → rename/recolour (system categories cannot be deleted)

---

### 3.9 RuleList Screen
- List of learned merchant rules
- Each: merchant pattern + → category name + source badge (USER_TAUGHT / SYSTEM)
- Swipe to delete or delete button
- Shows "Swipe to delete a rule" hint

---

### 3.10 BudgetList Screen
- List of active budgets
- Each: category name (or "Overall") + ₹ limit + current spend bar
- FAB: "Add Budget"
- Add budget sheet: category picker (or "Overall") + monthly limit amount

---

## 4. Data Models (for context in UI design)

### Transaction
```
id, merchant, amount (Double), currency ("INR"), 
occurredAt (epoch ms), isExpense (Boolean),
categoryId (FK → Category), category name + icon + colour,
accountTail (last 4 digits), confidence (0–1),
needsReview (Boolean), rawSource ("SMS"/"NOTIFICATION"/"MANUAL"),
rawBody (the original SMS text)
```

### Category (16 total, user can add more)
```
id, name, colorHex (#RRGGBB), iconKey, isSystem
```
Default 16 categories:
Food Delivery · Dining · Groceries · Shopping · Transport · Fuel ·
Utilities · Subscriptions · Entertainment · Healthcare · Investments ·
Transfers - Personal · Transfers - Self · Bank Charges · Rent · Salary

Each category has a unique colour (orange, red, teal, yellow, green, etc.)

### CategoryRule (learned patterns)
```
id, matchType ("MERCHANT_CONTAINS"), pattern (merchant keyword),
categoryId, priority (100 = user-taught), source ("USER_TAUGHT"/"SYSTEM")
```

### Budget
```
id, categoryId (null = overall), monthlyLimit (Double)
```

---

## 5. Current UI State (what exists, needs redesign)

The app currently uses default **Material 3 with a plain white/grey theme**. It works functionally but looks bland and forgettable. Everything is built with Jetpack Compose + Material 3 components. All components support:
- Light and dark mode
- Dynamic colour (Material You)
- Edge-to-edge layout

**Files to redesign:**
- `ui/theme/Color.kt` — currently uses bland default Material 3 palette
- `ui/theme/Theme.kt` — sets up MaterialTheme
- `ui/theme/Type.kt` — typography scale
- All screen composables (listed above)

---

## 6. Design Direction

### Personality
**Energetic · Trustworthy · Smart · Indian**

This is not a boring banking app. It's a personal finance companion that feels alive, modern, and satisfying to use. Think: the design energy of Zepto or Blinkit (bright, fast, punchy) meets the financial trustworthiness of CRED (premium feel, dark/colourful accents).

### Colour Philosophy — BRIGHT, VIBRANT, BOLD
The current UI is forgettable white. The new design should POP on an Indian phone home screen and feel instantly premium.

**Suggested Primary Palette:**
```
Primary (action, highlights):   Electric Indigo  #5C6BC0  or  Vivid Violet  #7C3AED
Accent / Secondary:             Hot Coral        #FF5757  or  Amber         #FFAB40
Background (light mode):        Soft Off-white   #F8F7FF  (not pure white)
Background (dark mode):         Deep Navy        #0D0F1A
Surface:                        #FFFFFF with subtle purple tint in dark mode
```

**Alternative palette (warmer, more Indian):**
```
Primary:   Saffron-Orange   #FF6B35
Secondary: Deep Teal        #0D9488
Accent:    Electric Gold    #F59E0B
Error:     Bright Red       #EF4444
```

**Category colour chips** (already defined per-category, keep these):
- Food Delivery: #F4A261 (warm orange)
- Dining: #E9856A (salmon)
- Groceries: #2A9D8F (teal)
- Shopping: #E9C46A (gold)
- Transport: #E76F51 (terra cotta)
- Healthcare: #E63946 (red)
- Investments: #457B9D (steel blue)
- Utilities: #8AB17D (sage green)
- Subscriptions: #7B68EE (medium slate blue)
- Entertainment: #9C6644 (brown)

### Typography
- **Headings / Hero numbers:** Bold, large, confident — consider Nunito or Poppins for a modern Indian feel
- **Body text:** Clean, readable — Inter or default Roboto is fine
- **Amount display:** Monospace or tabular lining figures for ₹ amounts

### Key UI Moments to Make Special

1. **Dashboard hero card** — the big "₹18,420 spent" number should dominate visually. Make it feel like a CRED-style premium card with gradient, not a plain card.

2. **Category chips** — should be colourful pills, not plain grey filter chips. Each category's colour should come through.

3. **Transaction list rows** — the category icon circle should be vivid and colourful. Amount in red/green should pop.

4. **Budget progress bars** — use the category's own colour for the bar, with a gradient or glow effect when over budget.

5. **Weekly bar chart** — use gradient bars. Today's bar should be the primary/accent colour, past days lighter.

6. **Bottom navigation bar** — colourful selected state, not just a tiny underline. Consider filled icons for selected tab.

7. **Onboarding** — full-screen illustration style, bold headlines, gradient backgrounds.

8. **Needs-Review banner** — make it feel urgent and actionable (pulsing border? gradient warning?).

9. **FAB (Add Transaction)** — gradient or multi-colour, larger, more prominent.

10. **Transaction Detail bottom sheet** — the top section with the category icon should have a coloured gradient strip matching the category colour.

### Interaction Style
- Satisfying micro-animations: list items slide in, amounts count up
- Haptic feedback on confirmations
- Spring animations on the bar chart
- Smooth shared element transitions between screens where possible

### Dark Mode
Should look stunning — rich dark backgrounds (#0D0F1A or #111827), glowing coloured accents, NOT just inverting the light mode.

---

## 7. Component Library to Design

These are the reusable components used across screens — design each as a polished component:

| Component | Used In | Notes |
|---|---|---|
| `TransactionRow` | Dashboard, Transactions | Icon circle + merchant + category + amount + time |
| `SummaryCard` | Dashboard | Small card: label + compact amount |
| `HeroCard` | Dashboard | Large: total spend display |
| `BudgetBar` | Dashboard, BudgetList | Label + progress bar |
| `CategorySpendRow` | Dashboard | Icon + name + % bar + amount |
| `WeeklyBarChart` | Dashboard | 7 bars, tap-to-highlight |
| `CategoryChip` | Transactions | Coloured filter pill |
| `CategoryPickerGrid` | Transaction Detail, Add, Review | 3-col grid of category tiles |
| `TimeframeSelector` | Dashboard, Transactions, Analytics | Horizontal scrollable chip row |
| `NeedsReviewBanner` | Dashboard | Warning card |
| `SettingsItem` | Settings | Icon + title + summary + chevron |
| `SectionHeader` | Settings | Coloured section label |
| `TransactionDetailSheet` | Transactions | Modal bottom sheet |
| `OnboardingStep` | Onboarding | Full-screen step layout |

---

## 8. Navigation Structure

```
Onboarding (one-time) 
    └── Dashboard (Home tab)
            ├── Review Screen
            └── [Transaction detail sheet inline]
    └── Transactions (Transactions tab)
            └── [Transaction detail sheet inline]
    └── Analytics (Analytics tab)
    └── Settings (Settings tab)
            ├── CategoryList
            │       └── AddCategorySheet
            ├── RuleList
            ├── BudgetList
            ├── NotificationSources
            └── BackupRestore

FAB (visible on Home, Transactions, Analytics tabs):
    └── Add Transaction (full screen form)
```

Bottom navigation: Home · Transactions · Analytics · Settings (4 tabs)

---

## 9. Existing Code Architecture (for reference when writing Compose code)

```
ui/
  theme/         — Color.kt, Theme.kt, Type.kt  ← redesign these
  nav/           — AppNavHost.kt, AppDestination.kt
  dashboard/     — DashboardScreen.kt, DashboardViewModel.kt
  transactions/  — TransactionsScreen.kt, TransactionDetailSheet.kt
  analytics/     — AnalyticsScreen.kt
  review/        — ReviewScreen.kt
  settings/      — SettingsScreen.kt + sub-screens
  addtransaction/— AddTransactionScreen.kt
  onboarding/    — OnboardingScreen.kt
  common/        — CategoryIcon.kt (icon map), TimeframeSelector.kt
  util/          — FormatUtils.kt (formatInr, formatInrCompact, formatFullDate)
```

**Key utilities available:**
- `FormatUtils.formatInr(amount)` → "₹ 1,234.50"
- `FormatUtils.formatInrCompact(amount)` → "₹1.2K" / "₹2.3L"
- `categoryUi(iconKey, colorHex)` → returns `CategoryUi(icon: ImageVector, color: Color)`

**Category icons available (45 total):**
food_delivery, dining, groceries, shopping, transport, fuel, utilities, subscriptions,
entertainment, healthcare, investment, transfer_personal, transfer_self, bank_charges,
rent, salary, education, travel, fitness, personal_care, insurance, tax, charity,
office, pet, baby, alcohol, coffee, hotel, gift, electronics, clothing, home_decor,
books, sports, gaming, music, art, photography, car, bike, atm, wallet, emi, loan, other

---

## 10. Design Deliverables Requested

Please redesign the following files completely:

1. **`ui/theme/Color.kt`** — define a vibrant, bright colour palette with proper light/dark variants
2. **`ui/theme/Theme.kt`** — apply new colours to MaterialTheme
3. **`ui/theme/Type.kt`** — modern typography (consider Poppins/Nunito for headers)
4. **`ui/dashboard/DashboardScreen.kt`** — full redesign with premium cards, gradient hero, vibrant chart
5. **`ui/transactions/TransactionsScreen.kt`** — vibrant category chips, colourful rows
6. **`ui/transactions/TransactionDetailSheet.kt`** — coloured header strip, polished category grid
7. **`ui/onboarding/OnboardingScreen.kt`** — full-screen vibrant onboarding
8. **`ui/review/ReviewScreen.kt`** — engaging review cards
9. **`ui/settings/SettingsScreen.kt`** — modern grouped settings
10. **`ui/common/TimeframeSelector.kt`** — colourful, pill-shaped selector

---

## 11. Constraints

- **Jetpack Compose only** (no XML layouts, no Views except MPAndroidChart via AndroidView)
- **Material 3** component library (`androidx.compose.material3.*`)
- **No new dependencies** beyond what's listed (no Coil, no Lottie, no additional libs)
- All animations must use Compose's built-in `animateContentSize`, `AnimatedVisibility`, `animate*AsState`
- Must support both **light and dark mode**
- No internet, no external image loading — all icons are Material Icons (Extended set available)
- `₹` symbol is always used (not "Rs" or "INR") in display text
- App package: `com.expensetracker`
- All existing ViewModels and state classes stay unchanged — only redesign the `@Composable` UI layer

---

*Document version: 1.0 · Generated from live codebase · May 2026*
