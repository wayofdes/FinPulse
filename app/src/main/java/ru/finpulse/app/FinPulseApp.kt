package ru.finpulse.app

import android.app.*
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.room.Room
import androidx.work.*
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.HiltAndroidApp
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.time.YearMonth
import java.util.concurrent.TimeUnit
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import ru.finpulse.budgets.CheckBudgetLimitUseCase
import ru.finpulse.database.*
import ru.finpulse.network.*

@HiltAndroidApp
class FinPulseApp : Application(), Configuration.Provider {
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().build()

    val repo by lazy {
        Repository(Room.databaseBuilder(this, FinPulseDatabase::class.java, "finpulse.db").build())
    }

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(
                NotificationChannel("limits", "Бюджеты", NotificationManager.IMPORTANCE_DEFAULT)
            )
        val wm = WorkManager.getInstance(this)
        wm.enqueueUniquePeriodicWork(
            "refresh",
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<SyncWorker>(1, TimeUnit.HOURS).setConstraints(online).build(),
        )
        schedule(this)
    }
}

@dagger.Module
@InstallIn(SingletonComponent::class)
object Storage {
    @Provides @Singleton fun repository(@ApplicationContext c: Context) = (c as FinPulseApp).repo
}

private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

fun schedule(c: Context) {
    val wm = WorkManager.getInstance(c)
    wm.enqueueUniqueWork(
        "limits",
        ExistingWorkPolicy.REPLACE,
        OneTimeWorkRequestBuilder<BudgetWorker>().build(),
    )
    wm.enqueueUniqueWork(
        "sync",
        ExistingWorkPolicy.REPLACE,
        OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(online).build(),
    )
}

class SyncWorker(val ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val repo = (ctx.applicationContext as FinPulseApp).repo
        return try {
            val vault = Vault(ctx)
            val client = vault.client() ?: return Result.success()
            if (!NetworkMonitor(ctx).connected()) return Result.retry()
            val user = vault.user()
            val data = client.sync(repo.snapshot(true))
            if (user.isNotBlank() && user == vault.user()) {
                repo.merge(data)
                WorkManager.getInstance(ctx)
                    .enqueue(OneTimeWorkRequestBuilder<BudgetWorker>().build())
            }
            Result.success()
        } catch (e: Exception) {
            if (runAttemptCount < 4) Result.retry() else Result.failure()
        }
    }
}

class BudgetWorker(val ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        if (
            Build.VERSION.SDK_INT >= 33 &&
                ctx.checkSelfPermission("android.permission.POST_NOTIFICATIONS") !=
                    PackageManager.PERMISSION_GRANTED
        )
            return Result.success()
        val ledger = (ctx.applicationContext as FinPulseApp).repo.state.first()
        publishAlerts(ctx, ledger)
        return Result.success()
    }
}

internal fun publishAlerts(ctx: Context, ledger: ru.finpulse.model.Ledger) {
    val sent = ctx.getSharedPreferences("sent", 0)
    val manager = ctx.getSystemService(NotificationManager::class.java)
    val active = ledger.budgets.filter { it.periodMonth == YearMonth.now().toString() }
    for (id in sent.all.keys - active.map { it.id }.toSet()) {
        manager.cancel(id.hashCode())
        sent.edit().remove(id).apply()
    }
    ledger.budgets
        .filter { it.periodMonth == YearMonth.now().toString() }
        .forEach { b ->
            val level = CheckBudgetLimitUseCase(b, ledger.spent(b))
            val previous = sent.getInt(b.id, 0)
            if (level < previous) manager.cancel(b.id.hashCode())
            if (level > previous) {
                val title = ru.finpulse.model.category(b.categoryId).title
                val intent =
                    PendingIntent.getActivity(
                        ctx,
                        0,
                        android.content.Intent(ctx, MainActivity::class.java),
                        PendingIntent.FLAG_IMMUTABLE,
                    )
                ctx.getSystemService(NotificationManager::class.java)
                    .notify(
                        b.id.hashCode(),
                        Notification.Builder(ctx, "limits")
                            .setSmallIcon(android.R.drawable.ic_dialog_info)
                            .setContentTitle("$title · ${b.currency}")
                            .setContentText("Достигнуто $level% месячного лимита")
                            .setContentIntent(intent)
                            .setAutoCancel(true)
                            .build(),
                    )
            }
            sent.edit().putInt(b.id, level).apply()
        }
}
