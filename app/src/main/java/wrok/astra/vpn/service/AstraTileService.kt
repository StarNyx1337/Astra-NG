package wrok.astra.vpn.service

import android.annotation.SuppressLint
import android.content.Intent
import android.net.VpnService
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import wrok.astra.vpn.MainActivity
import wrok.astra.vpn.core.AstraController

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
            val intent = Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { startActivityAndCollapse(intent) }
        }
        updateTile()
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        val connected = AstraController.state.value.status == AstraController.Status.CONNECTED
        tile.state = if (connected) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(wrok.astra.vpn.R.string.tile_label)
        tile.contentDescription = getString(
            if (connected) wrok.astra.vpn.R.string.connected else wrok.astra.vpn.R.string.disconnected,
        )
        tile.updateTile()
    }
}
