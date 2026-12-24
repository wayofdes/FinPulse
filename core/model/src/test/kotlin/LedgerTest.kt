import org.junit.Assert.*
import org.junit.Test
import ru.finpulse.model.*

class LedgerTest {
    @Test
    fun cents() {
        assertEquals(1234L, money("12,34"))
        assertEquals(1L, money("0.01"))
        assertNull(money("0.001"))
        assertNull(money("-1"))
        assertNull(money("0"))
    }

    @Test
    fun transfersAreNeutral() {
        val x = Transaction("1", "card", "move", 300, Kind.TRANSFER, 0, "", "cash")
        assertEquals(0L, x.delta())
        assertEquals(-300L, x.copy(type = Kind.EXPENSE).delta())
        assertEquals(300L, x.copy(type = Kind.INCOME).delta())
    }

    @Test
    fun separateCurrenciesAndMonths() {
        val b = Budget("1", "food", 100, "2026-01", Currency.RUB)
        val row = Summary("food", Currency.RUB, "2026-01", 81)
        val ledger =
            Ledger(
                totals = listOf(row, row.copy(currency = Currency.USD), row.copy(month = "2026-02"))
            )
        assertEquals(81L, ledger.spent(b))
    }
}
