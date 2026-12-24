package ru.finpulse.budgets

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import java.time.*
import java.time.format.DateTimeFormatter
import ru.finpulse.model.*
import ru.finpulse.ui.*

object CheckBudgetLimitUseCase {
    operator fun invoke(b: Budget, spent: Long) =
        when {
            spent >= b.limitAmount -> 100
            spent.toBigDecimal() * 100.toBigDecimal() >=
                b.limitAmount.toBigDecimal() * b.notifyAtPercent.toBigDecimal() -> b.notifyAtPercent
            else -> 0
        }
}

@Composable
fun BudgetsScreen(l: Ledger, save: (Budget) -> Unit) {
    var month by remember { mutableStateOf(YearMonth.now()) }
    var dialog by remember { mutableStateOf(false) }
    var current by remember { mutableStateOf<Budget?>(null) }
    val list = l.budgets.filter { it.periodMonth == month.toString() }
    Page("Бюджеты") {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            val colors =
                IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.primary,
                )
            FilledIconButton({ month = month.minusMonths(1) }, colors = colors) {
                Icon(Icons.Default.KeyboardArrowLeft, "Предыдущий месяц", Modifier.size(32.dp))
            }
            Subtitle(
                month
                    .format(DateTimeFormatter.ofPattern("LLLL yyyy", java.util.Locale("ru")))
                    .replaceFirstChar { it.uppercase() }
            )
            FilledIconButton({ month = month.plusMonths(1) }, colors = colors) {
                Icon(Icons.Default.KeyboardArrowRight, "Следующий месяц", Modifier.size(32.dp))
            }
        }
        Button(
            {
                current = null
                dialog = true
            },
            Modifier.fillMaxWidth(),
        ) {
            Text("Добавить лимит")
        }
        if (list.isEmpty()) Text("На этот месяц лимиты ещё не заданы.")
        list.forEach { b ->
            val spent = l.spent(b)
            val left = b.limitAmount - spent
            val alert = CheckBudgetLimitUseCase(b, spent)
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CategoryIcon(category(b.categoryId))
                    Text(category(b.categoryId).title, Modifier.weight(1f).padding(start = 10.dp))
                    IconButton({
                        current = b
                        dialog = true
                    }) {
                        Icon(Icons.Default.Edit, "Изменить")
                    }
                }
                Text(spent.amount(b.currency) + " из " + b.limitAmount.amount(b.currency))
                LinearProgressIndicator(
                    progress = { (spent.toFloat() / b.limitAmount).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                    color =
                        if (alert > 0) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.primary,
                )
                Text(
                    (if (left < 0) "Перерасход " else "Осталось ") +
                        kotlin.math.abs(left).amount(b.currency)
                )
                if (alert > 0)
                    Text("Достигнуто $alert% лимита", color = MaterialTheme.colorScheme.error)
            }
        }
    }
    if (dialog)
        CreateBudgetDialog(month, current, { dialog = false }) {
            dialog = false
            save(it)
        }
}

@Composable
fun CreateBudgetDialog(month: YearMonth, b: Budget?, close: () -> Unit, save: (Budget) -> Unit) {
    val labels = categories.filter { it.type == Kind.EXPENSE }
    var c by remember { mutableStateOf(b?.currency ?: Currency.RUB) }
    var label by remember { mutableStateOf(b?.categoryId ?: "food") }
    var s by remember { mutableStateOf(b?.limitAmount?.input().orEmpty()) }
    AlertDialog(
        close,
        title = { Text("Лимит на $month") },
        text = {
            Column {
                if (b == null) {
                    Choices(labels.map { it.title }, labels.indexOfFirst { it.id == label }) {
                        label = labels[it].id
                    }
                    Choices(Currency.entries.map { it.name }, c.ordinal) {
                        c = Currency.entries[it]
                    }
                } else Text(category(label).title + " · " + c.name)
                Field("Сумма", s, true) { s = it }
                Text("Предупреждения при 80% и 100%")
                if (b != null)
                    TextButton({
                        save(b.copy(deleted = true, version = System.currentTimeMillis()))
                    }) {
                        Text("Удалить лимит")
                    }
            }
        },
        confirmButton = {
            Button(
                { save(Budget("$month-$label-$c", label, money(s)!!, month.toString(), c)) },
                enabled = money(s) != null,
            ) {
                Text("Сохранить")
            }
        },
        dismissButton = { TextButton(close) { Text("Отмена") } },
    )
}
