/*
 * Copyright (C) 2015 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.timer;

import static android.view.View.GONE;
import static android.view.View.VISIBLE;
import static androidx.core.util.TypedValueCompat.dpToPx;
import static com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.Insets;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.transition.TransitionManager;

import com.best.deskclock.R;
import com.best.deskclock.base.BaseActivity;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.data.Timer;
import com.best.deskclock.data.TimerListener;
import com.best.deskclock.databinding.ExpiredTimersActivityBinding;
import com.best.deskclock.utils.AlarmUtils;
import com.best.deskclock.utils.InsetsUtils;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.SdkUtils;
import com.best.deskclock.utils.ThemeUtils;

import java.util.List;

/**
 * This activity is designed to be shown over the lock screen. As such, it displays the expired
 * timers and a single button to reset them all. Each expired timer can also be reset to one minute
 * with a button in the user interface. All other timer operations are disabled in this activity.
 */
public class ExpiredTimersActivity extends BaseActivity {

    private static final long POWER_BUTTON_ACTIVATION_DELAY = 1500;

    private ExpiredTimersActivityBinding mBinding;
    private SharedPreferences mPrefs;
    private ExpiredTimerLook mLook;
    private DisplayMetrics mDisplayMetrics;
    private boolean mIsPortrait;
    private boolean mIsTablet;
    private int mMargin10;
    private int mMargin2;
    private long mActivityStartTime;

    /**
     * Scheduled to update the timers while at least one is expired.
     */
    private final Runnable mTimeUpdateRunnable = new TimeUpdateRunnable();

    /**
     * Updates the timers displayed in this activity as the backing data changes.
     */
    private final TimerListener mTimerChangeWatcher = new TimerChangeWatcher();

    /**
     * The scene root for transitions when expired timers are added/removed from this container.
     */
    private ViewGroup mExpiredTimersScrollView;

    private boolean mPowerBtnReceiverRegistered;

