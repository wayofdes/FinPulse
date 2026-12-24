package ru.finpulse.analytics

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import java.time.*
import kotlin.math.*
import kotlinx.coroutines.flow.Flow
import ru.finpulse.model.*
import ru.finpulse.ui.*

data class AnalyticsUiState(
    val slices: List<Pair<String, Long>>,
    val expense: Long,
    val income: Long,
)

object CalculateStatsUseCase {
    operator fun invoke(rows: List<Summary>): AnalyticsUiState {
        val slices =
            rows
                .filter { category(it.categoryId).type == Kind.EXPENSE }
                .groupBy { it.categoryId }
                .map { (id, list) -> id to list.sumOf { it.amount } }
                .sortedByDescending { it.second }
        return AnalyticsUiState(
            slices,
            slices.sumOf { it.second },
            rows.filter { category(it.categoryId).type == Kind.INCOME }.sumOf { it.amount },
        )
    }
}

@Composable
fun PieChartCanvas(state: AnalyticsUiState, c: Currency) {
    var chosen by remember(state) { mutableIntStateOf(0) }
    val angles = state.slices.map { it.second.toFloat() / state.expense * 360 }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Canvas(
            Modifier.size(208.dp).padding(19.dp).pointerInput(state) {
                detectTapGestures { pos ->
                    var angle =
                        (atan2(pos.y - size.height / 2, pos.x - size.width / 2) * 180 / PI + 450) %
                            360
                    for (i in angles.indices) {
                        angle -= angles[i]
                        if (angle < 0) {
                            chosen = i
                            break
                        }
                    }
                }
            }
        ) {
            var start = -90f
            angles.forEachIndexed { i, angle ->
                val gap = if (angles.size == 1) 0f else minOf(1.6f, angle * 0.12f)
                drawArc(
                    category(state.slices[i].first).colorHex.paint(),
                    start + gap / 2,
                    angle - gap,
                    false,
                    style = Stroke(16.dp.toPx()),
                )
                start += angle
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(category(state.slices[chosen].first).title)
            Subtitle("${(angles[chosen]/3.6f).roundToInt()}%")
        }
    }
    state.slices.forEachIndexed { i, (id, n) ->
        Row(
            Modifier.fillMaxWidth().clickable { chosen = i },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CategoryIcon(category(id))
            Text(category(id).title, Modifier.weight(1f).padding(start = 8.dp))
            Text(n.amount(c), fontWeight = if (i == chosen) FontWeight.Bold else FontWeight.Normal)
        }
    }
}

@Composable
fun AnalyticsScreen(l: Ledger, query: (LocalDate, LocalDate) -> Flow<List<Summary>>) {
    val now = LocalDate.now()
    var mode by remember { mutableIntStateOf(1) }
    var from by remember { mutableStateOf(now.withDayOfMonth(1)) }
    var to by remember { mutableStateOf(now) }
    var c by remember { mutableStateOf(Currency.RUB) }
    val all by remember(from, to) { query(from, to) }.collectAsState(emptyList())
    val rows = all.filter { it.currency == c }
    val stats = CalculateStatsUseCase(rows)
    Page("Аналитика") {
        Choices(listOf("7 дней", "Месяц", "Период"), mode) {
            mode = it
            if (it != 2) {
                from = if (it == 0) now.minusDays(6) else now.withDayOfMonth(1)
                to = now
            }
        }
        Row {
            DateButton(from) {
                mode = 2
                from = minOf(it, to)
            }
            DateButton(to) {
                mode = 2
                to = maxOf(it, from)
            }
        }
        Choices(Currency.entries.map { it.name }, c.ordinal) { c = Currency.entries[it] }
        Panel {
            Subtitle("Расходы  " + stats.expense.amount(c))
            Text("Доходы  " + stats.income.amount(c))
            if (stats.expense > 0) PieChartCanvas(stats, c) else Text("Расходов за период нет")
        }
        Subtitle("Динамика по месяцам")
        val groups = l.totals.filter { it.currency == c }.groupBy { it.month }
        var balance = l.accounts.filter { it.currency == c }.sumOf { it.opening }
        groups.toSortedMap().forEach { (month, values) ->
            val v = CalculateStatsUseCase(values)
            balance += v.income - v.expense
            if (month in YearMonth.from(from).toString()..YearMonth.from(to).toString()) {
                Panel {
                    Subtitle(month)
                    Text("Доходы   " + v.income.amount(c))
                    Text("Расходы   " + v.expense.amount(c))
                    AmountText(balance, c)
                    Text("Остаток по итогам месяца", fontSize = 12.sp)
                }
            }
        }
    }
}
