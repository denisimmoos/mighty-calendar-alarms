// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.annotation.SuppressLint;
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
import java.util.function.Consumer;

/**
 * The black and white "All" and "Mute" switches in the toolbar of the Calendar tab, after sync
 * and settings, "Mute" below "All".
 * <p>
 * "All" on = the alarms ring; a tap turns all alarms off until it is switched on again. "Mute" on
 * = all alarms show without sound; a tap mutes them until it is switched off again. A long press
 * on either picks an end with the same sheet as everywhere. They are the same states as Settings >
 * Quiet time > Global off and Global mute, so they need no setting of their own. Profiles keep
 * their own switches.
 */
public final class CalendarAllSwitch {

    private final FragmentActivity mActivity;
    /** Runs after every change, so the Calendar tab updates its red line. */
    private final Runnable mOnChanged;
    @Nullable
    private MaterialSwitch mSwitch;
    @Nullable
    private MaterialSwitch mMuteSwitch;
    @Nullable
    private CalendarPauseSheet mSheet;
    /** Flips a switch back on screen when the end time of Global off or mute comes while the app is open. */
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final Runnable mEnded = this::ended;

    public CalendarAllSwitch(@NonNull FragmentActivity activity, @NonNull Runnable onChanged) {
        mActivity = activity;
        mOnChanged = onChanged;
    }

    /** Puts the switches into the toolbar item. An action view has no parent yet, like the sync button. */
    @SuppressLint("InflateParams")
    public void attach(@NonNull MenuItem item, @NonNull LayoutInflater inflater) {
        final View view = inflater.inflate(R.layout.calendar_all_switch_action, null, false);
        bind(view);
        item.setActionView(view);
    }

    private void bind(@NonNull View view) {
        mSwitch = view.findViewById(R.id.all_alarms_switch);
        mMuteSwitch = view.findViewById(R.id.mute_alarms_switch);
        mSwitch.setOnLongClickListener(v -> showSheet(v, false));
        mMuteSwitch.setOnLongClickListener(v -> showSheet(v, true));
        refresh();
    }

    private boolean showSheet(@NonNull View v, boolean mute) {
        v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        mSheet = CalendarPauseSheet.showGlobal(mActivity, mActivity.getSupportFragmentManager(), mute,
            this::changed);
        return true;
    }

    /** Shows what is saved: "All" off while Global off is on, "Mute" on while Global mute is on. */
    public void refresh() {
        mHandler.removeCallbacks(mEnded);
        if (mSwitch == null || mMuteSwitch == null) {
            return;
        }
        final boolean off = GlobalMuteController.isOffActive(mActivity);
        show(mSwitch, !off, this::setOn);
        final boolean muted = GlobalMuteController.isActive(mActivity);
        show(mMuteSwitch, muted, this::setMuted);

        long nextEnd = Long.MAX_VALUE;
        if (off) {
            nextEnd = GlobalMuteController.getOffEndTime(mActivity);
        }
        if (muted) {
            nextEnd = Math.min(nextEnd, GlobalMuteController.getEndTime(mActivity));
        }
        final long left = nextEnd - System.currentTimeMillis();
        if (nextEnd != Long.MAX_VALUE && left < DateUtils.DAY_IN_MILLIS) {
            mHandler.postDelayed(mEnded, Math.max(0, left) + 500);
        }
    }

    /** Shows the saved state without running the tap action, then listens for taps again. */
    private static void show(@NonNull MaterialSwitch view, boolean checked,
            @NonNull Consumer<Boolean> onTap) {
        view.setOnCheckedChangeListener(null);
        view.setChecked(checked);
        view.setOnCheckedChangeListener((button, isChecked) -> onTap.accept(isChecked));
    }

    /** Stops waiting for the end time, for example while the app is in the background. */
    public void stop() {
        mHandler.removeCallbacks(mEnded);
    }

    private void ended() {
        refresh();
        mOnChanged.run();
    }

    /** "All" on = alarms ring, so it is the opposite of Global off. */
    private void setOn(boolean on) {
        GlobalMuteController.setOff(mActivity, !on);
        changed();
    }

    private void setMuted(boolean muted) {
        GlobalMuteController.setMuted(mActivity, muted);
        changed();
    }

    /** Plans the wake-up at the end of Global off or mute and updates the widgets and the tab. */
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
