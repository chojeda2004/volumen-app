package pe.oro.ultralowvolume

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlin.math.roundToInt

class AttenuatorTileService : TileService() {

    private val stateListener: (AttenuatorState) -> Unit = { state ->
        updateTile(state)
    }

    override fun onStartListening() {
        super.onStartListening()
        AttenuatorService.addListener(this, stateListener)
        updateTile(AttenuatorService.currentState)
    }

    override fun onStopListening() {
        AttenuatorService.removeListener(stateListener)
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        AttenuatorService.toggle(this)
    }

    private fun updateTile(state: AttenuatorState) {
        val tile = qsTile ?: return
        if (state.enabled) {
            tile.state = Tile.STATE_ACTIVE
            tile.label = "-${state.attenuationDb.roundToInt()} dB"
        } else {
            tile.state = Tile.STATE_INACTIVE
            tile.label = getString(R.string.tile_label)
        }
        tile.updateTile()
    }
}
