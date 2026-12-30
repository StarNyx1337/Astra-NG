package wrok.astra.vpn.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import wrok.astra.vpn.core.AstraController
import wrok.astra.vpn.data.ProxySettings
import wrok.astra.vpn.ui.components.KsuArrowItem
import wrok.astra.vpn.ui.components.KsuListItem
import wrok.astra.vpn.ui.components.KsuSegmentedGroup
import wrok.astra.vpn.ui.components.KsuTopBar
import wrok.astra.vpn.ui.components.StatusTag
import wrok.astra.vpn.ui.components.formatBytes
import wrok.astra.vpn.ui.components.formatDuration

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    state: AstraController.State,
    settings: ProxySettings,
    profileCount: Int,
    coreVersion: String,
    onToggleConnect: () -> Unit,
    onGoProfiles: () -> Unit,
    onScanQr: () -> Unit,
    onGoTunSettings: () -> Unit,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            KsuTopBar(title = "AstraNG", scrollBehavior = scrollBehavior) {
                IconButton(onClick = onScanQr) {
                    Icon(Icons.Rounded.QrCode2, contentDescription = "扫码订阅")
                }
                IconButton(onClick = onGoTunSettings) {
                    Icon(Icons.Rounded.Tune, contentDescription = "TUN 设置")
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(13.dp),
        ) {
            ConnectionCard(
                state = state,
                settings = settings,
                profileCount = profileCount,
                onToggleConnect = onToggleConnect,
                onGoProfiles = onGoProfiles,
            )

            KsuSegmentedGroup(title = "快捷操作") {
                KsuArrowItem(
                    icon = Icons.Rounded.QrCode2,
                    title = "扫码订阅",
                    summary = "扫描二维码添加订阅或节点分享链接",
                    onClick = onScanQr,
                )
                KsuArrowItem(
                    icon = Icons.Rounded.Layers,
                    title = "节点管理",
                    summary = if (profileCount > 0) "已导入 $profileCount 个节点" else "尚未导入节点",
                    onClick = onGoProfiles,
                )
                KsuArrowItem(
                    icon = Icons.Rounded.Tune,
                    title = "TUN 设置",
                    summary = "MTU、隧道地址、路由分流与分应用代理",
                    onClick = onGoTunSettings,
                )
            }

            KsuSegmentedGroup(title = "运行信息") {
                KsuListItem(
                    icon = Icons.Rounded.VpnKey,
                    title = "隧道",
                    summary = "${settings.tunIpv4Address}/${settings.tunIpv4Prefix} · MTU ${settings.tunMtu}" +
                        if (settings.ipv6) " · IPv6" else "",
                )
                KsuListItem(
                    icon = Icons.Rounded.Route,
                    title = "路由",
                    summary = routingModeLabel(settings.routingMode) +
                        if (settings.sniffer) " · 探测开启" else "",
                )
                KsuListItem(
                    icon = Icons.Rounded.Dns,
                    title = "DNS",
                    summary = settings.dns,
                )
                KsuListItem(
                    icon = Icons.Rounded.Memory,
                    title = "核心",
                    summary = if (coreVersion.isNotBlank()) "Xray-core · $coreVersion" else "libv2ray.so 未加载",
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ConnectionCard(
    state: AstraController.State,
    settings: ProxySettings,
    profileCount: Int,
    onToggleConnect: () -> Unit,
    onGoProfiles: () -> Unit,
) {
    val connected = state.status == AstraController.Status.CONNECTED
    val connecting = state.status == AstraController.Status.CONNECTING
    val failed = state.status == AstraController.Status.ERROR

    val container = when {
        connected -> MaterialTheme.colorScheme.primaryContainer
        failed -> MaterialTheme.colorScheme.errorContainer
        else -> MaterialTheme.colorScheme.surfaceBright
    }
    val onContainer = when {
        connected -> MaterialTheme.colorScheme.onPrimaryContainer
        failed -> MaterialTheme.colorScheme.onErrorContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    val statusTitle = when (state.status) {
        AstraController.Status.CONNECTED -> "已连接"
        AstraController.Status.CONNECTING -> "连接中"
        AstraController.Status.ERROR -> "连接异常"
        AstraController.Status.DISCONNECTED -> "未连接"
    }
    val statusSummary = when {
        state.profileName != null -> state.profileName!!
        profileCount > 0 -> "$profileCount 个可用节点 · 点击启动"
        else -> "尚未导入节点 · 点击前往管理"
    }
    val statusIcon = when {
        connected -> Icons.Rounded.CheckCircle
        failed -> Icons.Rounded.Warning
        else -> Icons.Rounded.PowerSettingsNew
    }
    val shape = MaterialTheme.shapes.large
    val hasTraffic = connected || state.uptimeMillis > 0L || state.uploadBytes > 0L || state.downloadBytes > 0L

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(onClick = onToggleConnect),
        shape = shape,
        color = container,
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = statusIcon,
                    contentDescription = null,
                    tint = onContainer,
                    modifier = Modifier.size(26.dp),
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = statusTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = onContainer,
                    )
                    Text(
                        text = statusSummary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = onContainer.copy(alpha = 0.72f),
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .let { if (state.profileName == null && profileCount == 0) it.clickable(onClick = onGoProfiles) else it },
                    )
                }
                if (connecting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp,
                        color = onContainer,
                    )
                } else {
                    StatusTag(
                        text = if (settings.transparentProxy) "TUN" else "SOCKS",
                        container = if (connected) MaterialTheme.colorScheme.primary
                        else onContainer.copy(alpha = 0.12f),
                        content = if (connected) MaterialTheme.colorScheme.onPrimary else onContainer,
                    )
                }
            }

            if (connecting) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 14.dp),
                    color = onContainer,
                    trackColor = onContainer.copy(alpha = 0.18f),
                )
            }

            if (hasTraffic) {
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    TrafficMetric("上传", formatBytes(state.uploadBytes), onContainer)
                    TrafficMetric("下载", formatBytes(state.downloadBytes), onContainer)
                    TrafficMetric("时长", formatDuration(state.uptimeMillis), onContainer)
                }
            }

            if (!state.message.isNullOrBlank()) {
                Text(
                    text = state.message!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = onContainer.copy(alpha = 0.78f),
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun TrafficMetric(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(
            text = label,
            color = color.copy(alpha = 0.65f),
            fontSize = 12.sp,
        )
        Text(
            text = value,
            color = color,
            fontWeight = FontWeight.SemiBold,
            fontSize = 16.sp,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}
