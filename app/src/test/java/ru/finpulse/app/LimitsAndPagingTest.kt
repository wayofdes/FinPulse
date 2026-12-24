package ru.finpulse.app

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.paging.PagingSource
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.YearMonth
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import ru.finpulse.database.Entry
import ru.finpulse.database.FinPulseDatabase
import ru.finpulse.model.*

@RunWith(AndroidJUnit4::class)
class LimitsAndPagingTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun notifications() {
        val manager = context.getSystemService(NotificationManager::class.java)
        val month = YearMonth.now().toString()
        val b = Budget("test", "food", 10000, month, Currency.RUB)
        fun publish(n: Long) {
            val row = Summary("food", Currency.RUB, month, n)
            publishAlerts(context, Ledger(budgets = listOf(b), totals = listOf(row)))
        }
        fun text() =
            manager.activeNotifications
                .single()
                .notification
                .extras
                .getString(Notification.EXTRA_TEXT)
        publish(7999)
        assertTrue(manager.activeNotifications.isEmpty())
        publish(8000)
        assertEquals("Достигнуто 80% месячного лимита", text())
        publish(10000)
        assertEquals("Достигнуто 100% месячного лимита", text())
        publish(5000)
        assertTrue(manager.activeNotifications.isEmpty())
        publish(10000)
        publishAlerts(context, Ledger())
        assertTrue(manager.activeNotifications.isEmpty())
    }

    @Test
    fun tenThousandRows() {
        val db = Room.inMemoryDatabaseBuilder(context, FinPulseDatabase::class.java).build()
        try {
            runBlocking {
                val dao = db.transactions()
                db.withTransaction {
                    repeat(10000) { i ->
                        val row =
                            Transaction(
                                i.toString(),
                                "card",
                                "food",
                                100,
                                Kind.EXPENSE,
                                i.toLong(),
                                "test",
                            )
                        dao.put(Entry(row))
                    }
                }
                val source = dao.page("card", "food", "test", emptyList())
                val first =
                    source.load(PagingSource.LoadParams.Refresh(null, 40, true))
                        as PagingSource.LoadResult.Page
                assertEquals("9999", first.data.first().item.id)
                assertEquals(9960, first.itemsAfter)
                val last =
                    source.load(PagingSource.LoadParams.Append(9960, 40, true))
                        as PagingSource.LoadResult.Page
                assertEquals("0", last.data.last().item.id)
                assertNull(last.nextKey)
            }
        } finally {
            db.close()
        }
    }
}
