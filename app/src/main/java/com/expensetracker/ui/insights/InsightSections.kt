package com.expensetracker.ui.insights

import com.expensetracker.ui.common.capFontScale
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.EventRepeat
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.expensetracker.data.cycle.MonthCycle
import com.expensetracker.data.insights.Insights
import com.expensetracker.data.insights.SpendPlan
import com.expensetracker.ui.theme.SemDanger
import com.expensetracker.ui.theme.Space
import com.expensetracker.widget.WidgetFormat

private val inr: (Long) -> String = com.expensetracker.ui.settings.DisplayPrefs::headline

/** "Safe to spend today" — the big number (spec Phase 6). */
@Composable
fun PlanCard(vm: InsightsViewModel) {
    val snap by vm.snapshot.collectAsState()
    val plan = snap?.plan ?: return
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.sm)) {
        Column(Modifier.padding(Space.lg), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Safe to spend today", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
            if (plan.safeTodayPaise != null) {
                Text(inr(plan.safeTodayPaise), style = MaterialTheme.typography.displaySmall.capFontScale(), maxLines = 1, fontWeight = FontWeight.SemiBold,
                    color = if (plan.safeTodayPaise == 0L) SemDanger else MaterialTheme.colorScheme.onPrimaryContainer)
                Text(when (plan.source) {
                    SpendPlan.BudgetSource.BUDGET -> "Budget ${inr(plan.budgetPaise!!)} · ${plan.daysLeft} days left"
                    else -> "Based on your usual month (${inr(plan.budgetPaise!!)}, last 3 months) · ${plan.daysLeft} days left"
                }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
            } else {
                Text("Keep tracking for a month or set a budget to see this.", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            HorizontalDivider(Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.15f))
            Row(horizontalArrangement = Arrangement.spacedBy(Space.lg)) {
                Stat("Spent", inr(plan.spentPaise))
                if (plan.remainingBillsPaise > 0) Stat("Bills due", inr(plan.remainingBillsPaise))
                Stat("Month-end forecast", inr(plan.forecastPaise), if (plan.overBy != null) SemDanger else null)
            }
            plan.overBy?.let { Text("On this pace you'd go ${inr(it)} over.", style = MaterialTheme.typography.labelSmall, color = SemDanger) }
        }
    }
}

@Composable
private fun Stat(label: String, value: String, color: androidx.compose.ui.graphics.Color? = null) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f))
        Text(value, style = MaterialTheme.typography.titleSmall, color = color ?: MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

/** Plain-language cards, scrolling sideways. */
@Composable
fun InsightCards(vm: InsightsViewModel, title: String = "Insights") {
    val snap by vm.snapshot.collectAsState()
    val cards = snap?.cards.orEmpty()
    if (cards.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(top = Space.md)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = Space.lg))
        Spacer(Modifier.height(Space.sm))
        LazyRow(contentPadding = PaddingValues(horizontal = Space.lg), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
            items(cards, key = { it.kind.name + it.title }) { InsightCard(it) }
        }
    }
}

@Composable
private fun InsightCard(card: Insights.Card) {
    val (icon, tint) = when (card.kind) {
        Insights.Kind.CATEGORY_UP -> Icons.AutoMirrored.Filled.TrendingUp to SemDanger
        Insights.Kind.CATEGORY_DOWN -> Icons.AutoMirrored.Filled.TrendingDown to MaterialTheme.colorScheme.primary
        Insights.Kind.TOP_MERCHANT -> Icons.Filled.Storefront to MaterialTheme.colorScheme.primary
        Insights.Kind.SUBSCRIPTIONS -> Icons.Filled.Subscriptions to MaterialTheme.colorScheme.primary
        Insights.Kind.SAVINGS_RATE -> Icons.Filled.Savings to MaterialTheme.colorScheme.primary
    }
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.width(260.dp)) {
        Column(Modifier.padding(Space.md), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                Text(card.title, style = MaterialTheme.typography.titleSmall, maxLines = 1)
            }
            Text(card.text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3)
        }
    }
}

/** One-time suggestion: "Your salary arrives around the 28th — start your month then?" */
@Composable
fun SalaryOfferCard(vm: InsightsViewModel) {
    val offer by vm.salaryOffer.collectAsState()
    val s = offer ?: return
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.xs)) {
        Column(Modifier.padding(Space.md)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.EventRepeat, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                Text("Start your month on payday?", style = MaterialTheme.typography.titleSmall)
            }
            Text("Your salary (about ${inr(s.typicalPaise)}) has arrived on the ${MonthCycle.dayLabel(s.suggestedStartDay)} or later " +
                "for ${s.months} months. Months, budgets and insights can run from that day. Change it any time in Settings.",
                style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = vm::dismissSalaryOffer) { Text("Not now") }
                Button(onClick = { vm.acceptSalaryDay(s.suggestedStartDay) }) { Text("Start on the ${MonthCycle.dayLabel(s.suggestedStartDay)}") }
            }
        }
    }
}
