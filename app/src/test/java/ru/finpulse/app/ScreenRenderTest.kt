package ru.finpulse.app

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.time.YearMonth
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ru.finpulse.model.*

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w390dp-h844dp-xhdpi")
class ScreenRenderTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun capture(name: String) {
        ui.mainClock.advanceTimeBy(800)
        ui.waitForIdle()
        ui.runOnIdle {
            val view = ui.activity.window.decorView
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            val dir = File("build/screens").apply { mkdirs() }
            File(dir, "$name.png").outputStream().use {
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
            bitmap.recycle()
        }
    }

    private fun press(text: String) {
        ui.onAllNodes(hasText(text) and hasClickAction())
            .onFirst()
            .performSemanticsAction(SemanticsActions.OnClick)
    }

    @Test
    fun screens() {
        val repo = (ui.activity.application as FinPulseApp).repo
        val now = System.currentTimeMillis()
        runBlocking {
            repo.init()
            repo.save(Transaction("1", "card", "salary", 7200000, Kind.INCOME, now - 3, "Аванс"))
            repo.save(
                Transaction("2", "card", "food", 820000, Kind.EXPENSE, now - 2, "Супермаркет")
            )
            repo.save(Transaction("3", "card", "bus", 250000, Kind.EXPENSE, now - 1, "Такси"))
            repo.save(Transaction("4", "card", "home", 490000, Kind.EXPENSE, now, "Для кухни"))
            repo.save(Budget("test", "food", 1000000, YearMonth.now().toString(), Currency.RUB))
        }
        capture("pin")
        repeat(12) { press("1") }
        ui.waitUntil(20000) {
            ui.onAllNodesWithText("Для кухни", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        capture("home")
        press("Бюджеты")
        capture("budgets")
        press("Аналитика")
        ui.waitUntil(20000) { ui.onAllNodesWithText("Продукты").fetchSemanticsNodes().isNotEmpty() }
        capture("analytics")
        press("Операции")
        ui.waitUntil(20000) {
            ui.onAllNodesWithText("Такси", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        capture("history")
        press("Главная")
        ui.mainClock.advanceTimeBy(800)
        ui.onNodeWithContentDescription("Настройки").performClick()
        capture("settings")
    }
}
