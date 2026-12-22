package com.activitytrace.capture

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.activitytrace.R

/**
 * Quick Settings toggle for [CaptureControl]. Active means capture is running,
 * inactive means the user paused it.
 */
class CaptureTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onClick() {
        super.onClick()
        CaptureControl.setPaused(this, !CaptureControl.isPaused(this))
        updateTile()
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        tile.state = if (CaptureControl.isPaused(this)) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
        tile.label = getString(R.string.capture_tile_label)
        tile.updateTile()
    }
}
