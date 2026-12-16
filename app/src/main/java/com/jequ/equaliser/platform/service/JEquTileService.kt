package com.jequ.equaliser.platform.service

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.jequ.equaliser.JEquApplication

class JEquTileService : TileService() {

  override fun onStartListening() {
    super.onStartListening()
    syncTile()
  }

  override fun onClick() {
    super.onClick()
    val container = (application as? JEquApplication)?.container ?: return
    container.toggleMasterEnabled()
    syncTile()
  }

  private fun syncTile() {
    val container = (application as? JEquApplication)?.container ?: return
    val enabled = container.activeDspConfig.value.masterEnabled
    qsTile?.let { tile ->
      tile.state = if (enabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
      tile.subtitle = if (enabled) "ON" else "OFF"
      tile.updateTile()
    }
  }
}
