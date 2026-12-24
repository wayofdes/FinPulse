package ru.finpulse.model

import java.time.*
import kotlinx.serialization.Serializable

enum class Currency(val sign: String) {
    RUB("₽"),
    USD("$"),
    EUR("€"),
}

enum class Kind {
    EXPENSE,
    INCOME,
    TRANSFER,
}

@Serializable
data class Account(
    val id: String,
    val name: String,
    val balance: Long,
    val currency: Currency,
    val colorHex: String = "#008475",
    val opening: Long = balance,
    val version: Long = System.currentTimeMillis(),
    val deleted: Boolean = false,
)

@Serializable
data class Category(
    val id: String,
    val title: String,
    val type: Kind,
    val iconName: String,
    val colorHex: String,
)

@Serializable
data class Transaction(
    val id: String,
    val accountId: String,
    val categoryId: String,
    val amount: Long,
    val type: Kind,
    val timestamp: Long,
    val note: String,
    val target: String = "",
    val version: Long = System.currentTimeMillis(),
    val deleted: Boolean = false,
)

@Serializable
data class Budget(
    val id: String,
    val categoryId: String,
    val limitAmount: Long,
    val periodMonth: String,
    val currency: Currency,
    val notifyAtPercent: Int = 80,
    val version: Long = System.currentTimeMillis(),
    val deleted: Boolean = false,
)

@Serializable
data class Batch(
    val accounts: List<Account>,
    val operations: List<Transaction>,
    val budgets: List<Budget>,
)

val categories =
    listOf(
        Category("food", "Продукты", Kind.EXPENSE, "cart", "#087E71"),
        Category("bus", "Транспорт", Kind.EXPENSE, "bus", "#5465CC"),
        Category("home", "Дом", Kind.EXPENSE, "home", "#C46932"),
        Category("fun", "Досуг", Kind.EXPENSE, "star", "#B4477C"),
        Category("health", "Здоровье", Kind.EXPENSE, "heart", "#2688B9"),
        Category("other", "Прочее", Kind.EXPENSE, "more", "#716483"),
        Category("salary", "Зарплата", Kind.INCOME, "pay", "#008475"),
        Category("gift", "Подарки", Kind.INCOME, "star", "#798C38"),
        Category("move", "Перевод", Kind.TRANSFER, "move", "#56658A"),
    )

fun category(id: String) = categories.first { it.id == id }

fun Long.date(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalDate()

fun LocalDate.start() = atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

fun money(input: String) =
    runCatching { input.replace(',', '.').toBigDecimal().movePointRight(2).longValueExact() }
        .getOrNull()
        ?.takeIf { it in 1..99999999999999L }

fun Transaction.delta() =
    when (type) {
        Kind.INCOME -> amount
        Kind.EXPENSE -> -amount
        else -> 0L
    }

data class Filter(val text: String = "", val account: String = "", val category: String = "")

data class Summary(
    val categoryId: String,
    val currency: Currency,
    val month: String,
    val amount: Long,
)

data class Ledger(
    val accounts: List<Account> = emptyList(),
    val recent: List<Transaction> = emptyList(),
    val budgets: List<Budget> = emptyList(),
    val totals: List<Summary> = emptyList(),
) {
    fun account(id: String) = accounts.find { it.id == id }

    fun spent(b: Budget) =
        totals
            .filter {
                it.currency == b.currency &&
                    it.month == b.periodMonth &&
                    it.categoryId == b.categoryId
            }
            .sumOf { it.amount }
}
