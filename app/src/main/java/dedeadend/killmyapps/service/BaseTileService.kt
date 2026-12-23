package dedeadend.killmyapps.service

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dedeadend.killmyapps.App
import dedeadend.killmyapps.util.QuickActionsHelper
import dedeadend.killmyapps.widget.BaseWidgetProvider

abstract class BaseTileService : TileService() {

    protected abstract fun getAction(): Int

    protected abstract fun getIdleLabel(): String

    protected abstract fun getWorkingLabel(): String

    private var isRunning = false
    private var isDestroyed = false
    private var isListening = false

    private val resetTile = Runnable {
        if (!isDestroyed && isListening && !isRunning) {
            updateTile(getIdleLabel(), Tile.STATE_INACTIVE)
        }
    }

    override fun onStartListening() {
        super.onStartListening()
        isListening = true
        App.handler?.removeCallbacks(resetTile)
        if (isRunning) {
            updateTile(getWorkingLabel(), Tile.STATE_ACTIVE)
        } else {
            updateTile(getIdleLabel(), Tile.STATE_INACTIVE)
        }
    }

    override fun onStopListening() {
        isListening = false
        App.handler?.removeCallbacks(resetTile)
        super.onStopListening()
    }

    override fun onDestroy() {
        isListening = false
        isDestroyed = true
        App.handler?.removeCallbacks(resetTile)
        super.onDestroy()
    }

    override fun onClick() {
        super.onClick()
        val tile = qsTile
        if (isRunning || tile == null || tile.state != Tile.STATE_INACTIVE) return
        isRunning = true
        App.handler?.removeCallbacks(resetTile)
        updateTile(getWorkingLabel(), Tile.STATE_ACTIVE)

        val action = getAction()
        QuickActionsHelper.runAsync(action, { result ->
            isRunning = false
            if (result.success && action != QuickActionsHelper.ACTION_SLEEP) {
                BaseWidgetProvider.refreshAllMultiWidgets(App.context)
            }
            if (isDestroyed || !isListening) return@runAsync
            updateTile(result.status, if (result.success) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE)
            App.handler?.removeCallbacks(resetTile)
            App.handler?.postDelayed(resetTile, RESET_DELAY_MS)
        }, false)
    }

    private fun updateTile(label: String, state: Int) {
        if (isDestroyed || !isListening) return
        val tile = qsTile ?: return
        try {
            tile.label = label
            tile.state = state
            tile.updateTile()
        } catch (_: RuntimeException) {
        }
    }

    companion object {
        private const val RESET_DELAY_MS = 3000L
    }
}
