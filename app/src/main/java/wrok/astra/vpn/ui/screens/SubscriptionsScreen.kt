package wrok.astra.vpn.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import wrok.astra.vpn.data.ProxyProfile
import wrok.astra.vpn.data.Subscription
import wrok.astra.vpn.ui.components.AstraCard
import wrok.astra.vpn.ui.components.SectionLabel
import wrok.astra.vpn.ui.components.SettingRow
import wrok.astra.vpn.ui.theme.AstraPrimary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SubscriptionsScreen(
    subscriptions: List<Subscription>,
    profiles: List<ProxyProfile>,
    onAddSubscription: (String, String) -> Unit,
    onRefresh: (Subscription) -> Unit,
    onDelete: (Subscription) -> Unit,
    onImportLinks: (String) -> Int,
    onScanQr: () -> Unit,
    qrStatus: String? = null,
) {
    var showAdd by remember { mutableStateOf(false) }
    var nameInput by remember { mutableStateOf("") }
    var urlInput by remember { mutableStateOf("") }
    var showPaste by remember { mutableStateOf(false) }
    var pasteInput by remember { mutableStateOf("") }
    var statusText by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            AstraCard {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = onScanQr, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.QrCode2, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("扫码订阅")
                    }
                    OutlinedButton(onClick = { showAdd = true }, modifier = Modifier.weight(1f)) {
                        Text("手动添加")
                    }
                }
            }
        }
        item {
            SectionLabel(
                title = "订阅组 (${subscriptions.size})",
                actionText = "添加订阅",
                onAction = { showAdd = true },
            )
        }
        if (subscriptions.isEmpty()) {
            item {
                AstraCard {
                    Text(
                        "还没有订阅。点击右上角「添加订阅」粘贴 V2rayNG 或 Clash 订阅地址，或在下方直接导入分享链接。",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                    )
                }
            }
        }
        items(subscriptions, key = { it.id }) { sub ->
            val count = profiles.count { it.subscriptionId == sub.id }
            AstraCard {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.AddLink, contentDescription = null, tint = AstraPrimary)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(sub.name, fontWeight = FontWeight.SemiBold)
                            Text(
                                sub.url,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 11.sp,
                                maxLines = 1,
                            )
                        }
                        IconButton(onClick = { onRefresh(sub) }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Refresh", tint = AstraPrimary)
                        }
                        IconButton(onClick = { onDelete(sub) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "节点 $count · 更新于 ${formatTime(sub.lastUpdated)}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp,
                    )
                }
            }
        }
        item { SectionLabel("快捷导入") }
        item {
            AstraCard {
                SettingRow(
                    icon = Icons.Rounded.QrCode2,
                    title = "扫码添加订阅",
                    subtitle = "识别 V2rayNG / Clash 订阅地址或节点分享链接",
                    onClick = onScanQr,
                )
                SettingRow(
                    icon = Icons.Rounded.ContentPaste,
                    title = "从剪贴板 / 文本导入节点",
                    subtitle = "支持 V2rayNG 分享链接与 Clash YAML 订阅",
                    onClick = { showPaste = true },
                )
                if (qrStatus != null) {
                    Text(qrStatus!!, color = AstraPrimary, fontSize = 12.sp)
                }
                if (statusText != null) {
                    Text(statusText!!, color = AstraPrimary, fontSize = 12.sp)
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }

    if (showAdd) {
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("添加订阅") },
            text = {
                Column {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        label = { Text("名称") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        label = { Text("订阅地址 (V2rayNG / Clash)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "自动识别 V2rayNG 与 Clash 订阅格式，支持 Base64 编码",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (urlInput.isNotBlank()) {
                        onAddSubscription(nameInput.ifBlank { "订阅 ${subscriptions.size + 1}" }, urlInput.trim())
                        statusText = "已添加订阅，点击刷新图标获取节点"
                        nameInput = ""
                        urlInput = ""
                    }
                    showAdd = false
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("取消") } },
        )
    }

    if (showPaste) {
        AlertDialog(
            onDismissRequest = { showPaste = false },
            title = { Text("导入订阅内容") },
            text = {
                Column {
                    OutlinedTextField(
                        value = pasteInput,
                        onValueChange = { pasteInput = it },
                        minLines = 4,
                        maxLines = 8,
                        placeholder = { Text("每行一个分享链接，或粘贴 Clash YAML / Base64 订阅") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "支持 V2rayNG 分享链接与 Clash YAML 订阅",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val count = onImportLinks(pasteInput)
                    statusText = if (count > 0) "成功导入 $count 个节点" else "未识别到有效链接"
                    pasteInput = ""
                    showPaste = false
                }) { Text("导入") }
            },
            dismissButton = { TextButton(onClick = { showPaste = false }) { Text("取消") } },
        )
    }
}

private fun formatTime(ts: Long): String {
    if (ts <= 0L) return "尚未更新"
    return SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(ts))
}
