package ru.finpulse.dashboard

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import java.time.*
import ru.finpulse.model.*
import ru.finpulse.ui.*

object GetBalanceSummaryUseCase {
    operator fun invoke(l: Ledger) =
        l.accounts.groupBy { it.currency }.mapValues { (_, rows) -> rows.sumOf { it.balance } }
}

@Composable
fun DashboardScreen(l: Ledger, settings: () -> Unit, edit: (Transaction) -> Unit) {
    Page("FinPulse") {
        Surface(
            color = ink,
            shape = RoundedCornerShape(26.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Общий баланс", Modifier.weight(1f), color = mint)
                    IconButton(settings) {
                        Icon(Icons.Default.Settings, "Настройки", tint = Color.White)
                    }
                }
                GetBalanceSummaryUseCase(l).forEach { (c, total) ->
                    Text(
                        total.amount(c),
                        color = Color.White,
                        fontSize = 31.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    val sum =
                        l.totals
                            .filter {
                                it.month == YearMonth.now().toString() &&
                                    it.currency == c &&
                                    category(it.categoryId).type == Kind.EXPENSE
                            }
                            .sumOf { it.amount }
                    Text(
                        "Расходы за месяц   " + sum.amount(c),
                        color = mint,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                }
            }
        }
        Subtitle("Мои счета")
        Panel {
            l.accounts.forEach {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).background(it.colorHex.paint(), CircleShape))
                    Text(it.name, Modifier.weight(1f).padding(start = 10.dp))
                    AmountText(it.balance, it.currency)
                }
            }
        }
        Subtitle("Последние операции")
        Panel {
            if (l.recent.isEmpty()) Text("Нажмите «+», чтобы записать первый расход или доход.")
            l.recent.forEach { x -> OperationRow(x, l) { edit(x) } }
        }
    }
}
