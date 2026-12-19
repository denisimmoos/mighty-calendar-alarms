// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.tiles;

import android.content.Context;

import androidx.annotation.NonNull;

import com.best.deskclock.R;
import com.best.deskclock.mighty.mute.GlobalMuteController;

/** Quick-settings tile for the "All alarms" switch: Global off (#110). */
public class AllAlarmsTileService extends QuietTileService {

    @Override
    protected boolean isSwitchedOff(@NonNull Context context) {
        return GlobalMuteController.isOffActive(context);
    }

    @Override
    protected long endTime(@NonNull Context context) {
        return GlobalMuteController.getOffEndTime(context);
    }

    @Override
    protected void toggle(@NonNull Context context) {
        GlobalMuteController.setOff(context, !GlobalMuteController.isOffActive(context));
    }

    @Override
    protected int label() {
        return R.string.quiet_tile_all_alarms;
    }

    @Override
    protected boolean onWhenSwitchedOff() {
        return false;
    }

    @Override
    protected int icon(boolean switchedOff) {
        return switchedOff ? R.drawable.ic_quiet_bell_off : R.drawable.ic_quiet_bell;
    }
}
