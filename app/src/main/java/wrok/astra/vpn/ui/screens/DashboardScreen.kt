package wrok.astra.vpn.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import wrok.astra.vpn.core.AstraController
import wrok.astra.vpn.data.ProxySettings
import wrok.astra.vpn.ui.components.AstraCard
import wrok.astra.vpn.ui.components.SectionLabel
import wrok.astra.vpn.ui.components.SettingRow
import wrok.astra.vpn.ui.components.formatBytes
import wrok.astra.vpn.ui.components.formatDuration
import wrok.astra.vpn.ui.theme.AstraPrimary
import wrok.astra.vpn.ui.theme.AstraPrimaryDark
import wrok.astra.vpn.ui.theme.AstraSuccess

@Composable
fun DashboardScreen(
    state: AstraController.State,
    settings: ProxySettings,
    profileCount: Int,
    onToggleConnect: () -> Unit,
    onGoProfiles: () -> Unit,
    onScanQr: () -> Unit,
    onGoTunSettings: () -> Unit,
) {
    val connected = state.status == AstraController.Status.CONNECTED
    val connecting = state.status == AstraController.Status.CONNECTING

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // KernelSU 风格状态主卡片
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = Color.Transparent,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.linearGradient(
                            listOf(
                                AstraPrimaryDark.copy(alpha = 0.38f),
                                MaterialTheme.colorScheme.surface,
                            ),
                        ),
                    )
                    .clip(RoundedCornerShape(24.dp))
                    .padding(20.dp),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(88.dp)
                            .clip(CircleShape)
                            .background(
                                if (connected) AstraSuccess.copy(alpha = 0.18f)
                                else AstraPrimary.copy(alpha = 0.16f),
                            )
                            .clickable(onClick = onToggleConnect),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.PowerSettingsNew,
                            contentDescription = "Connect",
                            tint = if (connected) AstraSuccess else AstraPrimary,
                            modifier = Modifier.size(42.dp),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = when (state.status) {
                            AstraController.Status.CONNECTED -> "隧道已建立"
                            AstraController.Status.CONNECTING -> "正在建立隧道…"
                            AstraController.Status.ERROR -> "连接异常"
                            AstraController.Status.DISCONNECTED -> "点击电源启动代理"
                        },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = state.profileName ?: if (profileCount > 0) "$profileCount 个可用节点" else "尚未导入节点",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .clickable(onClick = onGoProfiles),
                    )
                    if (state.message != null) {
                        Text(
                            text = state.message!!,
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    if (connecting) {
                        androidx.compose.material3.LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        )
                    }
                    Spacer(Modifier.height(18.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        Metric(Icons.Rounded.ArrowUpward, "上传", formatBytes(state.uploadBytes))
                        Metric(Icons.Rounded.ArrowDownward, "下载", formatBytes(state.downloadBytes))
                        Metric(Icons.Rounded.Schedule, "时长", formatDuration(state.uptimeMillis))
                    }
                }
            }
        }

        SectionLabel("快捷操作")
        AstraCard {
            Column {
                SettingRow(
                    icon = Icons.Rounded.QrCode2,
                    title = "扫码订阅",
                    subtitle = "扫描二维码添加订阅或节点分享链接",
                    onClick = onScanQr,
                )
                SettingRow(
                    icon = Icons.Rounded.Settings,
                    title = "TUN 设置",
                    subtitle = "隧道地址、MTU、路由模式与分应用代理",
                    onClick = onGoTunSettings,
                )
            }
        }

        SectionLabel("核心状态")
        AstraCard {
            Column {
                InfoLine("引擎", "V2Ray Core (JNI)")
                InfoLine("运行模式", if (settings.transparentProxy) "TUN 透明代理" else "本地 SOCKS / HTTP")
                InfoLine("隧道", "${settings.tunIpv4Address}/${settings.tunIpv4Prefix} · MTU ${settings.tunMtu}")
                InfoLine("路由", routingModeLabel(settings.routingMode))
                InfoLine("DNS", settings.dns)
                InfoLine("探测", if (settings.sniffer) "已开启 (${settings.sniffingTargets})" else "已关闭")
                InfoLine("分应用", if (settings.perAppProxy) appModeLabel(settings.perAppMode) else "全部应用")
                InfoLine("本地端口", "SOCKS ${settings.socksPort} · HTTP ${settings.httpPort}")
                InfoLine("核心库", if (state.coreAvailable) "libv2ray.so 已就绪" else "未集成 libv2ray.so")
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun Metric(icon: ImageVector, label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = AstraPrimary, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(4.dp))
            Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
        }
        Text(value, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        Spacer(Modifier.weight(1f))
        Text(
            value,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}
