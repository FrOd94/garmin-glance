package com.personal.garminglance.tile

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.personal.garminglance.data.AppStateStore
import com.personal.garminglance.worker.GarminSyncWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Android Quick Settings Tile showing Body Battery at a glance; tap to trigger an immediate sync.
 */
class GarminGlanceTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTileVisual()
    }

    override fun onClick() {
        super.onClick()
        qsTile?.let { tile ->
            tile.label = "Syncing…"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = "Garmin Glance"
            }
            tile.state = Tile.STATE_ACTIVE
            tile.updateTile()
        }
        GarminSyncWorker.enqueueImmediate(applicationContext)
    }

    private fun refreshTileVisual() {
        val tile = qsTile ?: return
        CoroutineScope(Dispatchers.IO).launch {
            val state = runCatching { AppStateStore(applicationContext).getState() }.getOrNull()
            val today = state?.richHealth?.today()
            val bb = today?.bodyBatteryLatest
            val recovery = today?.computedRecoveryScore
            tile.label = if (bb != null) "BB $bb" else "Garmin BB"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = when {
                    recovery != null -> "Ready $recovery"
                    state?.richHealth?.lastUpdatedEpochMillis != null -> state.richHealth.formattedUpdated()
                    else -> "Tap to sync"
                }
            }
            tile.state = if (bb != null && bb >= 30) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            tile.updateTile()
        }
    }
}
