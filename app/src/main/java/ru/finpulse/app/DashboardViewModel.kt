package ru.finpulse.app

import android.app.Application
import android.net.Uri
import android.widget.Toast
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.*
import androidx.paging.cachedIn
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import ru.finpulse.database.Repository
import ru.finpulse.model.*
import ru.finpulse.network.*
import ru.finpulse.settings.ExportCsvUseCase
import ru.finpulse.transactions.FilterUseCase

val android.content.Context.options by preferencesDataStore("options")

class CreateTransactionUseCase(private val repo: Repository) {
    suspend operator fun invoke(x: Transaction) = repo.save(x)
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class DashboardViewModel @Inject constructor(val repo: Repository, val app: Application) :
    ViewModel() {
    private val create = CreateTransactionUseCase(repo)
    private val key = booleanPreferencesKey("dark")
    val dark = app.options.data.map { it[key] ?: false }
    val vault = Vault(app)
    val user = MutableStateFlow(vault.user())
    val ledger = repo.state.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Ledger())
    val filter = MutableStateFlow(Filter())
    val pages = filter.flatMapLatest { repo.pages(FilterUseCase(it)) }.cachedIn(viewModelScope)

    init {
        runAction {
            repo.init()
            schedule(app)
        }
    }

    private fun message(s: String) = Toast.makeText(app, s, Toast.LENGTH_LONG).show()

    private fun runAction(block: suspend () -> Unit) =
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message(
                    if (e is IllegalArgumentException) e.message ?: "Проверьте данные"
                    else "Не удалось выполнить действие. Проверьте данные и подключение."
                )
            }
        }

    fun toggle(v: Boolean) {
        runAction { app.options.edit { it[key] = v } }
    }

    fun save(x: Transaction) {
        runAction {
            create(x)
            schedule(app)
        }
    }

    fun save(x: Budget) {
        runAction {
            repo.save(x)
            schedule(app)
        }
    }

    fun save(x: Account) {
        runAction {
            repo.save(x)
            schedule(app)
        }
    }

    fun export(uri: Uri) {
        runAction {
            withContext(Dispatchers.IO) {
                ExportCsvUseCase.write(
                    repo.snapshot(false),
                    requireNotNull(app.contentResolver.openOutputStream(uri)),
                )
            }
            message("Выписка сохранена")
        }
    }

    fun login(url: String, name: String, password: String) {
        runAction {
            withContext(Dispatchers.IO) {
                val token =
                    service(url)
                        .login(mapOf("user" to name, "password" to password))
                        .getValue("token")
                vault.save(url, token, name)
            }
            user.value = name
            sync()
        }
    }

    fun sync() {
        runAction {
            withContext(Dispatchers.IO) {
                val client = requireNotNull(vault.client())
                val data = client.sync(repo.snapshot(false))
                if (vault.user().isNotBlank()) repo.merge(data)
            }
            schedule(app)
            message("Данные синхронизированы")
        }
    }

    fun logout() {
        vault.logout()
        user.value = ""
    }
}
