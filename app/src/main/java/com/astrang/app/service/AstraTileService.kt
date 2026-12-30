package com.astrang.app.service

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.astrang.app.BootstrapActivity
import com.astrang.app.core.AstraController

/** Android 7.0+ 快速设置磁贴 */
@SuppressLint("NewApi")
class AstraTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onClick() {
        super.onClick()
        val connected = AstraController.state.value.status == AstraController.Status.CONNECTED
        if (connected) {
            AstraController.disconnect(this)
        } else if (VpnService.prepare(this) == null) {
            AstraController.connect(this)
        } else {
            val intent = Intent(this, BootstrapActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { startActivityAndCollapse(intent) }
        }
        updateTile()
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        val connected = AstraController.state.value.status == AstraController.Status.CONNECTED
        tile.state = if (connected) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(com.astrang.app.R.string.tile_label)
        tile.contentDescription = getString(
            if (connected) com.astrang.app.R.string.connected else com.astrang.app.R.string.disconnected,
        )
        tile.updateTile()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) {
            runCatching { TileService.requestListeningState(this, ComponentName(this, AstraTileService::class.java)) }
        }
    }
}
