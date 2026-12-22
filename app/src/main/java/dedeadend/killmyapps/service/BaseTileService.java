package dedeadend.killmyapps.service;

import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import dedeadend.killmyapps.App;
import dedeadend.killmyapps.util.QuickActionsHelper;

public abstract class BaseTileService extends TileService {

    private static final long RESET_DELAY_MS = 3000L;

    protected abstract int getAction();

    protected abstract String getIdleLabel();

    protected abstract String getWorkingLabel();

    private boolean isRunning;
    private boolean isDestroyed;

    private final Runnable resetTile = () -> {
        if (!isDestroyed && !isRunning) {
            updateTile(getIdleLabel(), Tile.STATE_INACTIVE);
        }
    };

    @Override
    public void onStartListening() {
        super.onStartListening();
        App.handler.removeCallbacks(resetTile);
        if (isRunning) {
            updateTile(getWorkingLabel(), Tile.STATE_ACTIVE);
        } else {
            updateTile(getIdleLabel(), Tile.STATE_INACTIVE);
        }
    }

    @Override
    public void onStopListening() {
        App.handler.removeCallbacks(resetTile);
        super.onStopListening();
    }

    @Override
    public void onDestroy() {
        isDestroyed = true;
        App.handler.removeCallbacks(resetTile);
        super.onDestroy();
    }

    @Override
    public void onClick() {
        super.onClick();
        Tile tile = getQsTile();
        if (isRunning || tile == null || tile.getState() != Tile.STATE_INACTIVE)
            return;
        isRunning = true;
        App.handler.removeCallbacks(resetTile);
        updateTile(getWorkingLabel(), Tile.STATE_ACTIVE);

        QuickActionsHelper.runAsync(getAction(), result -> {
            isRunning = false;
            if (isDestroyed) {
                return;
            }
            updateTile(result.status, result.success ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
            App.handler.removeCallbacks(resetTile);
            App.handler.postDelayed(resetTile, RESET_DELAY_MS);
        });
    }

    private void updateTile(String label, int state) {
        if (isDestroyed) {
            return;
        }
        Tile tile = getQsTile();
        if (tile == null)
            return;
        tile.setLabel(label);
        tile.setState(state);
        tile.updateTile();
    }
}
