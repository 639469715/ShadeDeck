package com.shadedeck.app;

import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Intent;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** The entry point the user adds to the system's top pull-down quick settings. */
public final class DeckTileService extends TileService {
    @Override
    public void onStartListening() {
        super.onStartListening();
        Tile tile = getQsTile();
        if (tile == null) return;
        boolean enabled = DeckStore.isEnabled(this);
        int live = enabled ? DeckController.get(this).liveCount() : 0;
        tile.setLabel("幕控台");
        tile.setSubtitle(enabled ? (live > 0 ? live + " 个应用在线" : "正在准备") : "点按打开控制中心");
        tile.setState(enabled ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.updateTile();
    }

    @Override
    public void onClick() {
        super.onClick();
        Intent intent = new Intent(this, DeckActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(DeckActivity.EXTRA_FROM_TILE, true);
        PendingIntent pi = PendingIntent.getActivity(this, 301, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        if (isLocked()) {
            unlockAndRun(() -> startActivityAndCollapse(pi));
        } else {
            startActivityAndCollapse(pi);
        }
    }
}
