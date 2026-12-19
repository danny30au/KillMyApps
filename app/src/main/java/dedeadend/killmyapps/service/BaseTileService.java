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

    private final Runnable resetTile = () -> updateTile(getIdleLabel(), Tile.STATE_INACTIVE);

    @Override
    public void onStartListening() {
        super.onStartListening();
        App.handler.removeCallbacks(resetTile);
        updateTile(getIdleLabel(), Tile.STATE_INACTIVE);
    }

    @Override
    public void onStopListening() {
        App.handler.removeCallbacks(resetTile);
        super.onStopListening();
    }

    @Override
    public void onDestroy() {
        App.handler.removeCallbacks(resetTile);
        super.onDestroy();
    }

    @Override
    public void onClick() {
        super.onClick();
        Tile tile = getQsTile();
        if (tile == null || tile.getState() != Tile.STATE_INACTIVE)
            return;
        App.handler.removeCallbacks(resetTile);
        updateTile(getWorkingLabel(), Tile.STATE_ACTIVE);

        QuickActionsHelper.runAsync(getAction(), result -> {
            updateTile(result.status, Tile.STATE_ACTIVE);
            App.handler.removeCallbacks(resetTile);
            App.handler.postDelayed(resetTile, RESET_DELAY_MS);
        });
    }

    private void updateTile(String label, int state) {
        Tile tile = getQsTile();
        if (tile == null)
            return;
        tile.setLabel(label);
        tile.setState(state);
        tile.updateTile();
    }
}
