package ru.finpulse.app

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import ru.finpulse.database.FinPulseDatabase
import ru.finpulse.database.Repository
import ru.finpulse.model.*
import ru.finpulse.settings.ExportCsvUseCase

@RunWith(AndroidJUnit4::class)
class StorageTest {
    @Test
    fun transactionsAndSync() {
        val db =
            Room.inMemoryDatabaseBuilder(
                    ApplicationProvider.getApplicationContext(),
                    FinPulseDatabase::class.java,
                )
                .build()
        try {
            runBlocking {
                val repo = Repository(db)
                repo.init()
                val now = System.currentTimeMillis()
                val salary = Transaction("1", "card", "salary", 10000, Kind.INCOME, now, "Test")
                val food = Transaction("2", "card", "food", 1234, Kind.EXPENSE, now, "A;B")
                val transfer =
                    Transaction("3", "card", "move", 3000, Kind.TRANSFER, now, "", "cash")
                repo.save(salary)
                repo.save(food)
                repo.save(transfer)
                suspend fun balance(id: String) = db.accounts().get(id)!!.item.balance
                assertEquals(5766L, balance("card"))
                assertEquals(3000L, balance("cash"))
                assertTrue(runCatching { repo.save(transfer.copy(target = "missing")) }.isFailure)
                assertEquals(5766L, balance("card"))
                assertEquals(3000L, balance("cash"))
                val today = LocalDate.now()
                assertEquals(2, repo.stats(today, today).first().size)
                repo.save(food.copy(amount = 2000))
                assertEquals(5000L, balance("card"))
                val csv = ByteArrayOutputStream()
                ExportCsvUseCase.write(repo.snapshot(false), csv)
                assertTrue(csv.toString("UTF-8").contains("A;B"))
                repo.save(food.copy(deleted = true))
                assertEquals(7000L, balance("card"))
                val batch = repo.snapshot(true)
                assertTrue(batch.operations.any { it.deleted })
                repo.merge(batch)
                assertTrue(repo.snapshot(true).operations.isEmpty())
                assertEquals(7000L, balance("card"))
            }
        } finally {
            db.close()
        }
    }
}
