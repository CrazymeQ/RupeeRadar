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
