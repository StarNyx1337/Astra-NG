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
        val firstDns = dnsServers.firstOrNull() ?: "1.1.1.1"
        val mtu = settings.tunMtu.coerceIn(576, 1500)
        val ipv4Address = settings.tunIpv4Address.ifBlank { "10.23.0.2" }
        val ipv4Prefix = settings.tunIpv4Prefix.coerceIn(8, 32)
        val builder = Builder()
            .setSession("AstraNG · ${profile.name}")
            .setMtu(mtu)
            .addAddress(ipv4Address, ipv4Prefix)

        if (settings.transparentProxy) {
            builder.addRoute("0.0.0.0", 0)
        }
        dnsServers.forEach { runCatching { builder.addDnsServer(it) } }
        builder.addSearchDomain("local")

        if (settings.ipv6) {
            builder.addAddress(
                settings.tunIpv6Address.ifBlank { "fdfe:dcba:9876::2" },
                settings.tunIpv6Prefix.coerceIn(64, 128),
            )
            if (settings.transparentProxy) builder.addRoute("::", 0)
        }

        if (settings.perAppProxy) {
            val selected = if (settings.perAppMode == 0) settings.allowedApps else settings.bypassApps
            if (settings.perAppMode == 0) {
                // 白名单模式：若尚未选择任何应用，不限制任何应用，避免整条隧道无流量
                if (selected.isNotEmpty()) {
                    selected.forEach { runCatching { builder.addAllowedApplication(it) } }
                }
            } else {
                selected.forEach { runCatching { builder.addDisallowedApplication(it) } }
            }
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
        const val ACTION_CONNECT = "wrok.astra.vpn.action.CONNECT"
        const val ACTION_DISCONNECT = "wrok.astra.vpn.action.DISCONNECT"
    }
}
