package ru.finpulse.app

import android.os.Build
import android.os.Bundle
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.*
import androidx.paging.compose.collectAsLazyPagingItems
import dagger.hilt.android.AndroidEntryPoint
import java.security.*
import java.time.*
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import kotlinx.coroutines.*
import kotlinx.serialization.Serializable
import ru.finpulse.analytics.*
import ru.finpulse.budgets.*
import ru.finpulse.dashboard.*
import ru.finpulse.model.*
import ru.finpulse.settings.*
import ru.finpulse.transactions.*
import ru.finpulse.ui.*

@Serializable object Home

@Serializable object History

@Serializable object Limits

@Serializable object Report

@Serializable object Settings

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val vm: DashboardViewModel by viewModels()
    private val notifications =
        registerForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
        ) {
            if (it) schedule(this)
        }
    private val filePicker =
        registerForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/csv")
        ) {
            it?.let(vm::export)
        }
    private var open by mutableStateOf(false)

    override fun onStop() {
        super.onStop()
        open = false
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        setContent {
            val dark by vm.dark.collectAsState(false)
            FinPulseTheme(dark) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    if (open)
                        BottomBarNavHost(vm, dark) {
                            filePicker.launch("FinPulse-${LocalDate.now()}.csv")
                        }
                    else
                        PinScreen {
                            open = true
                            if (
                                Build.VERSION.SDK_INT >= 33 &&
                                    !getPreferences(0).getBoolean("asked", false)
                            ) {
                                getPreferences(0).edit().putBoolean("asked", true).apply()
                                notifications.launch("android.permission.POST_NOTIFICATIONS")
                            }
                        }
                }
            }
        }
    }

    @Composable
    private fun PinScreen(success: () -> Unit) {
        val prefs = getPreferences(0)
        val setup = !prefs.contains("hash")
        var first by remember { mutableStateOf("") }
        var pin by remember { mutableStateOf("") }
        var error by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Spacer(Modifier.height(46.dp))
            Heading("FinPulse")
            Subtitle(
                if (!setup) "Введите PIN"
                else if (first.isBlank()) "Придумайте PIN из 6 цифр" else "Повторите PIN"
            )
            Text("● ".repeat(pin.length) + "○ ".repeat(6 - pin.length), fontSize = 24.sp)
            Text(error, color = MaterialTheme.colorScheme.error)
            NumPadView(pin, decimal = false) { v ->
                if (!busy && v.length <= 6 && v.all { it.isDigit() }) {
                    pin = v
                    error = ""
                    if (v.length == 6) {
                        if (setup && first.isBlank()) {
                            first = v
                            pin = ""
                        } else if (setup && first != v) {
                            first = ""
                            pin = ""
                            error = "Коды не совпали"
                        } else
                            scope.launch {
                                busy = true
                                val salt =
                                    if (setup) ByteArray(16).also { SecureRandom().nextBytes(it) }
                                    else Base64.decode(prefs.getString("salt", ""), 2)
                                val digest =
                                    withContext(Dispatchers.Default) {
                                        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                                            .generateSecret(
                                                PBEKeySpec(v.toCharArray(), salt, 120000, 256)
                                            )
                                            .encoded
                                    }
                                if (setup)
                                    prefs
                                        .edit()
                                        .putString("salt", Base64.encodeToString(salt, 2))
                                        .putString("hash", Base64.encodeToString(digest, 2))
                                        .commit()
                                if (
                                    MessageDigest.isEqual(
                                        digest,
                                        Base64.decode(prefs.getString("hash", ""), 2),
                                    )
                                )
                                    success()
                                else {
                                    error = "Неверный PIN"
                                    delay(1500)
                                    pin = ""
                                    busy = false
                                }
                            }
                    }
                }
            }
        }
    }
}

@Composable
fun BottomBarNavHost(vm: DashboardViewModel, dark: Boolean, export: () -> Unit) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val l by vm.ledger.collectAsState()
    var editing by remember { mutableStateOf<Transaction?>(null) }
    var sheet by remember { mutableStateOf(false) }
    val edit: (Transaction) -> Unit = {
        editing = it
        sheet = true
    }
    val tabs = listOf(Home, History, Limits, Report)
    val icons =
        listOf(
            Icons.Default.Home,
            Icons.AutoMirrored.Filled.List,
            Icons.Default.CheckCircle,
            Icons.Default.DateRange,
        )
    val titles = listOf("Главная", "Операции", "Бюджеты", "Аналитика")
    Scaffold(
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                tabs.forEachIndexed { i, tab ->
                    if (i == 2) {
                        FilledIconButton(
                            onClick = {
                                editing = null
                                sheet = true
                            },
                            modifier = Modifier.size(48.dp),
                            colors =
                                IconButtonDefaults.filledIconButtonColors(
                                    containerColor = mint,
                                    contentColor = ink,
                                ),
                        ) {
                            Icon(Icons.Default.Add, "Новая операция")
                        }
                    }
                    NavigationBarItem(
                        entry?.destination?.hasRoute(tab::class) == true,
                        {
                            nav.navigate(tab) {
                                popUpTo<Home>()
                                launchSingleTop = true
                            }
                        },
                        { Icon(icons[i], titles[i]) },
                        label = { Text(titles[i], fontSize = 10.sp, maxLines = 1) },
                    )
                }
            }
        }
    ) { padding ->
        NavHost(nav, Home, Modifier.padding(padding)) {
            composable<Home> { DashboardScreen(l, { nav.navigate(Settings) }, edit) }
            composable<History> {
                val f by vm.filter.collectAsState()
                TransactionsListScreen(
                    l,
                    vm.pages.collectAsLazyPagingItems(),
                    f,
                    { vm.filter.value = it },
                    edit,
                )
            }
            composable<Limits> { BudgetsScreen(l, vm::save) }
            composable<Report> { AnalyticsScreen(l, vm.repo::stats) }
            composable<Settings> {
                val user by vm.user.collectAsState()
                SettingsScreen(
                    l,
                    dark,
                    vm::toggle,
                    vm::save,
                    export,
                    user,
                    vm::login,
                    vm::logout,
                    vm::sync,
                ) {
                    nav.popBackStack()
                }
            }
        }
    }
    if (sheet)
        AddTransactionSheet(l, editing, { sheet = false }) {
            vm.save(it)
            sheet = false
        }
}
