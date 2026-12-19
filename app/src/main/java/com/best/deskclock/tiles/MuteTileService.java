// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.tiles;

import android.content.Context;

import androidx.annotation.NonNull;

import com.best.deskclock.R;
import com.best.deskclock.mighty.mute.GlobalMuteController;

/** Quick-settings tile for the "Mute" switch: Global mute, in the mode chosen last (#110). */
public class MuteTileService extends QuietTileService {

    @Override
    protected boolean isSwitchedOff(@NonNull Context context) {
        return GlobalMuteController.isActive(context);
    }

    @Override
    protected long endTime(@NonNull Context context) {
        return GlobalMuteController.getEndTime(context);
    }

    @Override
    protected void toggle(@NonNull Context context) {
        GlobalMuteController.setMuted(context, !GlobalMuteController.isActive(context));
    }

    @Override
    protected int label() {
        return R.string.quiet_tile_mute;
    }

    @Override
    protected boolean onWhenSwitchedOff() {
        return true;
    }

    @Override
    protected int icon(boolean switchedOff) {
        return switchedOff ? R.drawable.ic_quiet_volume_off : R.drawable.ic_quiet_volume_up;
    }
}
