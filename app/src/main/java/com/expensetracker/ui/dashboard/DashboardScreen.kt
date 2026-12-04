package com.expensetracker.ui.dashboard

import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.material.icons.filled.Sms
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.RateReview
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.expensetracker.data.db.CategoryEntity
import com.expensetracker.data.db.isDebit
import com.expensetracker.ui.common.HeroCard
import com.expensetracker.ui.common.TimeframeSelector
import com.expensetracker.ui.common.TransactionRow
import com.expensetracker.ui.common.categoryUi
import com.expensetracker.ui.theme.*
import com.expensetracker.ui.util.FormatUtils
import com.expensetracker.ui.util.Timeframe
import java.util.Calendar

@Composable
fun DashboardScreen(
    onReviewClick: () -> Unit,
    onTransactionClick: (Long) -> Unit,
    onRecurringClick: () -> Unit,
    onFixCapture: () -> Unit,
    onUnrecognizedClick: () -> Unit,
    vm: DashboardViewModel = viewModel(),
    statusVm: com.expensetracker.ui.capture.HomeStatusViewModel = viewModel(),
    insightsVm: com.expensetracker.ui.insights.InsightsViewModel = viewModel(),
    recurringVm: com.expensetracker.ui.recurring.RecurringViewModel = viewModel()
) {
    val state   by vm.uiState.collectAsState()
    val catById  = state.categories.associateBy { it.id }

    if (state.isLoading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = BrandViolet)
        }
        return
    }

    // Share of the user's month gone (cycle from their salary day). UI fraction, not money.
    val cycleDay by com.expensetracker.data.cycle.MonthCycle.startDay.collectAsState()
    val cycle = remember(cycleDay) { com.expensetracker.data.cycle.MonthCycle.current() }
    val monthProgress = cycle.dayIndex(System.currentTimeMillis()).toFloat() / cycle.lengthDays
    var highlightedDay by remember { mutableStateOf<WeekDay?>(null) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = 96.dp)
    ) {

        // ── Greeting header ───────────────────────────────────────────────────
        item(key = "greeting") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Space.lg, vertical = Space.md),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text  = "RUPEERADAR",
                        style = MaterialTheme.typography.labelSmall,
                        color = BrandViolet
                    )
                    Text(
                        text  = if (state.tabMode == TabMode.EXPENSE) "Your Spending" else "Your Income",
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RupeeShape.sm)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector        = Icons.Default.Notifications,
                        contentDescription = null,
                        tint               = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier           = Modifier.size(20.dp)
                    )
                }
            }
        }

        // ── Expense / Income segmented toggle ─────────────────────────────────
        item(key = "toggle") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Space.lg)
                    .clip(RupeeShape.sm)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                TabMode.entries.forEach { mode ->
                    val selected = state.tabMode == mode
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .then(
                                if (selected)
                                    Modifier.clip(RupeeShape.sm).background(PrimaryActionBrush)
                                else Modifier
                            )
                            .clickable { vm.setTabMode(mode) }
                            .padding(vertical = 11.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text  = if (mode == TabMode.EXPENSE) "Expenses" else "Income",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) Color.White
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // ── Bank filter chips ─────────────────────────────────────────────────
        item(key = "bank_filter") {
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = Space.lg, vertical = Space.sm),
                horizontalArrangement = Arrangement.spacedBy(Space.sm)
            ) {
                BankFilter.entries.forEach { filter ->
                    BankFilterChip(
                        label    = filter.label,
                        isAll    = filter == BankFilter.ALL,
                        selected = state.bankFilter == filter,
                        onClick  = { vm.setBankFilter(filter) }
                    )
                }
            }
        }

        // ── Hero card ─────────────────────────────────────────────────────────
        item(key = "hero_card") {
            val isExpense = state.tabMode == TabMode.EXPENSE
            val heroAmt   = if (isExpense) state.totalSpend else state.totalIncome
            val txCount   = state.recentTransactions.size
            HeroCard(
                eyebrow       = "${state.timeframe.label.uppercase()}" +
                    (if (cycleDay != 1 && state.timeframe == Timeframe.ThisMonth)
                        " (${FormatUtils.formatShortDate(cycle.start)} – ${FormatUtils.formatShortDate(cycle.end)})".uppercase() else "") +
                    " · ${if (isExpense) "TOTAL SPENT" else "TOTAL INCOME"}",
                amountInr     = if (com.expensetracker.ui.settings.DisplayPrefs.compactAmounts.collectAsState().value) com.expensetracker.money.Money.formatLakh(heroAmt) else FormatUtils.formatInr(heroAmt),
                subtitle      = "across $txCount transaction${if (txCount != 1) "s" else ""}",
                monthProgress = if (state.timeframe == Timeframe.ThisMonth) monthProgress else null,
                modifier      = Modifier.padding(horizontal = Space.lg, vertical = Space.sm)
            )
        }

        // ── Summary stat cards (Today / Yesterday / This Week) ────────────────
        item(key = "summary_cards") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Space.lg, vertical = Space.xs),
                horizontalArrangement = Arrangement.spacedBy(Space.sm)
            ) {
                DashStatCard("Today",     state.todaySpend,     Modifier.weight(1f))
                DashStatCard("Yesterday", state.yesterdaySpend, Modifier.weight(1f))
                DashStatCard("This Week", state.weekSpend,      Modifier.weight(1f))
            }
        }

        // ── Safe to spend + insights (Phase 6) ────────────────────────────────
        if (state.tabMode == TabMode.EXPENSE) {
            item(key = "salary_offer") { com.expensetracker.ui.insights.SalaryOfferCard(insightsVm) }
            item(key = "plan") { com.expensetracker.ui.insights.PlanCard(insightsVm) }
            item(key = "insights") { com.expensetracker.ui.insights.InsightCards(insightsVm) }
        }

        // ── Timeframe selector ────────────────────────────────────────────────
        item(key = "timeframe") {
            TimeframeSelector(
                selected = state.timeframe,
                onSelect = { vm.setTimeframe(it) }
            )
        }

        // ── Weekly bar chart ──────────────────────────────────────────────────
        item(key = "weekly_chart") {
            WeeklyChartSection(
                state          = state,
                highlightedDay = highlightedDay,
                onPrevWeek     = { vm.previousChartWeek() },
                onNextWeek     = { vm.nextChartWeek() },
                onDaySelected  = { day ->
                    highlightedDay = if (highlightedDay == day) null else day
                }
            )
        }

        // ── Capture health + unrecognized SMS (Phase 5) ───────────────────────
        item(key = "capture_status") {
            com.expensetracker.ui.capture.CaptureStatusSection(statusVm, onFixCapture, onUnrecognizedClick)
        }

        // ── Needs-review banner ───────────────────────────────────────────────
        if (state.tabMode == TabMode.EXPENSE && state.reviewCount > 0) {
            item(key = "review_banner") {
                ReviewBanner(count = state.reviewCount, onClick = onReviewClick)
            }
        }

        // ── Monthly commitments (Phase 4) ─────────────────────────────────────
        if (state.tabMode == TabMode.EXPENSE) {
            item(key = "commitments") {
                com.expensetracker.ui.recurring.CommitmentsSection(recurringVm, onSeeAll = onRecurringClick)
            }
        }

        // ── Account balances (Phase 5) ────────────────────────────────────────
        if (state.tabMode == TabMode.EXPENSE) {
            item(key = "accounts") { com.expensetracker.ui.capture.AccountsCard(statusVm) }
        }

        // ── Budget bars ───────────────────────────────────────────────────────
        if (state.tabMode == TabMode.EXPENSE && state.budgets.isNotEmpty()) {
            item(key = "budgets_header") {
                DashSectionHeader(
                    title    = "Budgets",
                    modifier = Modifier.padding(
                        start = Space.lg, top = Space.xl, bottom = Space.xs
                    )
                )
            }
            items(state.budgets, key = { "budget_${it.id}" }) { budget ->
                val cat   = if (budget.categoryId != null) catById[budget.categoryId] else null
                // A parent's budget covers its sub-categories; a sub-category's covers just itself.
                val spent = if (budget.categoryId != null)
                    state.categorySpend.firstOrNull { it.categoryId == budget.categoryId }?.total
                        ?: state.rawCategorySpend[budget.categoryId] ?: 0L
                else state.totalSpend
                DashBudgetBar(
                    label = cat?.name ?: "Total",
                    spent = spent,
                    limit = budget.monthlyLimitPaise,
                    color = if (cat != null) categoryColorFor(cat.colorHex) else BrandViolet
                )
            }
        }

        // ── Top categories ────────────────────────────────────────────────────
        if (state.tabMode == TabMode.EXPENSE && state.categorySpend.isNotEmpty()) {
            item(key = "categories_header") {
                DashSectionHeader(
                    title    = "Top Categories",
                    modifier = Modifier.padding(
                        start = Space.lg, top = Space.xl, bottom = Space.xs
                    )
                )
            }
            items(state.categorySpend.take(5), key = { "cat_${it.categoryId}" }) { sum ->
                val cat = catById[sum.categoryId]
                if (cat != null) DashCategorySpendRow(cat, sum.total, state.totalSpend)
            }
        }

        // ── Recent transactions ───────────────────────────────────────────────
        if (state.recentTransactions.isEmpty() && !state.isLoading) {
            item(key = "empty_home") {
                com.expensetracker.ui.common.EmptyState(
                    icon  = Icons.Filled.Sms,
                    title = if (state.tabMode == TabMode.EXPENSE) "No spends here yet" else "No income here yet",
                    body  = "Bank and UPI messages on this phone are read here, on the phone — nothing is uploaded. " +
                            "Add a cash spend with +.",
                    actionLabel = "How capture works",
                    onAction = onFixCapture
                )
            }
        }
        if (state.recentTransactions.isNotEmpty()) {
            item(key = "recent_header") {
                DashSectionHeader(
                    title    = if (state.tabMode == TabMode.EXPENSE) "Recent Expenses" else "Recent Income",
                    modifier = Modifier.padding(
                        start = Space.lg, top = Space.xl, bottom = Space.xs
                    )
                )
            }
            items(state.recentTransactions, key = { "tx_${it.id}" }) { tx ->
                val cat      = catById[tx.categoryId]
                val ui       = if (cat != null) categoryUi(cat.iconKey, cat.colorHex) else null
                val catColor = if (cat != null) categoryColorFor(cat.colorHex) else BrandViolet
                TransactionRow(
                    merchant          = tx.merchant ?: "Unknown",
                    categoryName      = cat?.name
                        ?: if (tx.needsReview) "Needs Review" else "Uncategorised",
                    categoryIcon      = ui?.icon ?: Icons.Default.Category,
                    categoryColor     = catColor,
                    categoryColorSoft = catColor.copy(alpha = 0.13f),
                    amountInr         = FormatUtils.formatInr(tx.amountPaise),
                    time              = FormatUtils.formatTime(tx.occurredAt),
                    isExpense         = tx.isDebit,
                    badge             = com.expensetracker.ui.util.Labels.badge(tx.type, tx.status),
                    onClick           = { onTransactionClick(tx.id) },
                    modifier          = Modifier.padding(horizontal = Space.md),
                    avatarKey         = tx.merchantKey
                )
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Bank filter chip
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun BankFilterChip(
    label: String,
    isAll: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val bg: Brush = when {
        selected && isAll -> Brush.linearGradient(
            listOf(BrandViolet.copy(alpha = 0.20f), BrandCoral.copy(alpha = 0.20f))
        )
        selected -> Brush.linearGradient(
            listOf(BrandViolet.copy(alpha = 0.20f), BrandIndigo.copy(alpha = 0.15f))
        )
        else -> Brush.linearGradient(
            listOf(
                MaterialTheme.colorScheme.surfaceVariant,
                MaterialTheme.colorScheme.surfaceVariant
            )
        )
    }
    Box(
        modifier = Modifier
            .clip(RupeeShape.pill)
            .background(bg)
            .then(
                if (selected) Modifier.border(0.5.dp, BrandViolet, RupeeShape.pill)
                else Modifier
            )
            .clickable(onClick = onClick)
            .padding(horizontal = Space.md, vertical = Space.xs),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text  = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) BrandViolet
                    else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Stat card (Today / Yesterday / This Week)
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun DashStatCard(label: String, amount: Long, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .height(Size.statCardHeight)
            .clip(RupeeShape.md)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(0.5.dp, MaterialTheme.colorScheme.outline, RupeeShape.md)
            .padding(horizontal = Space.md, vertical = Space.sm),
        contentAlignment = Alignment.CenterStart
    ) {
        Column {
            Text(
                text     = label,
                style    = MaterialTheme.typography.labelSmall,
                color    = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Spacer(Modifier.height(Space.xxs))
            Text(
                text     = FormatUtils.formatInrCompact(amount),
                style    = MaterialTheme.typography.titleMedium,
                color    = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Weekly chart section (navigation + Compose bar chart)
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun WeeklyChartSection(
    state: DashboardUiState,
    highlightedDay: WeekDay?,
    onPrevWeek: () -> Unit,
    onNextWeek: () -> Unit,
    onDaySelected: (WeekDay) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Space.lg, vertical = Space.sm)
            .clip(RupeeShape.lg)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(0.5.dp, MaterialTheme.colorScheme.outline, RupeeShape.lg)
            .padding(Space.md)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onPrevWeek, modifier = Modifier.size(32.dp)) {
                Icon(
                    Icons.Filled.ChevronLeft,
                    contentDescription = "Previous week",
                    tint     = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text  = state.weekLabel,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (highlightedDay != null) {
                    Text(
                        text  = "${highlightedDay.label}: ${FormatUtils.formatInr(highlightedDay.spendPaise)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = BrandCoral
                    )
                }
            }
            IconButton(
                onClick  = onNextWeek,
                enabled  = state.weekOffset < 0,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    Icons.Filled.ChevronRight,
                    contentDescription = "Next week",
                    tint = if (state.weekOffset < 0) MaterialTheme.colorScheme.onSurface
                           else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.30f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Spacer(Modifier.height(Space.sm))

        ComposeBarChart(
            days         = state.weekDays,
            selectedDay  = highlightedDay,
            onDayClick   = onDaySelected
        )
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Pure-Compose animated bar chart (replaces MPAndroidChart)
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun ComposeBarChart(
    days: List<WeekDay>,
    selectedDay: WeekDay?,
    onDayClick: (WeekDay) -> Unit,
) {
    val maxSpend = days.maxOfOrNull { it.spendPaise }
        .takeIf { it != null && it > 0L } ?: 1L

    // Today's bar subtle pulse: alpha 0.80 ↔ 1.0 over 1.5 s
    val infiniteTransition = rememberInfiniteTransition(label = "chartPulse")
    val todayAlpha by infiniteTransition.animateFloat(
        initialValue  = 0.80f,
        targetValue   = 1.0f,
        animationSpec = infiniteRepeatable(
            animation  = tween(1500, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "todayAlpha"
    )

    Column {
        // Bars row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp),
            horizontalArrangement = Arrangement.spacedBy(Space.xs)
        ) {
            days.forEach { day ->
                val targetFrac = (day.spendPaise.toFloat() / maxSpend).coerceIn(0.04f, 1f)
                // Spring-bounce on initial render and when data changes
                val animFrac by animateFloatAsState(
                    targetValue   = targetFrac,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness    = Spring.StiffnessLow
                    ),
                    label = "bar_${day.label}"
                )
                val barAlpha = when {
                    day.isToday         -> todayAlpha
                    day == selectedDay  -> 1.0f
                    selectedDay != null -> 0.45f
                    else                -> 1.0f
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .semantics(mergeDescendants = true) {
                            contentDescription = "${day.label}${if (day.isToday) " (today)" else ""}, ${FormatUtils.formatInr(day.spendPaise)}"
                            onClick { onDayClick(day); true }
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom
                ) {
                    // Spacer above bar fills remaining height
                    Spacer(Modifier.weight((1f - animFrac).coerceAtLeast(0.001f)))
                    Box(
                        modifier = Modifier
                            .weight(animFrac.coerceAtLeast(0.001f))
                            .fillMaxWidth()
                            .clip(RupeeShape.xs)
                            .alpha(barAlpha)
                            .background(if (day.isToday) BarChartTodayBrush else BarChartBrush)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication        = null,
                                onClick           = { onDayClick(day) }
                            )
                    )
                }
            }
        }

        Spacer(Modifier.height(Space.xs))

        // Day labels
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Space.xs)
        ) {
            days.forEach { day ->
                Text(
                    text      = day.label,
                    modifier  = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style     = MaterialTheme.typography.labelSmall,
                    color     = if (day.isToday) BrandCoral
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines  = 1
                )
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Needs-review banner (pulsing border)
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun ReviewBanner(count: Int, onClick: () -> Unit) {
    val infiniteTransition = rememberInfiniteTransition(label = "reviewPulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue  = 0.25f,
        targetValue   = 0.70f,
        animationSpec = infiniteRepeatable(
            animation  = tween(1000),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )
    val bannerBg = remember {
        Brush.linearGradient(
            colors = listOf(BrandCoral.copy(alpha = 0.20f), BrandAmber.copy(alpha = 0.15f))
        )
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Space.lg, vertical = Space.xs)
            .clip(RupeeShape.lg)
            .background(bannerBg)
            .border(0.5.dp, BrandCoral.copy(alpha = pulseAlpha), RupeeShape.lg)
            .clickable(onClick = onClick)
            .padding(Space.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.md)
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RupeeShape.xs)
                .background(BrandCoral.copy(alpha = 0.25f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.RateReview,
                contentDescription = null,
                tint     = BrandCoral,
                modifier = Modifier.size(18.dp)
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                text  = "$count transaction${if (count != 1) "s" else ""} need review",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text  = "Tap to categorise",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            Icons.Filled.ChevronRight,
            contentDescription = null,
            tint     = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Budget bar
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun DashBudgetBar(label: String, spent: Long, limit: Long, color: Color) {
    val pct = if (limit > 0) (spent.toFloat() / limit).coerceIn(0f, 1f) else 0f
    val animPct by animateFloatAsState(
        targetValue   = pct,
        animationSpec = tween(600),
        label         = "budget_$label"
    )
    val barBrush: Brush = when {
        pct >= 1.0f -> UrgentBrush
        pct >= 0.8f -> Brush.horizontalGradient(listOf(SemWarning, BrandAmber))
        else        -> Brush.horizontalGradient(listOf(color, color.copy(alpha = 0.70f)))
    }

    Column(
        modifier = Modifier.padding(horizontal = Space.lg, vertical = Space.xs)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text  = label,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text  = "${FormatUtils.formatInrCompact(spent)} / ${FormatUtils.formatInrCompact(limit)}",
                style = MaterialTheme.typography.labelMedium,
                color = when {
                    pct >= 1.0f -> SemDanger
                    pct >= 0.8f -> SemWarning
                    else        -> MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
        Spacer(Modifier.height(Space.xs))
        // Track
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RupeeShape.pill)
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            // Fill
            Box(
                modifier = Modifier
                    .fillMaxWidth(animPct)
                    .fillMaxHeight()
                    .clip(RupeeShape.pill)
                    .background(barBrush)
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Category spend row
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun DashCategorySpendRow(cat: CategoryEntity, spent: Long, total: Long) {
    val ui    = categoryUi(cat.iconKey, cat.colorHex)
    val color = categoryColorFor(cat.colorHex)
    val pct   = if (total > 0) (spent * 100 / total).toInt() else 0

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Space.lg, vertical = Space.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.md)
    ) {
        Box(
            modifier = Modifier
                .size(Size.iconBoxSm)
                .clip(RupeeShape.sm)
                .background(color.copy(alpha = 0.13f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                ui.icon,
                contentDescription = null,
                tint     = color,
                modifier = Modifier.size(16.dp)
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                text     = cat.name,
                style    = MaterialTheme.typography.titleSmall,
                color    = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text  = "$pct% of spend",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text  = FormatUtils.formatInrCompact(spent),
            style = RupeeText.amountMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Section header
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun DashSectionHeader(title: String, modifier: Modifier = Modifier) {
    Text(
        text     = title,
        style    = MaterialTheme.typography.titleLarge,
        color    = MaterialTheme.colorScheme.onSurface,
        modifier = modifier
    )
}
