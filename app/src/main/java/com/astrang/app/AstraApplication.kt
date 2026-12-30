package com.astrang.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import com.astrang.app.core.AstraController
import com.astrang.app.data.AstraRepository

class AstraApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        AstraRepository.init(this)
        AstraController.init(this)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.notification_title)
                setShowBadge(false)
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    companion object {
        const val CHANNEL_ID = "astrang_vpn_channel"
        const val NOTIFICATION_ID = 2026
    }
}
