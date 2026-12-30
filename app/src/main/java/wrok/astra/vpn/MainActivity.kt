package wrok.astra.vpn

import android.app.Activity
import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import wrok.astra.vpn.core.AstraController
import wrok.astra.vpn.core.AstraLogger
import wrok.astra.vpn.core.V2RayBridge
import wrok.astra.vpn.data.AstraRepository
import wrok.astra.vpn.data.ProxySettings
import wrok.astra.vpn.data.Subscription
import wrok.astra.vpn.data.SubscriptionParser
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

private data class ImportOutcome(val profiles: Int = 0, val subscriptionUrl: String? = null)

/** 区分订阅地址与 HTTP 代理分享链接（分享链接一定带 user:pass@ 与 #名称） */
private fun isSubscriptionUrl(text: String): Boolean {
    if (!text.startsWith("http://", true) && !text.startsWith("https://", true)) return false
    val authority = text.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#')
    return !authority.contains('@') && !text.contains('#')
}

@Composable
private fun AstraApp() {
    val context = LocalContext.current
    val repo = remember { AstraRepository.get() }
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var revision by remember { mutableIntStateOf(0) }
    val profiles = remember(revision) { repo.loadProfiles() }
    val subscriptions = remember(revision) { repo.loadSubscriptions() }
    var settings by remember(revision) { mutableStateOf(repo.loadSettings()) }
    val controllerState by AstraController.state.collectAsState()
    val coreVersion = remember {
        if (V2RayBridge.isCoreAvailable()) {
            V2RayBridge.version().substringAfter("Xray-core ", V2RayBridge.version())
        } else ""
    }

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var scrollToTun by remember { mutableStateOf(false) }
    var qrStatus by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(qrStatus) {
        val message = qrStatus ?: return@LaunchedEffect
        runCatching {
            snackbarHostState.showSnackbar(message, duration = SnackbarDuration.Long)
        }
        qrStatus = null
    }

    fun refresh() { revision++ }

    fun updateSettings(next: ProxySettings) {
        repo.saveSettings(next)
        settings = next
    }

    fun importLinks(text: String): ImportOutcome {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return ImportOutcome()
        if (isSubscriptionUrl(trimmed)) return ImportOutcome(subscriptionUrl = trimmed)
        val parsed = SubscriptionParser.parse(trimmed)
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
        return ImportOutcome(profiles = parsed.size)
    }

    /** 返回拉取到的节点数；网络失败返回 -1 */
    suspend fun fetchSubscription(sub: Subscription): Int {
        val body = withContext(Dispatchers.IO) {
            runCatching {
                val conn = URL(sub.url).openConnection() as HttpURLConnection
                conn.connectTimeout = 15_000
                conn.readTimeout = 15_000
                conn.instanceFollowRedirects = true
                conn.setRequestProperty("User-Agent", "AstraNG/1.1")
                conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
            }.getOrNull()
        }
        if (body == null) {
            AstraLogger.w("Subscription", "fetch failed url=${sub.url.take(120)}")
            return -1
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
        return imported.size
    }

    fun addSubscription(url: String, name: String = "扫码订阅"): Subscription {
        val existing = repo.loadSubscriptions().firstOrNull { it.url == url }
        if (existing != null) return existing
        val sub = Subscription(name = name, url = url)
        repo.saveSubscriptions(listOf(sub) + repo.loadSubscriptions())
        refresh()
        AstraLogger.i("Subscription", "added name=$name url=${url.take(120)}")
        return sub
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
        val outcome = importLinks(text)
        when {
            outcome.subscriptionUrl != null -> {
                val sub = addSubscription(outcome.subscriptionUrl)
                qrStatus = "已添加订阅「${sub.name}」，正在拉取节点"
                tab = 2
                scope.launch {
                    val count = fetchSubscription(sub)
                    qrStatus = if (count >= 0) "订阅拉取完成，导入 $count 个节点" else "订阅已保存，但拉取失败，请检查网络"
                }
            }
            outcome.profiles > 0 -> {
                qrStatus = "扫码导入 ${outcome.profiles} 个节点"
                tab = 1
            }
            else -> {
                qrStatus = "未识别到有效订阅或分享链接"
                AstraLogger.w("Qr", "payload unrecognized")
                tab = 2
            }
        }
    }

    fun launchQrScanner() {
        qrScanner.launch(Intent(context, QrScanActivity::class.java))
    }

    AstraTheme(themeMode = settings.themeMode, dynamicColor = settings.dynamicColor) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                val items = listOf(
                    NavItem(0, Icons.Filled.Home, Icons.Outlined.Home, stringResource(R.string.tab_home)),
                    NavItem(1, Icons.Filled.Layers, Icons.Outlined.Layers, stringResource(R.string.tab_profiles)),
                    NavItem(2, Icons.Filled.Dns, Icons.Outlined.Dns, stringResource(R.string.tab_subscriptions)),
                    NavItem(3, Icons.Filled.Settings, Icons.Outlined.Settings, stringResource(R.string.tab_settings)),
                )
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    tonalElevation = 0.dp,
                ) {
                    items.forEach { item ->
                        NavigationBarItem(
                            selected = tab == item.index,
                            onClick = {
                                if (item.index != 3) scrollToTun = false
                                tab = item.index
                            },
                            icon = {
                                Icon(
                                    imageVector = if (tab == item.index) item.selectedIcon else item.unselectedIcon,
                                    contentDescription = item.label,
                                )
                            },
                            label = { Text(item.label, fontSize = 12.sp) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        )
                    }
                }
            },
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            ) {
                when (tab) {
                    0 -> DashboardScreen(
                        state = controllerState,
                        settings = settings,
                        profileCount = profiles.size,
                        coreVersion = coreVersion,
                        onToggleConnect = { toggleConnection() },
                        onGoProfiles = { tab = 1 },
                        onScanQr = { launchQrScanner() },
                        onGoTunSettings = { scrollToTun = true; tab = 3 },
                    )
                    1 -> ProfilesScreen(
                        profiles = profiles,
                        selectedId = settings.selectedProfileId,
                        onSelect = {
                            AstraController.selectProfile(it.id)
                            updateSettings(repo.loadSettings())
                        },
                        onDelete = { repo.deleteProfile(it.id); refresh() },
                        onImportLinks = { importLinks(it).profiles },
                        onScanQr = { launchQrScanner() },
                    )
                    2 -> SubscriptionsScreen(
                        subscriptions = subscriptions,
                        profiles = profiles,
                        onAddSubscription = { name, url ->
                            val sub = addSubscription(url, name.ifBlank { "订阅 ${subscriptions.size + 1}" })
                            scope.launch {
                                val count = fetchSubscription(sub)
                                qrStatus = if (count >= 0) "已导入 $count 个节点" else "订阅已保存，但拉取失败"
                            }
                        },
                        onRefresh = { sub -> scope.launch { fetchSubscription(sub) } },
                        onDelete = { sub ->
                            repo.saveSubscriptions(repo.loadSubscriptions().filterNot { it.id == sub.id })
                            repo.saveProfiles(repo.loadProfiles().filterNot { it.subscriptionId == sub.id })
                            refresh()
                        },
                        onImportLinks = { importLinks(it).profiles },
                        onScanQr = { launchQrScanner() },
                    )
                    3 -> SettingsScreen(
                        settings = settings,
                        onSettingsChanged = { updateSettings(it) },
                        onExportBackup = { repo.exportBackup() },
                        onImportBackup = { repo.importBackup(it) },
                        logPath = AstraLogger.logDirectory(context),
                        onTestLog = { AstraLogger.test() },
                        scrollToTun = scrollToTun,
                    )
                }
            }
        }
    }
}

private data class NavItem(
    val index: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val label: String,
)
