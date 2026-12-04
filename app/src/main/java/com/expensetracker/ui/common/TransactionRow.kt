package com.expensetracker.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.expensetracker.ui.theme.RupeeShape
import com.expensetracker.ui.theme.RupeeText
import com.expensetracker.ui.theme.SemDanger
import com.expensetracker.ui.theme.SemSuccess
import com.expensetracker.ui.theme.Size
import com.expensetracker.ui.theme.Space

/**
 * One transaction row — used on Dashboard "Recent" + Transactions screen list.
 *
 *   • Icon container (40dp, rounded 12dp, soft tinted background)
 *   • Merchant name (titleMedium, primary text)
 *   • Category name (labelMedium, muted)
 *   • Amount — coral if expense, mint-green if income
 *   • Time (right, smaller, muted)
 */
@Composable
fun TransactionRow(
    merchant: String,
    categoryName: String,
    categoryIcon: ImageVector,
    categoryColor: Color,
    categoryColorSoft: Color,
    amountInr: String,
    time: String,
    isExpense: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Grey badge for transfers / card payments / refunds; amount turns neutral. */
    badge: String? = null,
    /** merchantKey, for a stable avatar colour. */
    avatarKey: String? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.md),
        modifier = modifier
            .fillMaxWidth()
            .clip(RupeeShape.md)
            .semantics(mergeDescendants = true) {
                contentDescription = A11yText.row(merchant, isExpense, amountInr, categoryName, time, badge)
            }
            .clickable(onClick = onClick)
            .padding(horizontal = Space.xs, vertical = Space.sm),
    ) {
        MerchantAvatar(merchant, avatarKey, categoryIcon, categoryColor, size = Size.iconBoxMd)

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text  = merchant,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (badge != null) TypeBadge(badge)
            }
            Text(
                text  = categoryName,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }

        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text  = if (isExpense) "- $amountInr" else "+ $amountInr",
                style = RupeeText.amountLarge,
                color = when {
                    badge != null -> MaterialTheme.colorScheme.onSurfaceVariant
                    isExpense     -> SemDanger
                    else          -> SemSuccess
                },
            )
            Text(
                text  = time,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
