package wrok.astra.vpn.service

import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import androidx.core.app.NotificationCompat
import wrok.astra.vpn.AstraApplication
import wrok.astra.vpn.MainActivity
import wrok.astra.vpn.R
import wrok.astra.vpn.core.AstraController
import wrok.astra.vpn.core.AstraLogger
import wrok.astra.vpn.data.AstraRepository
import wrok.astra.vpn.data.RoutingModes

class AstraVpnService : VpnService() {

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CONNECT -> startProxy()
            ACTION_DISCONNECT -> stopSelf()
            else -> stopSelf()
        }
        return START_STICKY
    }

    private fun startProxy() {
        AstraLogger.i("VpnService", "startProxy action")
        val repo = AstraRepository.get()
        val settings = repo.loadSettings()
        val profile = AstraController.selectedProfile()
        if (profile == null) {
            AstraController.reportError("请先导入或添加一个代理节点")
            stopSelf()
            return
        }

        val dnsServers = settings.dns.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        val mtu = settings.tunMtu.coerceIn(576, 1500)
        val ipv4Address = settings.tunIpv4Address.ifBlank { "10.23.0.2" }
        val ipv4Prefix = settings.tunIpv4Prefix.coerceIn(8, 32)
        val bypassLan = settings.routingMode == RoutingModes.BYPASS_LAN ||
            settings.routingMode == RoutingModes.BYPASS_LAN_AND_CHINA
        val builder = Builder()
            .setSession("AstraNG · ${profile.name}")
            .setMtu(mtu)
            .addAddress(ipv4Address, ipv4Prefix)

        if (settings.transparentProxy) {
            if (bypassLan) {
                ROUTED_IPV4.forEach { cidr ->
                    val parts = cidr.split('/')
                    runCatching { builder.addRoute(parts[0], parts[1].toInt()) }
                }
            } else {
                builder.addRoute("0.0.0.0", 0)
            }
        }
        dnsServers.forEach { runCatching { builder.addDnsServer(it) } }
        builder.addSearchDomain("local")

        if (settings.ipv6) {
            builder.addAddress(
                settings.tunIpv6Address.ifBlank { "fdfe:dcba:9876::2" },
                settings.tunIpv6Prefix.coerceIn(64, 128),
            )
            if (settings.transparentProxy) {
                if (bypassLan) {
                    builder.addRoute("2000::", 3)
                    builder.addRoute("fc00::", 18)
                } else {
                    builder.addRoute("::", 0)
                }
            }
        }

        // 分应用代理：与 Android VpnService 约束一致，白名单与黑名单互斥；
        // 始终排除自身包名，避免应用自己的订阅/日志流量回环进隧道。
        if (settings.perAppProxy && settings.perAppMode == 0) {
            val allowed = settings.allowedApps.filter { it != packageName }
            if (allowed.isNotEmpty()) {
                allowed.forEach { runCatching { builder.addAllowedApplication(it) } }
            } else {
                runCatching { builder.addDisallowedApplication(packageName) }
            }
        } else {
            runCatching { builder.addDisallowedApplication(packageName) }
            if (settings.perAppProxy) {
                settings.bypassApps.filter { it != packageName }
                    .forEach { runCatching { builder.addDisallowedApplication(it) } }
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { builder.setMetered(false) }
        }

        val fd = runCatching { builder.establish() }.getOrNull()
        AstraLogger.i(
            "VpnService",
            "establish fd=${fd != null} mtu=$mtu addr=$ipv4Address/$ipv4Prefix dns=${dnsServers.size} " +
                "ipv6=${settings.ipv6} tun=${settings.transparentProxy} routing=${settings.routingMode}",
        )
        if (fd == null) {
            AstraController.reportError("建立 VPN 隧道失败，请检查系统授权")
            stopSelf()
            return
        }

        startForegroundCompat()
        AstraController.onCoreStarted(fd)
    }

    private fun startForegroundCompat() {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pi = PendingIntent.getActivity(
            this, 0, launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(this, AstraApplication.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_notify)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(AstraController.state.value.profileName ?: "AstraNG")
            .setContentIntent(pi)
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                AstraApplication.NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(AstraApplication.NOTIFICATION_ID, notification)
        }
    }

    override fun onRevoke() {
        AstraController.onCoreStopped()
        stopSelf()
        super.onRevoke()
    }

    override fun onDestroy() {
        AstraController.onCoreStopped()
        super.onDestroy()
    }

    companion object {
        /** 绕过局域网时使用的 IPv4 路由（排除私有网段，与 v2rayNG 保持一致） */
        private val ROUTED_IPV4 = listOf(
            "0.0.0.0/5", "8.0.0.0/7", "11.0.0.0/8", "12.0.0.0/6", "16.0.0.0/4",
            "32.0.0.0/3", "64.0.0.0/2", "128.0.0.0/3", "160.0.0.0/5", "168.0.0.0/6",
            "172.0.0.0/12", "172.32.0.0/11", "172.64.0.0/10", "172.128.0.0/9", "173.0.0.0/8",
            "174.0.0.0/7", "176.0.0.0/4", "192.0.0.0/9", "192.128.0.0/11", "192.160.0.0/13",
            "192.169.0.0/16", "192.170.0.0/15", "192.172.0.0/14", "192.176.0.0/12",
            "192.192.0.0/10", "193.0.0.0/8", "194.0.0.0/7", "196.0.0.0/6", "200.0.0.0/5",
            "208.0.0.0/4", "240.0.0.0/4",
        )

        const val ACTION_CONNECT = "wrok.astra.vpn.action.CONNECT"
        const val ACTION_DISCONNECT = "wrok.astra.vpn.action.DISCONNECT"
    }
}
