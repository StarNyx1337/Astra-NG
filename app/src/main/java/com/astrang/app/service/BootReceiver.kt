package com.astrang.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import com.astrang.app.data.AstraRepository

class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val settings = runCatching { AstraRepository.get().loadSettings() }.getOrNull() ?: return
        if (!settings.autoConnect || VpnService.prepare(context) != null) return
        val serviceIntent = Intent(context, AstraVpnService::class.java).apply {
            action = AstraVpnService.ACTION_CONNECT
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(serviceIntent)
        } else {
            context.startService(serviceIntent)
        }
    }
}
