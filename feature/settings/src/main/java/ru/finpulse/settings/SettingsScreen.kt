package ru.finpulse.settings

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import java.time.*
import java.util.UUID
import ru.finpulse.model.*
import ru.finpulse.ui.*

object ExportCsvUseCase {
    fun write(data: Batch, out: java.io.OutputStream) {
        val wallets = data.accounts.associateBy { it.id }
        out.bufferedWriter().use { w ->
            w.write("\uFEFFДата;Тип;Счёт;Получатель;Категория;Сумма;Валюта;Комментарий\r\n")
            data.operations
                .filterNot { it.deleted }
                .sortedByDescending { it.timestamp }
                .forEach { x ->
                    val a = wallets.getValue(x.accountId)
                    val fields =
                        listOf(
                            Instant.ofEpochMilli(x.timestamp)
                                .atZone(ZoneId.systemDefault())
                                .toLocalDateTime()
                                .toString(),
                            listOf("Расход", "Доход", "Перевод")[x.type.ordinal],
                            a.name,
                            wallets[x.target]?.name.orEmpty(),
                            category(x.categoryId).title,
                            x.amount.input().replace('.', ','),
                            a.currency.name,
                            x.note,
                        )
                    w.write(
                        fields.joinToString(";") { value ->
                            val prefix =
                                if (value.trimStart().firstOrNull() in listOf('=', '+', '-', '@'))
                                    "'"
                                else ""
                            "\"" + prefix + value.replace("\"", "\"\"") + "\""
                        } + "\r\n"
                    )
                }
        }
    }
}

@Composable
fun SettingsScreen(
    l: Ledger,
    dark: Boolean,
    toggle: (Boolean) -> Unit,
    save: (Account) -> Unit,
    export: () -> Unit,
    user: String,
    login: (String, String, String) -> Unit,
    logout: () -> Unit,
    sync: () -> Unit,
    back: () -> Unit,
) {

    var dialog by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Account?>(null) }
    Page("Настройки") {
        TextButton(back) { Text("← На главную") }
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Тёмная тема", Modifier.weight(1f))
                Switch(dark, toggle)
            }
            Subtitle("Счета")
            l.accounts.forEach { a ->
                TextButton({
                    selected = a
                    dialog = true
                }) {
                    Text(a.name + " · " + a.currency.name)
                }
            }
            OutlinedButton({
                selected = null
                dialog = true
            }) {
                Text("Новый счёт")
            }
        }
        Button(export) { Text("Экспортировать CSV") }
        Panel { AuthScreen(user, login, logout, sync) }
    }
    if (dialog) {
        val a = selected
        var name by remember { mutableStateOf(a?.name.orEmpty()) }
        var c by remember { mutableStateOf(a?.currency ?: Currency.RUB) }
        var s by remember { mutableStateOf(a?.opening?.input() ?: "0") }
        val opening =
            runCatching { s.replace(',', '.').toBigDecimal().movePointRight(2).longValueExact() }
                .getOrNull()
        AlertDialog(
            { dialog = false },
            title = { Text("Счёт") },
            text = {
                Column {
                    Field("Название", name) { name = it }
                    Field("Начальный остаток", s, true) { s = it }
                    Choices(Currency.entries.map { it.name }, c.ordinal) {
                        c = Currency.entries[it]
                    }
                    if (a != null)
                        TextButton({
                            dialog = false
                            save(a.copy(deleted = true, version = System.currentTimeMillis()))
                        }) {
                            Text("Удалить счёт")
                        }
                }
            },
            confirmButton = {
                Button(
                    {
                        dialog = false
                        save(
                            Account(
                                a?.id ?: UUID.randomUUID().toString(),
                                name.trim(),
                                opening!!,
                                c,
                                a?.colorHex ?: "#5465CC",
                            )
                        )
                    },
                    enabled =
                        name.isNotBlank() &&
                            opening != null &&
                            opening in -99999999999999L..99999999999999L,
                ) {
                    Text("Сохранить")
                }
            },
            dismissButton = { TextButton({ dialog = false }) { Text("Отмена") } },
        )
    }
}

@Composable
fun AuthScreen(
    user: String,
    login: (String, String, String) -> Unit,
    logout: () -> Unit,
    sync: () -> Unit,
) {
    Subtitle("Синхронизация")
    if (user.isNotEmpty()) {
        Text(user)
        Button(sync) { Text("Синхронизировать") }
        TextButton(logout) { Text("Выйти") }
    } else {
        var url by remember { mutableStateOf("https://") }
        var name by remember { mutableStateOf("") }
        var password by remember { mutableStateOf("") }
        Text(
            "Вход объединит локальные записи с данными на вашем сервере. Используйте один аккаунт на устройстве."
        )
        Field("Адрес сервера", url) { url = it }
        Field("Логин", name) { name = it }
        Field("Пароль", password, password = true) { password = it }
        Button(
            {
                login(url.trim(), name.trim(), password)
                password = ""
            },
            enabled = name.isNotBlank() && password.isNotEmpty(),
        ) {
            Text("Войти")
        }
    }
}