    private final BroadcastReceiver PowerBtnReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent != null && intent.getAction() != null) {
                if (intent.getAction().equals(Intent.ACTION_SCREEN_OFF)) {
                    // Ignore immediate screen-off events to prevent the proximity sensor from instantly dismissing
                    // the timer if the device wakes up in a pocket or face down.
                    if (SystemClock.elapsedRealtime() - mActivityStartTime < POWER_BUTTON_ACTIVATION_DELAY) {
                        LogUtils.v("Ignored ACTION_SCREEN_OFF due to grace period.");
                        return;
                    }

                    if (SettingsDAO.isExpiredTimerResetWithPowerButton(mPrefs)) {
                        DataModel.getDataModel().resetOrDeleteExpiredTimers(R.string.label_hardware_button);
                    }
                }
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        mActivityStartTime = SystemClock.elapsedRealtime();

        mBinding = ExpiredTimersActivityBinding.inflate(getLayoutInflater());

        mPrefs = getDefaultSharedPreferences(this);
        mLook = new ExpiredTimerLook(mPrefs);
        mDisplayMetrics = getResources().getDisplayMetrics();
        mIsPortrait = ThemeUtils.isPortrait();
        mIsTablet = ThemeUtils.isTablet();
        mMargin10 = (int) dpToPx(10, mDisplayMetrics);
        mMargin2 = (int) dpToPx(2, mDisplayMetrics);

        // To manually manage insets
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);

        final List<Timer> expiredTimers = getExpiredTimers();

        // If no expired timers, finish
        if (expiredTimers.isEmpty()) {
            LogUtils.i("No expired timers, skipping display.");
            finish();
            return;
        }

        // Register Power button (screen off) intent receiver, only once the screen is shown; it is
        // unregistered in onDestroy (issue #63).
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        if (SdkUtils.isAtLeastAndroid13()) {
            registerReceiver(PowerBtnReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(PowerBtnReceiver, filter);
        }
        mPowerBtnReceiverRegistered = true;

        AlarmUtils.showOverLockScreen(this);

        // Honor rotation on tablets; fix the orientation on phones.
        if (mIsPortrait) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_NOSENSOR);
        }

        setContentView(mBinding.getRoot());


        if (mBinding.expiredTimersScrollVertical != null) {
            mExpiredTimersScrollView = mBinding.expiredTimersScrollVertical;
        } else {
            mExpiredTimersScrollView = mBinding.expiredTimersScrollHorizontal;
        }

        ExpiredTimerLook.showBackground(this, mPrefs, mBinding);

        // Create views for each of the expired timers.
        for (Timer timer : expiredTimers) {
            addTimer(timer);
        }

        AlarmUtils.hideSystemBarsOfTriggeredAlarms(getWindow(), getWindow().getDecorView());

        applyWindowInsets();

        // Update views in response to timer data changes.
        DataModel.getDataModel().addTimerListener(mTimerChangeWatcher);
    }

    @Override
    protected void onResume() {
        super.onResume();
        startUpdatingTime();
    }

    @Override
    protected void onPause() {
        super.onPause();
        stopUpdatingTime();
    }

    @Override
    public void onDestroy() {
        DataModel.getDataModel().removeTimerListener(mTimerChangeWatcher);
        if (mPowerBtnReceiverRegistered) {
            unregisterReceiver(PowerBtnReceiver);
            mPowerBtnReceiverRegistered = false;
        }

        mLook = null;

        mExpiredTimersScrollView = null;

        mBinding = null;

        super.onDestroy();
    }

    @Override
    public boolean dispatchKeyEvent(@NonNull KeyEvent event) {
        switch (event.getKeyCode()) {
            case KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE,
                 KeyEvent.KEYCODE_CAMERA, KeyEvent.KEYCODE_FOCUS, KeyEvent.KEYCODE_HEADSETHOOK -> {
                if (event.getAction() == KeyEvent.ACTION_UP) {
                    final boolean isExpiredTimerResetWithVolumeButtons = SettingsDAO.isExpiredTimerResetWithVolumeButtons(mPrefs);
                    if (isExpiredTimerResetWithVolumeButtons) {
                        DataModel.getDataModel().resetOrDeleteExpiredTimers(R.string.label_hardware_button);
                    }
                }
                return true;
            }
        }

        return super.dispatchKeyEvent(event);
    }

    /**
     * This method adjusts the space occupied by system elements (such as the status bar,
     * navigation bar or screen notch) and adjust the display of the application interface
     * accordingly.
     */
    private void applyWindowInsets() {
        InsetsUtils.doOnApplyWindowInsets(mExpiredTimersScrollView, (v, insets) -> {
            // Get the system bar and notch insets
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());

            v.setPadding(bars.left, bars.top, bars.right, 0);
        });
    }


    /**
     * Post the first runnable to update times within the UI. It will reschedule itself as needed.
     */
    private void startUpdatingTime() {
        // Ensure only one copy of the runnable is ever scheduled by first stopping updates.
        stopUpdatingTime();
        mBinding.expiredTimersList.post(mTimeUpdateRunnable);
    }

    /**
     * Remove the runnable that updates times within the UI.
     */
    private void stopUpdatingTime() {
        mBinding.expiredTimersList.removeCallbacks(mTimeUpdateRunnable);
    }

    /**
     * Create and add a new view that corresponds with the given {@code timer}.
     */
    private void addTimer(Timer timer) {
        TransitionManager.beginDelayedTransition(mExpiredTimersScrollView);

        final int timerId = timer.getId();
        final BaseTimerItem view = mLook.inflateRow(getLayoutInflater(), mBinding.expiredTimersList, mPrefs);
        view.bindTimer(timer, false);
        final TextView labelView = view.findViewById(R.id.timer_label);
        final View addTimeButton = view.findViewById(R.id.timer_add_time_button);
        final View deleteButton = view.findViewById(R.id.delete_timer_button);
        final View resetButton = view.findViewById(R.id.reset_or_edit_button);
        final View stopButton = view.findViewById(R.id.play_pause_button);

        // Store the timer id as a tag on the view so it can be located on delete.
        view.setId(timerId);

        mBinding.expiredTimersList.addView(view);

        // Hide the label hint for expired timers.
        labelView.setVisibility(TextUtils.isEmpty(timer.getLabel()) ? GONE : VISIBLE);

        // Add logic to the "Add Minute Or Hour" button.
        addTimeButton.setOnClickListener(v -> {
            final Timer timer1 = DataModel.getDataModel().getTimer(timerId);
            DataModel.getDataModel().addCustomTimeToTimer(timer1);
        });

        // Add logic to hide the "Delete" and "Reset" buttons
        deleteButton.setVisibility(GONE);
        resetButton.setVisibility(GONE);

        // Add logic to the "Stop" button
        stopButton.setOnClickListener(v -> {
            final Timer timer1 = DataModel.getDataModel().getTimer(timerId);
            DataModel.getDataModel().resetOrDeleteExpiredTimers(R.string.label_deskclock);
            removeTimer(timer1);
        });

        // If the first timer was just added, center it.
        final List<Timer> expiredTimers = getExpiredTimers();
        if (expiredTimers.size() == 1) {
            centerFirstTimer();
        } else if (expiredTimers.size() == 2) {
            uncenterFirstTimer();
        }

        updateAllTimerBackgrounds();
    }

    /**
     * Remove an existing view that corresponds with the given {@code timer}.
     */
    private void removeTimer(Timer timer) {
        TransitionManager.beginDelayedTransition(mExpiredTimersScrollView);

        final int timerId = timer.getId();
        final int count = mBinding.expiredTimersList.getChildCount();
        for (int i = 0; i < count; ++i) {
            final View timerView = mBinding.expiredTimersList.getChildAt(i);
            if (timerView.getId() == timerId) {
                mBinding.expiredTimersList.removeView(timerView);
                break;
            }
        }

        // If the second last timer was just removed, center the last timer.
        final List<Timer> expiredTimers = getExpiredTimers();
        if (expiredTimers.isEmpty()) {
            finish();
        } else if (expiredTimers.size() == 1) {
            centerFirstTimer();
        }

        updateAllTimerBackgrounds();
    }

    /**
     * Center the single timer.
     */
    private void centerFirstTimer() {
        final FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) mBinding.expiredTimersList.getLayoutParams();
        lp.gravity = Gravity.CENTER;
        mBinding.expiredTimersList.requestLayout();
    }

    /**
     * Display the multiple timers as a scrollable list.
     */
    private void uncenterFirstTimer() {
        final FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) mBinding.expiredTimersList.getLayoutParams();
        lp.gravity = Gravity.NO_GRAVITY;
        mBinding.expiredTimersList.requestLayout();
    }

    private void updateAllTimerBackgrounds() {
        final int totalCount = mBinding.expiredTimersList.getChildCount();

        if (totalCount == 0) {
            return;
        }

        final boolean isPhoneInLandscapeMode = !mIsTablet && !mIsPortrait;
        final boolean isTabletOrPortrait = mIsTablet || mIsPortrait;

        for (int i = 0; i < totalCount; i++) {
            View child = mBinding.expiredTimersList.getChildAt(i);
            child.setBackground(isPhoneInLandscapeMode
                ? ThemeUtils.expressiveCardBackgroundForLandscape(this, i, totalCount)
                : ThemeUtils.expressiveCardBackground(this, i, totalCount));

            if (child.getLayoutParams() instanceof ViewGroup.MarginLayoutParams layoutParams) {
                if (isTabletOrPortrait) {
                    layoutParams.leftMargin = mMargin10;
                    layoutParams.rightMargin = mMargin10;
                    layoutParams.topMargin = (i > 0) ? mMargin2 : 0;
                } else {
                    layoutParams.leftMargin = (i > 0) ? mMargin2 : 0;
                    layoutParams.rightMargin = 0;
                    layoutParams.topMargin = 0;
                }

                layoutParams.bottomMargin = 0;

                child.setLayoutParams(layoutParams);
            }
        }
    }

    private List<Timer> getExpiredTimers() {
        return DataModel.getDataModel().getExpiredTimers();
    }

    /**
     * Periodically refreshes the state of each timer.
     */
    private class TimeUpdateRunnable implements Runnable {
        @Override
        public void run() {
            final int count = mBinding.expiredTimersList.getChildCount();

            for (int i = 0; i < count; ++i) {
                final View child = mBinding.expiredTimersList.getChildAt(i);

                final int timerId = child.getId();
                final Timer timer = DataModel.getDataModel().getTimer(timerId);
                if (timer == null) {
                    continue;
                }

                if (child instanceof TimerItem) {
                    ((TimerItem) child).updateTimeDisplay(timer, false);
                } else if (child instanceof TimerItemCompact) {
                    ((TimerItemCompact) child).updateTimeDisplay(timer, false);
                }
            }

            // Try to maintain a consistent period of time between redraws.
            mBinding.expiredTimersList.postDelayed(this, 500);
        }
    }

    /**
     * Adds and removes expired timers from this activity based on their state changes.
     */
    private class TimerChangeWatcher implements TimerListener {
        @Override
        public void timerAdded(Timer timer) {
            if (timer.isExpired()) {
                addTimer(timer);
            }
        }

        @Override
        public void timerUpdated(Timer before, Timer after) {
            if (!before.isExpired() && after.isExpired()) {
                addTimer(after);
            } else if (before.isExpired() && !after.isExpired()) {
                removeTimer(before);
            }
        }

        @Override
        public void timerRemoved(Timer timer) {
            if (timer.isExpired()) {
                removeTimer(timer);
            }
        }
    }
}
