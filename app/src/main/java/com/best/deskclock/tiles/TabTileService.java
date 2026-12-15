// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.tiles;

import static android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP;
import static android.content.Intent.FLAG_ACTIVITY_NEW_TASK;
import static com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences;

import android.annotation.SuppressLint;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.SharedPreferences;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import androidx.annotation.NonNull;

import com.best.deskclock.DeskClock;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.uidata.UiDataModel;
import com.best.deskclock.utils.SdkUtils;

/**
 * A quick-settings tile that opens one tab of the app. A tap selects the tab, lets the subclass
 * act (for example start the stopwatch) and opens the app. The tile is unavailable while its tab
 * is hidden in the settings.
 */
public abstract class TabTileService extends TileService {

    /** @return the tab the tile opens */
    @NonNull
    protected abstract UiDataModel.Tab tab();

    /** @return whether the tab is shown in the app, see {@link SettingsDAO#getVisibleTabs} */
    protected abstract boolean isTabVisible(SharedPreferences prefs);

    /** Sets the state and subtitle of the tile while its tab is visible. */
    protected abstract void showState(@NonNull Tile tile);

    /** Runs on a tap, after the tab is selected and before the app opens. */
    protected void onTap(@NonNull Intent intent) {
    }

    @Override
    public void onTileAdded() {
        super.onTileAdded();
        updateTile(getQsTile());
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    @Override
    public void onClick() {
        super.onClick();

        final Intent intent = new Intent(this, DeskClock.class)
            .addFlags(FLAG_ACTIVITY_NEW_TASK)
            .addFlags(FLAG_ACTIVITY_CLEAR_TOP);

        UiDataModel.getUiDataModel().setSelectedTab(tab());
        onTap(intent);

        if (SdkUtils.isAtLeastAndroid14()) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE));
        } else {
            startActivityAndCollapse(intent);
        }
    }

    @Override
    public void onStartListening() {
        super.onStartListening();
        updateTile(getQsTile());
    }

    @Override
    public void onStopListening() {
        super.onStopListening();
        updateTile(getQsTile());
    }

    private void updateTile(Tile tile) {
        if (tile == null) {
            return;
        }

        if (!isTabVisible(getDefaultSharedPreferences(this))) {
            tile.setState(Tile.STATE_UNAVAILABLE);
            if (SdkUtils.isAtLeastAndroid10()) {
                tile.setSubtitle(null);
            }
        } else {
            showState(tile);
        }
        tile.updateTile();
    }
}
