package ru.finpulse.transactions

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemKey
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.UUID
import ru.finpulse.model.*
import ru.finpulse.ui.*

object FilterUseCase {
    operator fun invoke(f: Filter) = f.copy(text = f.text.trim())
}

@Composable
fun TransactionsListScreen(
    l: Ledger,
    rows: LazyPagingItems<Transaction>,
    f: Filter,
    update: (Filter) -> Unit,
    edit: (Transaction) -> Unit,
) {
    Column(Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
        Heading("Операции")
        Field("Комментарий или категория", f.text) { update(f.copy(text = it)) }
        Choices(
            listOf("Все счета") + l.accounts.map { it.name },
            1 + l.accounts.indexOfFirst { it.id == f.account },
        ) {
            update(f.copy(account = l.accounts.getOrNull(it - 1)?.id.orEmpty()))
        }
        Choices(
            listOf("Все категории") + categories.map { it.title },
            1 + categories.indexOfFirst { it.id == f.category },
        ) {
            update(f.copy(category = categories.getOrNull(it - 1)?.id.orEmpty()))
        }
        if (rows.itemCount == 0) Text("Нет операций")
        key(f.account, f.category, f.text) {
            LazyColumn(contentPadding = PaddingValues(bottom = 90.dp)) {
                items(rows.itemCount, key = rows.itemKey { it.id }) { i ->
                    rows[i]?.let { x ->
                        if (i == 0 || rows.peek(i - 1)?.timestamp?.date() != x.timestamp.date())
                            Subtitle(
                                x.timestamp.date().format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))
                            )
                        OperationRow(x, l) { edit(x) }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddTransactionSheet(
    l: Ledger,
    x: Transaction?,
    close: () -> Unit,
    save: (Transaction) -> Unit,
) {
    if (l.accounts.isEmpty()) return
    var kind by remember { mutableStateOf(x?.type ?: Kind.EXPENSE) }
    var a by remember { mutableStateOf(l.account(x?.accountId.orEmpty()) ?: l.accounts.first()) }
    var label by remember { mutableStateOf(x?.categoryId ?: "food") }
    var target by remember { mutableStateOf(x?.target.orEmpty()) }
    var s by remember { mutableStateOf(x?.amount?.input()?.replace('.', ',').orEmpty()) }
    var day by remember { mutableStateOf(x?.timestamp?.date() ?: LocalDate.now()) }
    var note by remember { mutableStateOf(x?.note.orEmpty()) }
    var confirm by remember { mutableStateOf(false) }
    val labels = categories.filter { it.type == kind }
    val others = l.accounts.filter { it.currency == a.currency && it.id != a.id }
    val dest = others.find { it.id == target } ?: others.firstOrNull()
    ModalBottomSheet(
        close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).imePadding()
        ) {
            Choices(listOf("Расход", "Доход", "Перевод"), kind.ordinal) {
                kind = Kind.entries[it]
                label = categories.first { it.type == kind }.id
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    s.ifEmpty { "0" } + " " + a.currency.sign,
                    Modifier.weight(1f),
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                )
                DateButton(day) { day = it }
            }
            Choices(l.accounts.map { it.name }, l.accounts.indexOf(a)) { a = l.accounts[it] }
            if (kind == Kind.TRANSFER) {
                if (dest == null) Text("Добавьте второй счёт в этой валюте")
                else
                    Choices(others.map { "→ " + it.name }, others.indexOf(dest)) {
                        target = others[it].id
                    }
            } else
                Choices(labels.map { it.title }, labels.indexOfFirst { it.id == label }) {
                    label = labels[it].id
                }
            Field("Комментарий", note) { note = it }
            NumPadView(s) { s = it }
            Button(
                {
                    val time =
                        day.atTime(LocalTime.now())
                            .atZone(ZoneId.systemDefault())
                            .toInstant()
                            .toEpochMilli()
                    save(
                        Transaction(
                            x?.id ?: UUID.randomUUID().toString(),
                            a.id,
                            label,
                            money(s)!!,
                            kind,
                            if (x?.timestamp?.date() == day) x.timestamp else time,
                            note,
                            if (kind == Kind.TRANSFER) dest!!.id else "",
                        )
                    )
                },
                Modifier.fillMaxWidth(),
                enabled = money(s) != null && (kind != Kind.TRANSFER || dest != null),
            ) {
                Text("Сохранить")
            }
            if (x != null) TextButton({ confirm = true }) { Text("Удалить операцию") }
        }
    }
    if (confirm && x != null)
        AlertDialog(
            { confirm = false },
            title = { Text("Удалить операцию?") },
            confirmButton = {
                TextButton({ save(x.copy(deleted = true, version = System.currentTimeMillis())) }) {
                    Text("Удалить")
                }
            },
            dismissButton = { TextButton({ confirm = false }) { Text("Отмена") } },
        )
}
