# UI functional requirements

Behaviour agreed with the owner, page by page. **Any redesign or restyle must keep all of it.**
Change an item only when the owner asks.

## Home (agreed 2026-12-04)

- No greeting/title header and no bell.
- No Expenses/Income switch.
- No bank filter buttons.
- No Today / Yesterday / This Week cards, and no separate period chip row.
- The total is a **270° ring graph of colour-coded categories** on the page itself (no rectangular
  card), with the total expense in the middle.
- **Touching a category** on the ring (or its legend entry) shows that category's expense in the
  middle; touching it again or the middle returns to the total.
- **Double tapping the graph** opens the Transactions tab filtered to exactly the payments behind
  it: a category (segment or legend entry) for the shown period, or the middle for the whole
  period. Transactions shows what is selected, with a way to clear it.
- **Back returns to Home exactly as it was left**: same unit and period, the same category still
  selected on the ring, and the same scroll position.
- Above the ring: a **Day / Week / Month** switch. The selected unit drives what Home shows for
  the period: total, ring, payment count, income, top categories and recent transactions.
- **Swipe anywhere on the graph right = previous period** (yesterday, last week, last month);
  **swipe left = next**. It never goes past the current period.
- The ‹ › arrows pair with the swipes: ‹ = swipe right (previous), › = swipe left (next). Every
  quick repeat counts.
- The period is labelled with dates. Weeks run Monday–Sunday; months start on the salary day.
- Switching unit jumps back to the current period. The chosen unit is remembered.
- Budgets (monthly limits) show only in Month.
- Income for the period is a line of text inside the graph.
- The SMS capture warning and unread-SMS count stay, but small: a short label each, shown only when
  there is something to fix.

### Not yet reviewed
Need-review banner, safe-to-spend, insights, weekly chart, commitments, accounts, budgets,
top categories, recent transactions, add button. Review these before changing them.

## Transactions (agreed 2026-12-04)

- No row of category chips (All / Bank charges / …); category is chosen in the filter.
- Search must work: it stays at the top, keeps up with typing, and looks through **all dates**.
  It matches merchant name, note, tags, category, exact amount, date ("4 dec", "04/12", "friday",
  "yesterday"), paid by (UPI, card, cash…), account / bank / ending digits, type and bank
  reference. Several words must all match ("swiggy card dec").
- The **period tabs stay visible while searching**, with "All dates" selected to begin with;
  choosing a period narrows the search results to it.
- The **back gesture leaves search** (clearing search and filters) and shows the plain
  Transactions list; only the next Back leaves the tab.
- **Typing part of a name suggests completions** from the user's own entries (names, categories,
  paid by, accounts), most relevant first; tapping one searches it.
- Filtering is simple and compact: one filter button; the panel is a short list with one line per
  choice, each opening its own list (no walls of chips). Every choice applies at once; what is
  applied shows as chips under the search box that remove themselves when tapped.
- **Sort** by newest, amount high to low, or amount low to high.
- **Amount** is a lower and an upper limit typed by the user (either optional), not preset ranges.
- **Accounts are listed once each**, even when stored under several sender codes.

## Edit transaction (agreed 2026-12-07)

- Simple, with as few places to complicate as possible. In order: amount and merchant (edited in
  place); a line of date · time with a **paid by** list on the right; **category and note side by side**; a line of
  small text links, **Split payment** left and **Show full message** right (never a large
  button); then one bottom line with **Delete, a small quiet More link, and
  Save**. More's fields open above that line.
- **More** holds: type, account, tags, exclude from totals, and linking (only for refunds or
  already linked rows).
- Not on this page: mark as recurring (use Settings → Recurring), "these are duplicates"
  (use Delete), "why this category?".
- Field changes, including exclude, apply on Save.

## Analytics (agreed 2026-12-07)

- Least complicated: **one period control** (Month / Year with ‹ ›) drives the whole page. Both its rows **stay fixed at the top**
  while the page scrolls.
- Four things, each answering one question: running total against the previous period (with a
  one-sentence verdict and a likely total); money in and out by month; one sorted category bar
  list with the change against before; the five merchants paid most.
- Recurring bills against everything else is a single line of text.
- Tapping a category, merchant or month opens exactly those payments in Transactions.
- No donut, no separate breakdown table, no compare section, no spending calendar, no surge chips
  or insight cards. Spend by tag stays as a link; CSV export is an icon.
