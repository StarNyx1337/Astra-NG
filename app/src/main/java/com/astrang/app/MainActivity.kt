package com.astrang.app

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
import com.astrang.app.core.AstraController
import com.astrang.app.data.AstraRepository
import com.astrang.app.data.ProfileParser
import com.astrang.app.data.ProxySettings
import com.astrang.app.data.Subscription
import com.astrang.app.data.SubscriptionParser
import com.astrang.app.ui.components.AstraTopBar
import com.astrang.app.ui.screens.DashboardScreen
import com.astrang.app.ui.screens.ProfilesScreen
import com.astrang.app.ui.screens.SettingsScreen
import com.astrang.app.ui.screens.SubscriptionsScreen
import com.astrang.app.ui.theme.AstraTheme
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
        } ?: return
        val imported = SubscriptionParser.parse(body).map { it.copy(subscriptionId = sub.id) }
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
                    )
                    3 -> SettingsScreen(
                        settings = settings,
                        onSettingsChanged = { updateSettings(it) },
                        onExportBackup = { repo.exportBackup() },
                        onImportBackup = { repo.importBackup(it) },
                    )
                }
            }
        }
    }
}
