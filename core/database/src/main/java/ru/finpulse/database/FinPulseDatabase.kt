package ru.finpulse.database

import androidx.paging.*
import androidx.room.*
import java.time.LocalDate
import kotlinx.coroutines.flow.*
import ru.finpulse.model.*
import ru.finpulse.model.Transaction

@Entity(tableName = "accounts", primaryKeys = ["id"])
data class Wallet(@Embedded val item: Account, val syncStatus: String = "PENDING")

@Entity(
    tableName = "transactions",
    primaryKeys = ["id"],
    indices = [Index("timestamp"), Index("accountId")],
)
data class Entry(@Embedded val item: Transaction, val syncStatus: String = "PENDING")

@Entity(tableName = "budgets", primaryKeys = ["id"])
data class Cap(@Embedded val item: Budget, val syncStatus: String = "PENDING")

@Entity(tableName = "categories", primaryKeys = ["id"])
data class Label(@Embedded val item: Category)

@Dao
interface AccountDao {
    @Upsert suspend fun put(row: Wallet)

    @Upsert suspend fun seed(rows: List<Label>)

    @Query("SELECT * FROM accounts WHERE deleted=0 ORDER BY rowid")
    fun observe(): Flow<List<Wallet>>

    @Query("SELECT * FROM accounts") suspend fun all(): List<Wallet>

    @Query("SELECT * FROM accounts WHERE id=:id") suspend fun get(id: String): Wallet?
}

@Dao
interface BudgetDao {
    @Upsert suspend fun put(row: Cap)

    @Query("SELECT * FROM budgets WHERE deleted=0") fun observe(): Flow<List<Cap>>

    @Query("SELECT * FROM budgets") suspend fun all(): List<Cap>
}

@Dao
interface TransactionDao {
    @Upsert suspend fun put(row: Entry)

    @Query("SELECT * FROM transactions WHERE id=:id") suspend fun get(id: String): Entry?

    @Query("SELECT * FROM transactions") suspend fun all(): List<Entry>

    @Query("SELECT * FROM transactions WHERE deleted=0 ORDER BY timestamp DESC, rowid DESC LIMIT 5")
    fun recent(): Flow<List<Entry>>

    @Query(
        """SELECT * FROM transactions WHERE deleted=0
        AND (:wallet='' OR accountId=:wallet OR target=:wallet)
        AND (:label='' OR categoryId=:label)
        AND (instr(note,:text)>0 OR categoryId IN (:matches))
        ORDER BY timestamp DESC, rowid DESC"""
    )
    fun page(
        wallet: String,
        label: String,
        text: String,
        matches: List<String>,
    ): PagingSource<Int, Entry>

    @Query(
        """SELECT categoryId,currency,strftime('%Y-%m',timestamp/1000,'unixepoch','localtime') AS month,
        SUM(amount) AS amount FROM transactions t JOIN accounts a ON t.accountId=a.id
        WHERE t.deleted=0 AND timestamp>=:from AND timestamp<:until AND t.type!='TRANSFER'
        GROUP BY categoryId,currency,month ORDER BY month"""
    )
    fun totals(from: Long, until: Long): Flow<List<Summary>>
}

@Database(
    entities = [Wallet::class, Entry::class, Cap::class, Label::class],
    version = 1,
    exportSchema = false,
)
abstract class FinPulseDatabase : RoomDatabase() {
    abstract fun accounts(): AccountDao

    abstract fun transactions(): TransactionDao

    abstract fun budgets(): BudgetDao
}

class Repository(private val db: FinPulseDatabase) {
    private val a = db.accounts()
    private val t = db.transactions()
    private val b = db.budgets()

    suspend fun init() =
        db.withTransaction {
            a.seed(categories.map { Label(it) })
            if (a.all().isEmpty()) {
                a.put(Wallet(Account("card", "Основная карта", 0, Currency.RUB, version = 1)))
                a.put(Wallet(Account("cash", "Наличные", 0, Currency.RUB, "#5465CC", version = 1)))
            }
        }

    fun stats(from: LocalDate, to: LocalDate) = t.totals(from.start(), to.plusDays(1).start())

