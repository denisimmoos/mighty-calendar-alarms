// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.tiles;

import android.content.Intent;
import android.content.SharedPreferences;
import android.service.quicksettings.Tile;

import androidx.annotation.NonNull;

import com.best.deskclock.R;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.data.Stopwatch;
import com.best.deskclock.events.Events;
import com.best.deskclock.uidata.UiDataModel;
import com.best.deskclock.utils.SdkUtils;

/** Quick-settings tile that starts or pauses the stopwatch and opens its tab. */
public class StopwatchTileService extends TabTileService {

    @NonNull
    @Override
    protected UiDataModel.Tab tab() {
        return UiDataModel.Tab.STOPWATCH;
    }

    @Override
    protected boolean isTabVisible(SharedPreferences prefs) {
        return SettingsDAO.isStopwatchTabVisible(prefs);
    }

    @Override
    protected void onTap(@NonNull Intent intent) {
        final int label = intent.getIntExtra(Events.EXTRA_EVENT_LABEL, R.string.label_intent);
        if (DataModel.getDataModel().getStopwatch().isRunning()) {
            DataModel.getDataModel().pauseStopwatch();
            Events.sendStopwatchEvent(R.string.action_pause, label);
        } else {
            DataModel.getDataModel().startStopwatch();
            Events.sendStopwatchEvent(R.string.action_start, label);
        }
    }

    @Override
    protected void showState(@NonNull Tile tile) {
        final Stopwatch stopwatch = DataModel.getDataModel().getStopwatch();
        tile.setState(stopwatch.isReset() ? Tile.STATE_INACTIVE : Tile.STATE_ACTIVE);
        if (SdkUtils.isAtLeastAndroid10()) {
            tile.setSubtitle(getString(stopwatch.isRunning()
                ? R.string.shortcut_pause_stopwatch_short
                : R.string.shortcut_start_stopwatch_short));
        }
    }
}
