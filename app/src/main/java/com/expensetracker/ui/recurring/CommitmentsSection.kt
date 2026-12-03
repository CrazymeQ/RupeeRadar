package com.expensetracker.ui.recurring

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.expensetracker.data.recurring.RecurringSchedule
import com.expensetracker.ui.theme.SemSuccess
import com.expensetracker.ui.theme.SemWarning
import com.expensetracker.ui.theme.SemDanger
import com.expensetracker.ui.theme.SemWarningSoft
import com.expensetracker.ui.theme.Space
import com.expensetracker.ui.util.FormatUtils

/** Home: "Monthly commitments" — totals, a row of due / paid cards, suggestions chip, reminders prompt. */
@Composable
fun CommitmentsSection(vm: RecurringViewModel, onSeeAll: () -> Unit) {
    val s by vm.state.collectAsState()
    if (s.loading || (s.commitments.isEmpty() && s.suggestions.isEmpty())) return
    val setReminders = rememberReminderSetter(vm)

    Column(Modifier.fillMaxWidth().padding(top = Space.xl)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Space.lg), verticalAlignment = Alignment.CenterVertically) {
            Text("Monthly commitments", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            TextButton(onClick = onSeeAll) { Text("See all") }
        }
        if (s.billsPerMonthPaise > 0 || s.investPerMonthPaise > 0) {
            Text(
                listOfNotNull(
                    s.billsPerMonthPaise.takeIf { it > 0 }?.let { "Bills & EMIs ${FormatUtils.formatInr(it)}/mo" },
                    s.investPerMonthPaise.takeIf { it > 0 }?.let { "Investments ${FormatUtils.formatInr(it)}/mo" }
                ).joinToString("  ·  "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = Space.lg)
            )
        }
        if (s.commitments.isNotEmpty()) {
            LazyRow(contentPadding = PaddingValues(horizontal = Space.lg, vertical = Space.sm), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                items(s.commitments, key = { it.key }) { CommitmentCard(it, onSeeAll) }
            }
        }
        Row(Modifier.padding(horizontal = Space.lg), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
            if (s.suggestions.isNotEmpty()) {
                AssistChip(onClick = onSeeAll, label = { Text("${s.suggestions.size} suggestion${if (s.suggestions.size == 1) "" else "s"} to review") })
            }
            if (!s.remindersEnabled) {
                AssistChip(onClick = { setReminders(true) }, label = { Text("Remind me 3 days before") },
                    leadingIcon = { Icon(Icons.Filled.NotificationsActive, null, Modifier.size(18.dp)) })
            }
        }
    }
}

@Composable
private fun CommitmentCard(c: RecurringSchedule.Commitment, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.width(150.dp).clickable(onClick = onClick)
    ) {
        Column(Modifier.padding(Space.md), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            Text(c.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(FormatUtils.formatInr(c.amountPaise), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            when {
                c.paid -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.CheckCircle, null, tint = SemSuccess, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp)); Text("Paid", style = MaterialTheme.typography.labelSmall, color = SemSuccess)
                }
                else -> Text(
                    dueText(c.daysUntilDue),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (c.daysUntilDue < 0) SemDanger else SemWarning,
                    modifier = Modifier.background(SemWarningSoft, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
            c.monthsRemaining?.let { Text("$it months left", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (c.isInvestment) Text("SIP", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

fun dueText(days: Int) = when {
    days < 0 -> "Overdue ${-days} day${if (days == -1) "" else "s"}"
    days == 0 -> "Due today"
    days == 1 -> "Due tomorrow"
    else -> "Due in $days days"
}
