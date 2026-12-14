// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.content.Context;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.fragment.app.FragmentActivity;

import com.best.deskclock.R;
import com.best.deskclock.mighty.mute.GlobalMuteController;
import com.google.android.material.materialswitch.MaterialSwitch;

/**
 * The black and white "All" switch in the toolbar of the Calendar tab, after sync and settings.
 * <p>
 * On = the alarms ring. A tap turns all alarms off until it is switched on again, a long press
 * picks an end with the same sheet as everywhere. It is the same state as Settings > Quiet time >
 * Global off, so it needs no setting of its own. Profiles keep their own switches.
 */
public final class CalendarAllSwitch {

    private final FragmentActivity mActivity;
    /** Runs after every change, so the Calendar tab updates its red line. */
    private final Runnable mOnChanged;
    @Nullable
    private MaterialSwitch mSwitch;
    @Nullable
    private CalendarPauseSheet mSheet;

    public CalendarAllSwitch(@NonNull FragmentActivity activity, @NonNull Runnable onChanged) {
        mActivity = activity;
        mOnChanged = onChanged;
    }

    /** Puts the switch into the toolbar item. */
    public void attach(@NonNull MenuItem item, @NonNull LayoutInflater inflater) {
        final View view = inflater.inflate(R.layout.calendar_all_switch_action, null, false);
        bind(view);
        item.setActionView(view);
    }

    private void bind(@NonNull View view) {
        mSwitch = view.findViewById(R.id.all_alarms_switch);
        mSwitch.setOnLongClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            mSheet = CalendarPauseSheet.showGlobal(mActivity, mActivity.getSupportFragmentManager(), false,
                this::changed);
            return true;
        });
        refresh();
    }

    /** Shows what is saved: off while Global off is on. */
    public void refresh() {
        if (mSwitch == null) {
            return;
        }
        mSwitch.setOnCheckedChangeListener(null);
        mSwitch.setChecked(!GlobalMuteController.isOffActive(mActivity));
        mSwitch.setOnCheckedChangeListener((button, checked) -> setOn(checked));
    }

    private void setOn(boolean on) {
        final Context context = mActivity;
        if (on) {
            GlobalMuteController.disableOff(context);
        } else {
            GlobalMuteController.offUntil(context, GlobalMuteController.FOREVER);
        }
        changed();
    }

    /** Plans the wake-up at the end of Global off and updates the widgets and the tab. */
    private void changed() {
        CalendarProfilePause.globalChanged(mActivity);
        refresh();
        mOnChanged.run();
    }

    @VisibleForTesting
    @Nullable
    public CalendarPauseSheet getSheet() {
        return mSheet;
    }
}
