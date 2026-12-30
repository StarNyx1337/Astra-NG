package wrok.astra.vpn.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import wrok.astra.vpn.data.DnsStrategies
import wrok.astra.vpn.data.ProxySettings
import wrok.astra.vpn.data.RoutingModes
import wrok.astra.vpn.ui.components.AstraCard
import wrok.astra.vpn.ui.components.ModuleToggleRow
import wrok.astra.vpn.ui.components.SectionLabel
import wrok.astra.vpn.ui.components.SettingRow
import wrok.astra.vpn.ui.theme.AstraPrimary

fun routingModeLabel(mode: Int): String = when (mode) {
    RoutingModes.BYPASS_LAN -> "绕过局域网"
    RoutingModes.BYPASS_CHINA -> "绕过中国大陆"
    RoutingModes.BYPASS_LAN_AND_CHINA -> "绕过局域网与大陆"
    else -> "全局代理"
}

fun appModeLabel(mode: Int): String = if (mode == 0) "仅代理所选应用" else "绕过所选应用"

@Composable
fun SettingsScreen(
    settings: ProxySettings,
    onSettingsChanged: (ProxySettings) -> Unit,
    onExportBackup: () -> String,
    onImportBackup: (String) -> Boolean,
    logPath: String,
    onTestLog: () -> Unit,
    scrollToTun: Boolean = false,
) {
    val context = LocalContext.current
    val listState: LazyListState = rememberLazyListState()
    var showLicense by remember { mutableStateOf(false) }
    var showBackup by remember { mutableStateOf(false) }
    var showLog by remember { mutableStateOf(false) }
    var showAppPicker by remember { mutableStateOf(false) }
    var backupText by remember { mutableStateOf("") }
    var backupStatus by remember { mutableStateOf<String?>(null) }

    val installedApps = remember {
        runCatching {
            val pm = context.packageManager
            pm.getInstalledPackages(0)
                .map { it.packageName to it.applicationInfo?.loadLabel(pm)?.toString().orEmpty() }
                .filter { (pkg, label) -> pkg != context.packageName && label.isNotBlank() }
                .sortedBy { it.second }
        }.getOrDefault(emptyList())
    }
    val selectedApps = if (settings.perAppMode == 0) settings.allowedApps else settings.bypassApps

    LaunchedEffect(scrollToTun) {
        if (scrollToTun) listState.animateScrollToItem(2)
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { SectionLabel("外观") }
        item {
            AstraCard {
                Text("主题模式", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("深色", "浅色", "跟随系统").forEachIndexed { index, label ->
                        FilterChip(
                            selected = settings.themeMode == index,
                            onClick = { onSettingsChanged(settings.copy(themeMode = index)) },
                            label = { Text(label) },
                        )
                    }
                }
                ModuleToggleRow(
                    icon = Icons.Rounded.Palette,
                    title = "动态配色",
                    subtitle = "Android 12+ 跟随壁纸取色",
                    checked = settings.dynamicColor,
                    onCheckedChange = { onSettingsChanged(settings.copy(dynamicColor = it)) },
                )
            }
        }

        item { SectionLabel("TUN 隧道设置", actionText = "应用选择", onAction = { showAppPicker = true }) }
        item {
            AstraCard {
                ModuleToggleRow(
                    icon = Icons.Rounded.VpnKey,
                    title = "启用 TUN 透明代理",
                    subtitle = "接管全局 TCP/UDP 流量并交由核心处理",
                    checked = settings.transparentProxy,
                    onCheckedChange = { onSettingsChanged(settings.copy(transparentProxy = it)) },
                )
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    NumberField(
                        label = "MTU",
                        value = settings.tunMtu,
                        range = 576..1500,
                        modifier = Modifier.weight(1f),
                        onValueChange = { onSettingsChanged(settings.copy(tunMtu = it)) },
                    )
                    NumberField(
                        label = "IPv4 前缀",
                        value = settings.tunIpv4Prefix,
                        range = 8..32,
                        modifier = Modifier.weight(1f),
                        onValueChange = { onSettingsChanged(settings.copy(tunIpv4Prefix = it)) },
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = settings.tunIpv4Address,
                    onValueChange = { onSettingsChanged(settings.copy(tunIpv4Address = it)) },
                    label = { Text("IPv4 隧道地址") },
                    leadingIcon = { Icon(Icons.Rounded.Tune, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                ModuleToggleRow(
                    icon = Icons.Rounded.Dns,
                    title = "IPv6 隧道",
                    subtitle = "添加 IPv6 地址与默认路由",
                    checked = settings.ipv6,
                    onCheckedChange = { onSettingsChanged(settings.copy(ipv6 = it)) },
                )
                if (settings.ipv6) {
                    OutlinedTextField(
                        value = settings.tunIpv6Address,
                        onValueChange = { onSettingsChanged(settings.copy(tunIpv6Address = it)) },
                        label = { Text("IPv6 隧道地址") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    NumberField(
                        label = "IPv6 前缀",
                        value = settings.tunIpv6Prefix,
                        range = 64..128,
                        modifier = Modifier.fillMaxWidth(),
                        onValueChange = { onSettingsChanged(settings.copy(tunIpv6Prefix = it)) },
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = settings.dns,
                    onValueChange = { onSettingsChanged(settings.copy(dns = it)) },
                    label = { Text("DNS 服务器（逗号分隔）") },
                    leadingIcon = { Icon(Icons.Rounded.Dns, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                Text("DNS 查询策略", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("默认", "UseIP", "IPv4v6Only").forEachIndexed { index, label ->
                        FilterChip(
                            selected = settings.dnsStrategy == index,
                            onClick = { onSettingsChanged(settings.copy(dnsStrategy = index)) },
                            label = { Text(label) },
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    NumberField(
                        label = "本地 SOCKS 端口",
                        value = settings.socksPort,
                        range = 1024..65535,
                        modifier = Modifier.weight(1f),
                        onValueChange = { onSettingsChanged(settings.copy(socksPort = it)) },
                    )
                    NumberField(
                        label = "本地 HTTP 端口",
                        value = settings.httpPort,
                        range = 1024..65535,
                        modifier = Modifier.weight(1f),
                        onValueChange = { onSettingsChanged(settings.copy(httpPort = it)) },
                    )
                }
            }
        }

        item { SectionLabel("路由与分流") }
        item {
            AstraCard {
                Text("路由模式", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                val modes = listOf(
                    RoutingModes.GLOBAL to "全局代理",
                    RoutingModes.BYPASS_LAN to "绕过局域网",
                    RoutingModes.BYPASS_CHINA to "绕过中国大陆",
                    RoutingModes.BYPASS_LAN_AND_CHINA to "绕过两者",
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    modes.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { (mode, label) ->
                                FilterChip(
                                    selected = settings.routingMode == mode,
                                    onClick = { onSettingsChanged(settings.copy(routingMode = mode)) },
                                    label = { Text(label) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                ModuleToggleRow(
                    icon = Icons.Rounded.Block,
                    title = "广告拦截",
                    subtitle = "使用 geosite:category-ads-all 规则拦截广告域名",
                    checked = settings.blockAds,
                    onCheckedChange = { onSettingsChanged(settings.copy(blockAds = it)) },
                    accent = androidx.compose.ui.graphics.Color(0xFFFF6B81),
                )
                ModuleToggleRow(
                    icon = Icons.Rounded.Speed,
                    title = "流量探测 Sniffer",
                    subtitle = "识别 TCP 流量中的真实域名以优化路由",
                    checked = settings.sniffer,
                    onCheckedChange = { onSettingsChanged(settings.copy(sniffer = it)) },
                    accent = androidx.compose.ui.graphics.Color(0xFF5CE1E6),
                )
                if (settings.sniffer) {
                    Text("嗅探协议", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("http", "tls").forEach { proto ->
                            val active = settings.sniffingTargets.split(",")
                                .map { it.trim().lowercase() }.contains(proto)
                            FilterChip(
                                selected = active,
                                onClick = {
                                    val current = settings.sniffingTargets.split(",")
                                        .map { it.trim().lowercase() }.filter { it == "http" || it == "tls" }
                                        .toMutableSet()
                                    if (active) current.remove(proto) else current.add(proto)
                                    onSettingsChanged(settings.copy(sniffingTargets = current.joinToString(",")))
                                },
                                label = { Text(proto.uppercase()) },
                            )
                        }
                    }
                }
                ModuleToggleRow(
                    icon = Icons.Rounded.Route,
                    title = "TCP MPTCP",
                    subtitle = "在支持的设备上启用多路径 TCP",
                    checked = settings.tcpMptcp,
                    onCheckedChange = { onSettingsChanged(settings.copy(tcpMptcp = it)) },
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = settings.customRouting,
                    onValueChange = { onSettingsChanged(settings.copy(customRouting = it)) },
                    label = { Text("自定义路由规则（可选）") },
                    placeholder = { Text("direct:example.com\nblock:ads.example.com") },
                    minLines = 3,
                    maxLines = 6,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "每行一条：direct:域名 / block:域名 / proxy:域名，也支持 IP 或 CIDR",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Spacer(Modifier.height(10.dp))
                Text("核心日志级别", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("debug", "info", "warning", "error").forEach { level ->
                        FilterChip(
                            selected = settings.logLevel == level,
                            onClick = { onSettingsChanged(settings.copy(logLevel = level)) },
                            label = { Text(level) },
                        )
                    }
                }
            }
        }

        item { SectionLabel("分应用代理") }
        item {
            AstraCard {
                ModuleToggleRow(
                    icon = Icons.Rounded.Apps,
                    title = "启用分应用代理",
                    subtitle = "按应用白名单或黑名单控制代理范围",
                    checked = settings.perAppProxy,
                    onCheckedChange = { onSettingsChanged(settings.copy(perAppProxy = it)) },
                )
                if (settings.perAppProxy) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0 to "仅代理所选", 1 to "绕过所选").forEach { (mode, label) ->
                            FilterChip(
                                selected = settings.perAppMode == mode,
                                onClick = { onSettingsChanged(settings.copy(perAppMode = mode)) },
                                label = { Text(label) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    SettingRow(
                        icon = Icons.Rounded.Apps,
                        title = "选择应用",
                        subtitle = "已选 ${selectedApps.size} 个 · ${appModeLabel(settings.perAppMode)}",
                        trailing = "修改",
                        onClick = { showAppPicker = true },
                    )
                }
            }
        }

        item { SectionLabel("通用与维护") }
        item {
            AstraCard {
                ModuleToggleRow(
                    icon = Icons.Rounded.Settings,
                    title = "开机自动连接",
                    subtitle = "系统启动完成后尝试恢复上次代理（需已授予 VPN 权限）",
                    checked = settings.autoConnect,
                    onCheckedChange = { onSettingsChanged(settings.copy(autoConnect = it)) },
                )
                SettingRow(
                    icon = Icons.Rounded.Backup,
                    title = "导出配置备份",
                    subtitle = "以 JSON 文本导出节点、订阅与设置",
                    onClick = {
                        backupText = onExportBackup()
                        backupStatus = "已生成备份 JSON，可长按复制保存"
                        showBackup = true
                    },
                )
                SettingRow(
                    icon = Icons.Rounded.Restore,
                    title = "导入配置备份",
                    subtitle = "从 AstraNG 备份 JSON 恢复",
                    onClick = {
                        backupText = ""
                        backupStatus = null
                        showBackup = true
                    },
                )
                SettingRow(
                    icon = Icons.Rounded.Description,
                    title = "运行日志",
                    subtitle = logPath,
                    onClick = { showLog = true },
                )
                SettingRow(
                    icon = Icons.Rounded.Info,
                    title = "关于与开源协议",
                    subtitle = "AstraNG v1.0.6 · MIT + NoClaude",
                    onClick = { showLicense = true },
                )
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }

    if (showLicense) {
        AlertDialog(
            onDismissRequest = { showLicense = false },
            title = { Text("AstraNG v1.0.6") },
            text = {
                Column {
                    Text(
                        "受 V2rayNG 架构启发、采用 KernelSU 风格 Material 3 界面构建的 Android 代理客户端。",
                        fontSize = 13.sp,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "开源协议：MIT + NoClaude\n" +
                            "在 MIT 许可基础上附加 NoClaude 条款：禁止 Anthropic PBC 及 Claude 系列模型/编程工具使用、复制、修改、分发或训练本软件源码。\n" +
                            "完整条款见项目根目录 LICENSE。",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = { TextButton(onClick = { showLicense = false }) { Text("知道了") } },
        )
    }

    if (showLog) {
        AlertDialog(
            onDismissRequest = { showLog = false },
            title = { Text("运行日志") },
            text = {
                Column {
                    Text("实时写入：", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(logPath, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "文件名按启动时间生成，格式为 yyyyMMdd_HHmmss.log；每 5 秒写入心跳，事件即时落盘。",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { onTestLog(); showLog = false }) { Text("写入测试") }
            },
            dismissButton = { TextButton(onClick = { showLog = false }) { Text("关闭") } },
        )
    }

    if (showBackup) {
        AlertDialog(
            onDismissRequest = { showBackup = false },
            title = { Text("配置备份 / 恢复") },
            text = {
                Column {
                    if (backupStatus != null) {
                        Text(backupStatus!!, color = AstraPrimary, fontSize = 12.sp)
                        Spacer(Modifier.height(6.dp))
                    }
                    OutlinedTextField(
                        value = backupText,
                        onValueChange = { backupText = it },
                        minLines = 5,
                        maxLines = 10,
                        placeholder = { Text("粘贴 AstraNG 备份 JSON 以恢复") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val ok = onImportBackup(backupText)
                    backupStatus = if (ok) "恢复成功" else "备份格式无效"
                    if (ok) showBackup = false
                }) { Text("恢复") }
            },
            dismissButton = { TextButton(onClick = { showBackup = false }) { Text("关闭") } },
        )
    }

    if (showAppPicker) {
        var query by remember { mutableStateOf("") }
        val visible = installedApps.filter { query.isBlank() || it.second.contains(query, true) || it.first.contains(query, true) }
        AlertDialog(
            onDismissRequest = { showAppPicker = false },
            title = { Text(appModeLabel(settings.perAppMode)) },
            text = {
                Column {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("搜索应用") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(modifier = Modifier.height(320.dp)) {
                        items(visible, key = { it.first }) { (pkg, label) ->
                            val checked = selectedApps.contains(pkg)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { check ->
                                        val next = selectedApps.toMutableSet()
                                        if (check) next.add(pkg) else next.remove(pkg)
                                        if (settings.perAppMode == 0) {
                                            onSettingsChanged(settings.copy(allowedApps = next))
                                        } else {
                                            onSettingsChanged(settings.copy(bypassApps = next))
                                        }
                                    },
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(label, fontSize = 13.sp, maxLines = 1)
                                    Text(pkg, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showAppPicker = false }) { Text("完成") } },
        )
    }
}

@Composable
private fun NumberField(
    label: String,
    value: Int,
    range: IntRange,
    modifier: Modifier = Modifier,
    onValueChange: (Int) -> Unit,
) {
    var text by remember { mutableStateOf(value.toString()) }
    LaunchedEffect(value) {
        val parsed = text.toIntOrNull()
        if (parsed == null || parsed.coerceIn(range) != value) text = value.toString()
    }
    OutlinedTextField(
        value = text,
        onValueChange = { raw ->
            text = raw
            raw.toIntOrNull()?.let { onValueChange(it.coerceIn(range)) }
        },
        label = { Text(label) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier,
    )
}
