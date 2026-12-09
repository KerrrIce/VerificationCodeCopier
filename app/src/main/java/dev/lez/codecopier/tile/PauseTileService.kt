package dev.lez.codecopier.tile

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dev.lez.codecopier.data.AppSettings

/** Quick Settings tile that pauses and resumes copying. */
class PauseTileService : TileService() {

    override fun onStartListening() = updateTile()

    override fun onClick() {
        val settings = AppSettings(this)
        settings.enabled = !settings.enabled
        updateTile()
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        val enabled = AppSettings(this).enabled
        tile.state = if (enabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.subtitle = if (enabled) "On" else "Paused"
        tile.updateTile()
    }
}
