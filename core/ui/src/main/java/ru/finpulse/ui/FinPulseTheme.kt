package ru.finpulse.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import java.text.NumberFormat
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import ru.finpulse.model.*

val teal = Color(0xFF007769)
val ink = Color(0xFF102F37)
val mint = Color(0xFF96F4CD)

fun String.paint() = Color(android.graphics.Color.parseColor(this))

@Composable
fun FinPulseTheme(dark: Boolean, body: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme =
            if (dark)
                darkColorScheme(
                    primary = mint,
                    background = Color(0xFF101D21),
                    surface = Color(0xFF182A30),
                    secondaryContainer = Color(0xFF23534E),
                )
            else
                lightColorScheme(
                    primary = teal,
                    background = Color(0xFFF2F6F6),
                    surface = Color.White,
                    onSurface = ink,
                    onBackground = ink,
                    secondaryContainer = Color(0xFFC7F4E5),
                    onSecondaryContainer = ink,
                ),
        content = body,
    )
}

fun Long.amount(c: Currency) =
    NumberFormat.getNumberInstance(Locale.forLanguageTag("ru-RU"))
        .apply {
            minimumFractionDigits = if (this@amount % 100L == 0L) 0 else 2
            maximumFractionDigits = 2
        }
        .format(toBigDecimal().movePointLeft(2)) + " " + c.sign

fun Long.input() = toBigDecimal().movePointLeft(2).stripTrailingZeros().toPlainString()

@Composable
fun AmountText(value: Long, c: Currency) {
    Text(
        value.amount(c),
        fontWeight = FontWeight.Bold,
        color = if (value > 0) MaterialTheme.colorScheme.primary else LocalContentColor.current,
    )
}

@Composable
fun CategoryIcon(c: Category) {
    val color = c.colorHex.paint()
    Box(
        Modifier.size(42.dp).background(color.copy(alpha = .15f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            when (c.iconName) {
                "cart" -> Icons.Default.ShoppingCart
                "home" -> Icons.Default.Home
                "heart" -> Icons.Default.Favorite
                "star" -> Icons.Default.Star
                "bus" -> Icons.Default.Place
                "pay" -> Icons.Default.AccountBox
                "move" -> Icons.Default.Refresh
                else -> Icons.Default.MoreVert
            },
            null,
            tint = color,
        )
    }
}

@Composable
fun Page(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Heading(title)
        content()
        Spacer(Modifier.height(72.dp))
    }
}

@Composable fun Heading(s: String) = Text(s, fontSize = 26.sp, fontWeight = FontWeight.Bold)

@Composable fun Subtitle(s: String) = Text(s, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)

@Composable
fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
    }
}

@Composable
fun Choices(items: List<String>, index: Int, choose: (Int) -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        items.forEachIndexed { i, s -> FilterChip(index == i, { choose(i) }, { Text(s) }) }
    }
}

@Composable
fun Field(
    label: String,
    s: String,
    numeric: Boolean = false,
    password: Boolean = false,
    change: (String) -> Unit,
) {
    OutlinedTextField(
        s,
        change,
        Modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = true,
        visualTransformation =
            if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions =
            KeyboardOptions(keyboardType = if (numeric) KeyboardType.Decimal else KeyboardType.Text),
    )
}

@Composable
fun OperationRow(x: Transaction, l: Ledger, click: () -> Unit) {
    val a = l.account(x.accountId) ?: return
    Row(
        Modifier.fillMaxWidth().clickable(onClick = click).padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        CategoryIcon(category(x.categoryId))
        Column(Modifier.weight(1f)) {
            Text(category(x.categoryId).title, fontWeight = FontWeight.Medium)
            Text(
                listOfNotNull(a.name, l.account(x.target)?.name, x.note.takeIf { it.isNotBlank() })
                    .joinToString(" · "),
                fontSize = 12.sp,
                maxLines = 2,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        AmountText(if (x.type == Kind.TRANSFER) x.amount else x.delta(), a.currency)
    }
}

@Composable
fun NumPadView(s: String, decimal: Boolean = true, change: (String) -> Unit) {
    listOf("123", "456", "789", ",0⌫").forEach { line ->
        Row(Modifier.fillMaxWidth()) {
            line.forEach { key ->
                if (!decimal && key == ',') {
                    Spacer(Modifier.weight(1f))
                } else
                    TextButton(
                        {
                            val v = if (key == '⌫') s.dropLast(1) else s + key
                            if (v.matches(Regex("[0-9]{0,12}(,[0-9]{0,2})?"))) change(v)
                        },
                        Modifier.weight(1f),
                    ) {
                        Text(key.toString(), fontSize = 23.sp)
                    }
            }
        }
    }
}

@Composable
fun DateButton(day: LocalDate, change: (LocalDate) -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    TextButton({
        android.app
            .DatePickerDialog(
                ctx,
                { _, y, m, d -> change(LocalDate.of(y, m + 1, d)) },
                day.year,
                day.monthValue - 1,
                day.dayOfMonth,
            )
            .show()
    }) {
        Text(day.format(DateTimeFormatter.ofPattern("dd.MM.yyyy")))
    }
}
