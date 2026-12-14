// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.format.DateUtils;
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
    /** Switches on again on screen when the end time of Global off comes while the app is open. */
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final Runnable mEnded = this::ended;

    public CalendarAllSwitch(@NonNull FragmentActivity activity, @NonNull Runnable onChanged) {
        mActivity = activity;
        mOnChanged = onChanged;
    }

    /** Puts the switch into the toolbar item. An action view has no parent yet, like the sync button. */
    @android.annotation.SuppressLint("InflateParams")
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
        mHandler.removeCallbacks(mEnded);
        if (mSwitch == null) {
            return;
        }
        final boolean off = GlobalMuteController.isOffActive(mActivity);
        mSwitch.setOnCheckedChangeListener(null);
        mSwitch.setChecked(!off);
        mSwitch.setOnCheckedChangeListener((button, checked) -> setOn(checked));
        if (off) {
            final long left = GlobalMuteController.getOffEndTime(mActivity) - System.currentTimeMillis();
            if (left < DateUtils.DAY_IN_MILLIS) {
                mHandler.postDelayed(mEnded, Math.max(0, left) + 500);
            }
        }
    }

    /** Stops waiting for the end time, for example while the app is in the background. */
    public void stop() {
        mHandler.removeCallbacks(mEnded);
    }

    private void ended() {
        refresh();
        mOnChanged.run();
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
