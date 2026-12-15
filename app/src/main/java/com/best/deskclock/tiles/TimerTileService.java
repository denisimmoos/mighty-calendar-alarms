// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.tiles;

import android.content.SharedPreferences;
import android.service.quicksettings.Tile;

import androidx.annotation.NonNull;

import com.best.deskclock.R;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.data.Timer;
import com.best.deskclock.uidata.UiDataModel;
import com.best.deskclock.utils.SdkUtils;

import java.util.List;

/** Quick-settings tile that opens the timers and shows how many there are. */
public class TimerTileService extends TabTileService {

    @NonNull
    @Override
    protected UiDataModel.Tab tab() {
        return UiDataModel.Tab.TIMERS;
    }

    @Override
    protected boolean isTabVisible(SharedPreferences prefs) {
        return SettingsDAO.isTimerTabVisible(prefs);
    }

    @Override
    protected void showState(@NonNull Tile tile) {
        final List<Timer> timers = DataModel.getDataModel().getTimers();
        boolean inUse = false;
        for (Timer timer : timers) {
            if (timer.isRunning() || timer.isPaused()) {
                inUse = true;
                break;
            }
        }
        tile.setState(inUse ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);

        if (SdkUtils.isAtLeastAndroid10()) {
            final int count = timers.size();
            tile.setSubtitle(getResources().getQuantityString(R.plurals.timers_in_use, count, count));
        }
    }
}
