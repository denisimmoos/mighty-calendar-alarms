/*
 * Copyright (C) 2015 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.settings;

import static android.view.View.GONE;
import static android.view.View.VISIBLE;
import static androidx.core.util.TypedValueCompat.dpToPx;
import static com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences;

import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.os.Bundle;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.core.graphics.Insets;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.best.deskclock.R;
import com.best.deskclock.base.BaseActivity;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.data.Timer;
import com.best.deskclock.databinding.ExpiredTimersActivityBinding;
import com.best.deskclock.timer.BaseTimerItem;
import com.best.deskclock.timer.ExpiredTimerLook;
import com.best.deskclock.timer.TimerItem;
import com.best.deskclock.utils.AlarmUtils;
import com.best.deskclock.utils.InsetsUtils;
import com.best.deskclock.utils.ScreenTransitions;
import com.best.deskclock.utils.ThemeUtils;


public class TimerDisplayPreviewActivity extends BaseActivity {

    private ExpiredTimersActivityBinding mBinding;

    private SharedPreferences mPrefs;
    private ExpiredTimerLook mLook;
    private DisplayMetrics mDisplayMetrics;
    private boolean mIsPortrait;
    private boolean mIsTablet;
    private int mMargin10;

    /**
     * The scene root for transitions when expired timers are added/removed from this container.
     */
    private ViewGroup mExpiredTimersScrollView;

    private boolean mIsFadeTransitionsEnabled;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        mBinding = ExpiredTimersActivityBinding.inflate(getLayoutInflater());

        mPrefs = getDefaultSharedPreferences(this);
        mLook = new ExpiredTimerLook(mPrefs);
        mDisplayMetrics = getResources().getDisplayMetrics();
        mIsPortrait = ThemeUtils.isPortrait();
        mIsTablet = ThemeUtils.isTablet();
        mMargin10 = (int) dpToPx(10, mDisplayMetrics);

        // To manually manage insets
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);

        // Honor rotation on tablets; fix the orientation on phones.
        if (mIsPortrait) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_NOSENSOR);
        }

        setContentView(mBinding.getRoot());


        mIsFadeTransitionsEnabled = SettingsDAO.isFadeTransitionsEnabled(mPrefs);

        if (mBinding.expiredTimersScrollVertical != null) {
            mExpiredTimersScrollView = mBinding.expiredTimersScrollVertical;
        } else {
            mExpiredTimersScrollView = mBinding.expiredTimersScrollHorizontal;
        }

        ExpiredTimerLook.showBackground(this, mPrefs, mBinding);

        // Creating a dummy timer
        Timer fakeTimer = new Timer(-1, Timer.State.EXPIRED, 60_000L, 60_000L, System.currentTimeMillis(),
            System.currentTimeMillis(), 0L, "Timer preview", "60", false);

        // Add dummy timer to view
        addTimer(fakeTimer);

        AlarmUtils.hideSystemBarsOfTriggeredAlarms(getWindow(), getWindow().getDecorView());

        applyWindowInsets();

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                finishActivity();
            }
        });
    }

    @Override
    protected void onDestroy() {
        mLook = null;

        mBinding = null;

        super.onDestroy();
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
     * Create and add a new view that corresponds with the given {@code timer}.
     */
    private void addTimer(Timer timer) {
        final int timerId = timer.getId();
        final BaseTimerItem view = mLook.inflateRow(getLayoutInflater(), mBinding.expiredTimersList, mPrefs);
        if (view instanceof TimerItem normalRow) {
            normalRow.setDiskDragEnabled(false);
        }
        view.bindTimer(timer, false);
        // The preview never ticks: bindTimer may start the expired blink in its "off" half,
        // which would leave the ring and the time hidden for good. Show them fully, as before #95.
        for (int id : new int[] {R.id.circular_progress_indicator, R.id.linear_progress_indicator,
            R.id.timer_time_text}) {
            final View v = view.findViewById(id);
            if (v != null) {
                v.animate().cancel();
                v.setAlpha(1f);
            }
        }
        final TextView labelView = view.findViewById(R.id.timer_label);
        final View deleteButton = view.findViewById(R.id.delete_timer_button);
        final View resetButton = view.findViewById(R.id.reset_or_edit_button);
        final View stopButton = view.findViewById(R.id.play_pause_button);

        // Store the timer id as a tag on the view so it can be located on delete.
        view.setId(timerId);

        mBinding.expiredTimersList.addView(view);

        // Hide the label hint for expired timers.
        labelView.setVisibility(VISIBLE);

        // Add logic to hide the "Delete" and "Reset" buttons
        deleteButton.setVisibility(GONE);
        resetButton.setVisibility(GONE);

        // Add logic to the "Stop" button
        stopButton.setOnClickListener(v -> finishActivity());

        // If the first timer was just added, center it.
        centerFirstTimer();

        setTimerBackground();
    }

    private void centerFirstTimer() {
        final FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) mBinding.expiredTimersList.getLayoutParams();
        lp.gravity = Gravity.CENTER;
        mBinding.expiredTimersList.requestLayout();
    }

    private void setTimerBackground() {
        View child = mBinding.expiredTimersList.getChildAt(0);

        child.setBackground(ThemeUtils.cardBackground(this));

        final boolean isTabletOrPortrait = mIsTablet || mIsPortrait;

        if (isTabletOrPortrait && child.getLayoutParams() instanceof ViewGroup.MarginLayoutParams layoutParams) {
            layoutParams.leftMargin = mMargin10;
            layoutParams.rightMargin = mMargin10;

            child.setLayoutParams(layoutParams);
        }
    }

    private void finishActivity() {
        finish();
        ScreenTransitions.close(this, mIsFadeTransitionsEnabled);
    }
}
