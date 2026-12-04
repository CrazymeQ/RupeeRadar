package com.expensetracker.debug

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.expensetracker.data.db.CategoryEntity
import com.expensetracker.data.db.Direction
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.data.db.TxnType
import com.expensetracker.ui.common.HeroCard
import com.expensetracker.ui.common.TransactionRow
import com.expensetracker.ui.dashboard.ComposeBarChart
import com.expensetracker.ui.dashboard.DashBudgetBar
import com.expensetracker.ui.dashboard.DashCategorySpendRow
import com.expensetracker.ui.dashboard.WeekDay
import com.expensetracker.ui.theme.RupeeRadarTheme
import com.expensetracker.ui.transactions.SwipeRow
import com.expensetracker.ui.transactions.TxListItem
import com.expensetracker.ui.util.FormatUtils

/**
 * Debug builds only: the real components fed with invented data, to find what
 * breaks. Reads nothing from the database.
 *
 *   adb shell am start -n com.expensetracker.debug/com.expensetracker.debug.UiLabActivity \
 *       --es data worst --ef font 2.0
 */
class UiLabActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val startWorst = intent.getStringExtra("data") == "worst"
        val font = intent.getFloatExtra("font", 1f)
        setContent {
            RupeeRadarTheme {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, font)) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Lab(startWorst) }
                }
            }
        }
    }
}

private data class Sample(val merchant: String?, val paise: Long, val category: String, val type: TxnType = TxnType.EXPENSE)

private val demo = listOf(
    Sample("Swiggy", 45_000, "Food"),
    Sample("Uber", 23_800, "Transport"),
    Sample("Salary", 8_500_000, "Income", TxnType.INCOME),
)

private val worst = listOf(
    Sample("Shri Venkateshwara Super Speciality Hospital and Research Centre", 1_23_45_678_90, "Health, Wellness and Personal Care Expenses"),
    Sample("bartholomew.fitzgerald.longname@okhdfcbank", 100, "Transfers - Personal", TxnType.TRANSFER),
    Sample("श्री गणेश किराना स्टोर 🛒", 99_999_999_900, "Groceries", TxnType.REFUND),
    Sample("J", 0, "Food"),
    Sample(null, 9_999_900, "Uncategorised", TxnType.CC_BILL_PAYMENT),
)

@Composable
private fun Lab(startWorst: Boolean) {
    var bad by remember { mutableStateOf(startWorst) }
    val rows = if (bad) worst else demo
    val total = rows.sumOf { it.paise }
    var swipeExcluded by remember { mutableStateOf(false) }
    var swipes by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        SwipeRow(excluded = swipeExcluded, enabled = true, onDelete = {},
            onToggleExclude = { swipeExcluded = !swipeExcluded; swipes++ }) {
            Text("Swipe test: ${if (swipeExcluded) "EXCLUDED" else "INCLUDED"} (actions: $swipes)",
                Modifier.fillMaxWidth().padding(24.dp))
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            var period by remember { mutableStateOf(com.expensetracker.ui.util.HomePeriod()) }
            val labNow = System.currentTimeMillis()
            val n = -period.offset
            val ring = if (bad) listOf(9_80_00_000_00L, 7_40_000_00L, 100L, 100L, 50L, 20L, 10L) else listOf(9_80_000L, 7_40_000L, 6_12_000L, 5_60_000L, 2_50_000L)
            val names = if (bad) listOf("Health, Wellness and Personal Care Expenses", "Uncategorised", "श्री गणेश किराना", "Food", "J", "Bills", "Other")
                        else listOf("Shopping", "Bills", "Food", "Groceries", "Transport")
            val colors = listOf(0xFF7C3AED, 0xFFFF5757, 0xFFFFAB40, 0xFF06D6A0, 0xFF3B82F6, 0xFFB645D9, 0xFF8E8D97)
            val slices = ring.mapIndexed { i, v -> com.expensetracker.ui.dashboard.RingSlice(i.toLong(), names[i], androidx.compose.ui.graphics.Color(colors[i]), v + n * 1_000L) }
            var picked by remember(period) { mutableStateOf<Long?>(null) }
            com.expensetracker.ui.dashboard.PeriodRing(
                picked = picked, onPick = { picked = it },
                unit = period.unit, dateLabel = period.label(labNow, 1),
                totalPaise = slices.sumOf { it.paise }, caption = "${23 + n} payments",
                footnote = "+ ₹85,000 received", slices = slices, money = FormatUtils::formatInr,
                canGoNext = period.canGoNext,
                onUnit = { period = com.expensetracker.ui.util.HomePeriod(it) },
                onShift = { period = period.shift(it) },
            )
            Text("offset ${period.offset} · ${period.unit.label}", Modifier.padding(horizontal = 16.dp))
            HeroCard(
                eyebrow = "THIS MONTH · TOTAL SPENT", amountInr = FormatUtils.formatInr(total),
                subtitle = "across ${if (bad) 12_847 else 47} transactions", trendPct = if (bad) 48_210 else 12,
                monthProgress = 0.27f, modifier = Modifier.padding(horizontal = 16.dp),
            )
            rows.forEachIndexed { i, s ->
                val credit = s.type == TxnType.INCOME || s.type == TxnType.REFUND
                TxListItem(
                    tx = TransactionEntity(
                        id = i.toLong(), rawSource = "MANUAL", rawSender = null, rawBody = "", amountPaise = s.paise,
                        occurredAt = 1_796_300_000_000, merchant = s.merchant, accountTail = null, categoryId = 1,
                        confidence = 1f, needsReview = false, direction = if (credit) Direction.CREDIT else Direction.DEBIT,
                        type = s.type, hash = "lab$i", excludeFromStats = bad && i == 1,
                    ),
                    category = CategoryEntity(1, s.category, "#F4A261", "food", true),
                    splitCount = if (bad && i == 0) 12 else 0, isSelected = false, onClick = {}, onLongClick = {},
                )
            }
            TransactionRow(
                merchant = rows[0].merchant ?: "Unknown", categoryName = rows[0].category,
                categoryIcon = Icons.Filled.Restaurant, categoryColor = Color(0xFFF4A261), categoryColorSoft = Color(0x22F4A261),
                amountInr = FormatUtils.formatInr(rows[0].paise), time = "5:43 pm", isExpense = true, onClick = {},
                modifier = Modifier.padding(horizontal = 16.dp), badge = if (bad) "Card payment" else null,
            )
            Box(Modifier.padding(horizontal = 16.dp)) {
                ComposeBarChart(
                    days = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun").mapIndexed { i, d ->
                        WeekDay(d, if (!bad) (i + 1) * 40_000L else if (i == 2) 99_999_999_900 else 0, i == 6)
                    },
                    selectedDay = null, onDayClick = {},
                )
            }
            DashBudgetBar(
                if (bad) "Health, Wellness and Personal Care Expenses" else "Food",
                if (bad) 99_999_999_900 else 420_000, if (bad) 100 else 600_000, Color(0xFFF4A261),
            )
            DashCategorySpendRow(CategoryEntity(1, rows[0].category, "#F4A261", "food", true), rows[0].paise, total)
        }
        Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, androidx.compose.ui.Alignment.CenterHorizontally)) {
            FilterChip(!bad, { bad = false }, { Text("Demo data") })
            FilterChip(bad, { bad = true }, { Text("Worst case") })
        }
    }
}
