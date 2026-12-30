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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import wrok.astra.vpn.data.ProxySettings
import wrok.astra.vpn.ui.components.AstraCard
import wrok.astra.vpn.ui.components.ModuleToggleRow
import wrok.astra.vpn.ui.components.SectionLabel
import wrok.astra.vpn.ui.components.SettingRow

@Composable
fun SettingsScreen(
    settings: ProxySettings,
    onSettingsChanged: (ProxySettings) -> Unit,
    onExportBackup: () -> String,
    onImportBackup: (String) -> Boolean,
    logPath: String,
    onTestLog: () -> Unit,
) {
    var showLicense by remember { mutableStateOf(false) }
    var showBackup by remember { mutableStateOf(false) }
    var showLog by remember { mutableStateOf(false) }
    var backupText by remember { mutableStateOf("") }
    var backupStatus by remember { mutableStateOf<String?>(null) }

    LazyColumn(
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

        item { SectionLabel("代理设置") }
        item {
            AstraCard {
                OutlinedTextField(
                    value = settings.dns,
                    onValueChange = { onSettingsChanged(settings.copy(dns = it)) },
                    label = { Text("DNS 服务器（逗号分隔）") },
                    leadingIcon = { androidx.compose.material3.Icon(Icons.Rounded.Dns, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                ModuleToggleRow(
                    icon = Icons.Rounded.Settings,
                    title = "开机自动连接",
                    subtitle = "系统启动完成后尝试恢复上次代理（需已授予 VPN 权限）",
                    checked = settings.autoConnect,
                    onCheckedChange = { onSettingsChanged(settings.copy(autoConnect = it)) },
                )
            }
        }

        item { SectionLabel("配置与关于") }
        item {
            AstraCard {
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
                    subtitle = "AstraNG v1.0.3 · MIT + NoClaude",
                    onClick = { showLicense = true },
                )
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }

    if (showLicense) {
        AlertDialog(
            onDismissRequest = { showLicense = false },
            title = { Text("AstraNG v1.0.3") },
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
                        Text(backupStatus!!, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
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
}
