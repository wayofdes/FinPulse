package ru.finpulse.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FinanceFlowTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun waitFor(m: SemanticsMatcher) {
        try {
            ui.waitUntil(15000) { ui.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }
        } catch (e: ComposeTimeoutException) {
            throw AssertionError("Missing $m. " + ui.onAllNodes(isRoot()).printToString(), e)
        }
    }

    private fun click(s: String) {
        val m = hasText(s) and hasClickAction()
        waitFor(m)
        val node = ui.onAllNodes(m).onFirst()
        node.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
    }

    private fun icon(s: String) {
        waitFor(hasContentDescription(s))
        ui.onNodeWithContentDescription(s).performClick()
    }

    @Test
    fun ledger() {
        waitFor(hasText("Придумайте PIN из 6 цифр"))
        repeat(12) { click("1") }
        waitFor(hasText("Основная карта"))
        click("Бюджеты")
        click("Добавить лимит")
        waitFor(hasSetTextAction())
        ui.onNode(hasSetTextAction()).performTextInput("100")
        click("Сохранить")
        waitFor(hasText("Осталось 100 ₽"))
        click("Главная")
        icon("Новая операция")
        click("8")
        click("0")
        click("Сохранить")
        waitFor(hasText("Расходы за месяц   80 ₽"))
        click("Бюджеты")
        waitFor(hasText("Достигнуто 80% лимита"))
        click("Аналитика")
        waitFor(hasText("100%"))
        click("Операции")
        click("-80 ₽")
        repeat(2) { click("⌫") }
        click("1")
        repeat(2) { click("0") }
        click("Сохранить")
        waitFor(hasText("-100 ₽"))
        click("Бюджеты")
        waitFor(hasText("Достигнуто 100% лимита"))
        click("Главная")
        click("Продукты")
        click("Удалить операцию")
        click("Удалить")
        waitFor(hasText("Расходы за месяц   0 ₽"))
        icon("Настройки")
        waitFor(hasText("Экспортировать CSV"))
    }
}
