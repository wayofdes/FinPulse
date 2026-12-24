import org.junit.Assert.assertEquals
import org.junit.Test
import ru.finpulse.budgets.CheckBudgetLimitUseCase
import ru.finpulse.model.*

class ThresholdTest {
    @Test
    fun thresholds() {
        val b = Budget("food", "food", 10000, "2026-01", Currency.RUB)
        for ((value, expected) in
            listOf(7999L to 0, 8000L to 80, 9999L to 80, 10000L to 100, 10001L to 100)) {
            assertEquals(expected, CheckBudgetLimitUseCase(b, value))
        }
    }
}
