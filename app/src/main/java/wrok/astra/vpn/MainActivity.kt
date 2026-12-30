package wrok.astra.vpn

import android.app.Activity
import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import wrok.astra.vpn.core.AstraController
import wrok.astra.vpn.core.AstraLogger
import wrok.astra.vpn.data.AstraRepository
import wrok.astra.vpn.data.ProfileParser
import wrok.astra.vpn.data.ProxySettings
import wrok.astra.vpn.data.Subscription
import wrok.astra.vpn.data.SubscriptionParser
import wrok.astra.vpn.ui.components.AstraTopBar
import wrok.astra.vpn.ui.screens.DashboardScreen
import wrok.astra.vpn.ui.screens.ProfilesScreen
import wrok.astra.vpn.ui.screens.SettingsScreen
import wrok.astra.vpn.ui.screens.SubscriptionsScreen
import wrok.astra.vpn.ui.theme.AstraTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AstraApp() }
    }
}

@Composable
private fun AstraApp() {
    val context = LocalContext.current
    val repo = remember { AstraRepository.get() }
    val scope = rememberCoroutineScope()

    var revision by remember { mutableIntStateOf(0) }
    val profiles = remember(revision) { repo.loadProfiles() }
    val subscriptions = remember(revision) { repo.loadSubscriptions() }
    var settings by remember(revision) { mutableStateOf(repo.loadSettings()) }
    val controllerState by AstraController.state.collectAsState()

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var qrStatus by remember { mutableStateOf<String?>(null) }

    fun refresh() { revision++ }

    fun updateSettings(next: ProxySettings) {
        repo.saveSettings(next)
        settings = next
    }

    fun importLinks(text: String): Int {
        val parsed = text.lines()
            .map { it.trim() }
            .filter { it.contains("://") }
            .mapNotNull { ProfileParser.parse(it) }
        if (parsed.isNotEmpty()) {
            val existing = repo.loadProfiles()
            val known = existing.map { it.raw }.toSet()
            val fresh = parsed.filterNot { it.raw in known }
            if (fresh.isNotEmpty()) {
                repo.saveProfiles(fresh + existing)
                refresh()
            }
            AstraLogger.i("Import", "parsed=${parsed.size} fresh=${fresh.size}")
        }
        return parsed.size
    }

    suspend fun fetchSubscription(sub: Subscription) {
        val body = withContext(Dispatchers.IO) {
            runCatching {
                val conn = URL(sub.url).openConnection() as HttpURLConnection
                conn.connectTimeout = 15_000
                conn.readTimeout = 15_000
                conn.instanceFollowRedirects = true
                conn.setRequestProperty("User-Agent", "AstraNG/1.0")
                conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
            }.getOrNull()
        } ?: run {
            AstraLogger.w("Subscription", "fetch failed url=${sub.url.take(120)}")
            return
        }
        val imported = SubscriptionParser.parse(body).map { it.copy(subscriptionId = sub.id) }
        AstraLogger.i("Subscription", "fetched ${imported.size} profiles from ${sub.name}")
        if (imported.isNotEmpty()) {
            val rest = repo.loadProfiles().filterNot { it.subscriptionId == sub.id }
            repo.saveProfiles(rest + imported)
        }
        repo.saveSubscriptions(
            repo.loadSubscriptions().map {
                if (it.id == sub.id) it.copy(lastUpdated = System.currentTimeMillis()) else it
            },
        )
        refresh()
    }

    val vpnPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            AstraController.connect(context)
        }
    }

    fun toggleConnection() {
        if (controllerState.status == AstraController.Status.CONNECTED) {
            AstraController.disconnect(context)
        } else {
            val prepare = VpnService.prepare(context)
            if (prepare != null) vpnPermission.launch(prepare) else AstraController.connect(context)
        }
    }

    val qrScanner = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val text = result.data?.getStringExtra(QrScanActivity.EXTRA_RESULT)?.trim().orEmpty()
        if (text.isBlank()) return@rememberLauncherForActivityResult
        AstraLogger.i("Qr", "scanned length=${text.length}")
        val imported = importLinks(text)
        when {
            imported > 0 -> {
                qrStatus = "扫码导入 $imported 个节点"
                tab = 1
            }
            text.startsWith("http://") || text.startsWith("https://") -> {
                val sub = Subscription(name = "扫码订阅", url = text)
                repo.saveSubscriptions(listOf(sub) + repo.loadSubscriptions())
                refresh()
                qrStatus = "已添加订阅，正在拉取节点"
                AstraLogger.i("Qr", "subscription added url=${text.take(120)}")
                scope.launch { fetchSubscription(sub) }
                tab = 2
            }
            else -> {
                qrStatus = "未识别到有效订阅或分享链接"
                AstraLogger.w("Qr", "payload unrecognized")
                tab = 2
            }
        }
    }

    AstraTheme(themeMode = settings.themeMode, dynamicColor = settings.dynamicColor) {
        Scaffold(
            topBar = {
                AstraTopBar(
                    connected = controllerState.status == AstraController.Status.CONNECTED,
                    onSettingsClick = { tab = 3 },
                )
            },
            bottomBar = {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    val items = listOf(
                        Triple(0, Icons.Rounded.Home, stringResource(R.string.tab_home)),
                        Triple(1, Icons.Rounded.Layers, stringResource(R.string.tab_profiles)),
                        Triple(2, Icons.Rounded.Dns, stringResource(R.string.tab_subscriptions)),
                        Triple(3, Icons.Rounded.Settings, stringResource(R.string.tab_settings)),
                    )
                    items.forEach { (index, icon, label) ->
                        NavigationBarItem(
                            selected = tab == index,
                            onClick = { tab = index },
                            icon = { Icon(icon, contentDescription = label) },
                            label = { Text(label) },
                        )
                    }
                }
            },
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            ) {
                when (tab) {
                    0 -> DashboardScreen(
                        state = controllerState,
                        settings = settings,
                        profileCount = profiles.size,
                        onToggleConnect = { toggleConnection() },
                        onSettingsChanged = { updateSettings(it) },
                        onGoProfiles = { tab = 1 },
                    )
                    1 -> ProfilesScreen(
                        profiles = profiles,
                        selectedId = settings.selectedProfileId,
                        onSelect = {
                            AstraController.selectProfile(it.id)
                            updateSettings(repo.loadSettings())
                        },
                        onDelete = { repo.deleteProfile(it.id); refresh() },
                        onImportLinks = { importLinks(it) },
                    )
                    2 -> SubscriptionsScreen(
                        subscriptions = subscriptions,
                        profiles = profiles,
                        onAddSubscription = { name, url ->
                            val sub = Subscription(name = name, url = url)
                            repo.saveSubscriptions(listOf(sub) + repo.loadSubscriptions())
                            refresh()
                            scope.launch { fetchSubscription(sub) }
                        },
                        onRefresh = { sub -> scope.launch { fetchSubscription(sub) } },
                        onDelete = { sub ->
                            repo.saveSubscriptions(repo.loadSubscriptions().filterNot { it.id == sub.id })
                            repo.saveProfiles(repo.loadProfiles().filterNot { it.subscriptionId == sub.id })
                            refresh()
                        },
                        onImportLinks = { importLinks(it) },
                        onScanQr = { qrScanner.launch(Intent(context, QrScanActivity::class.java)) },
                        qrStatus = qrStatus,
                    )
                    3 -> SettingsScreen(
                        settings = settings,
                        onSettingsChanged = { updateSettings(it) },
                        onExportBackup = { repo.exportBackup() },
                        onImportBackup = { repo.importBackup(it) },
                        logPath = AstraLogger.logDirectory(context),
                        onTestLog = { AstraLogger.test() },
                    )
                }
            }
        }
    }
}