    val state =
        combine(a.observe(), t.recent(), b.observe(), t.totals(0, Long.MAX_VALUE)) {
            wallets,
            rows,
            caps,
            sums ->
            Ledger(wallets.map { it.item }, rows.map { it.item }, caps.map { it.item }, sums)
        }

    fun pages(f: Filter) =
        Pager(PagingConfig(40, enablePlaceholders = false)) {
                t.page(
                    f.account,
                    f.category,
                    f.text,
                    categories.filter { it.title.contains(f.text, true) }.map { it.id },
                )
            }
            .flow
            .map { page -> page.map { it.item } }

    suspend fun save(x: Budget) = b.put(Cap(x, if (x.deleted) "DELETED" else "PENDING"))

    suspend fun save(x: Account) =
        db.withTransaction {
            val old = a.get(x.id)?.item
            if (old != null && (x.deleted || x.currency != old.currency)) {
                require(a.all().count { !it.item.deleted } > 1 || !x.deleted) {
                    "Оставьте хотя бы один счёт"
                }
                require(
                    t.all().none {
                        !it.item.deleted && x.id in listOf(it.item.accountId, it.item.target)
                    }
                ) {
                    "У счёта есть операции"
                }
            }
            a.put(
                Wallet(
                    x.copy(
                        balance =
                            Math.addExact(x.opening, (old?.balance ?: 0) - (old?.opening ?: 0))
                    ),
                    if (x.deleted) "DELETED" else "PENDING",
                )
            )
        }

    private suspend fun applyAmount(x: Transaction, reverse: Boolean = false) {
        if (x.deleted) return
        val value = if (reverse) -x.amount else x.amount
        suspend fun adjust(id: String, amount: Long): Currency {
            val row = requireNotNull(a.get(id)).item
            require(!row.deleted)
            a.put(Wallet(row.copy(balance = Math.addExact(row.balance, amount))))
            return row.currency
        }
        val c = adjust(x.accountId, if (x.type == Kind.INCOME) value else -value)
        if (x.type == Kind.TRANSFER)
            require(x.target != x.accountId && adjust(x.target, value) == c)
    }

    suspend fun save(x: Transaction) =
        db.withTransaction {
            require(x.amount > 0 && category(x.categoryId).type == x.type)
            t.get(x.id)?.let { applyAmount(it.item, true) }
            t.put(Entry(x, if (x.deleted) "DELETED" else "PENDING"))
            applyAmount(x)
        }

    suspend fun snapshot(pending: Boolean) =
        db.withTransaction {
            Batch(
                a.all().filter { !pending || it.syncStatus != "SYNCED" }.map { it.item },
                t.all().filter { !pending || it.syncStatus != "SYNCED" }.map { it.item },
                b.all().filter { !pending || it.syncStatus != "SYNCED" }.map { it.item },
            )
        }

    suspend fun merge(remote: Batch) =
        db.withTransaction {
            val caps = b.all().associateBy { it.item.id }
            remote.budgets.forEach {
                if ((caps[it.id]?.item?.version ?: 0) <= it.version) b.put(Cap(it, "SYNCED"))
            }
            remote.operations.forEach {
                if ((t.get(it.id)?.item?.version ?: 0) <= it.version) t.put(Entry(it, "SYNCED"))
            }
            remote.accounts.forEach {
                if ((a.get(it.id)?.item?.version ?: 0) <= it.version) a.put(Wallet(it, "SYNCED"))
            }
            val wallets = a.all().associateBy { it.item.id }
            val totals = wallets.mapValues { it.value.item.opening }.toMutableMap()
            fun add(id: String, n: Long) {
                totals[id] = Math.addExact(totals.getValue(id), n)
            }
            t.all()
                .map { it.item }
                .filterNot { it.deleted }
                .forEach {
                    add(it.accountId, if (it.type == Kind.INCOME) it.amount else -it.amount)
                    if (it.type == Kind.TRANSFER) add(it.target, it.amount)
                }
            wallets.forEach { (id, row) ->
                a.put(row.copy(item = row.item.copy(balance = totals.getValue(id))))
            }
        }
}
