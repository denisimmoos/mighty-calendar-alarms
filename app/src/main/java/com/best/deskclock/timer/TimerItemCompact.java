// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.timer;

import static android.R.attr.state_activated;
import static android.R.attr.state_pressed;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.content.res.AppCompatResources;

import com.best.deskclock.R;
import com.best.deskclock.data.Timer;
import com.best.deskclock.databinding.TimerItemCompactBinding;
import com.best.deskclock.utils.ThemeUtils;
import com.google.android.material.color.MaterialColors;

import java.util.Locale;

/**
 * This view is a visual representation of a compact {@link Timer}.
 */
public class TimerItemCompact extends BaseTimerItem {

    private TimerItemCompactBinding mBinding;

    private Drawable mIconPlay;
    private Drawable mIconPause;
    private Drawable mIconStop;
    private Drawable mIconEdit;
    private Drawable mIconReset;

    private String mLastButtonTimeRaw;
    private String mCachedAddButtonText;
    private String mCachedAddButtonContentDesc;
    private String mLastLabel = null;

    /**
     * Formats and displays the text in the timer.
     */
    private TimerTextController mTimerTextController;

    /**
     * The last state of the timer that was rendered; used to avoid expensive operations.
     */
    private Timer.State mLastState;

    public TimerItemCompact(Context context) {
        this(context, null);
    }

    public TimerItemCompact(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();

        if (isInEditMode()) {
            // Skip logic during Android Studio preview
            return;
        }

        mBinding = TimerItemCompactBinding.bind(this);

        mTimerTextController = new TimerTextController(mBinding.timerTimeText);

        final Drawable drawable = ThemeUtils.circleDrawable();
        mBinding.timerIndicatorState.setBackground(drawable);
        mGradientDrawable = (GradientDrawable) mBinding.timerIndicatorState.getBackground();

        mIconPlay = AppCompatResources.getDrawable(getContext(), R.drawable.ic_fab_play);
        mIconPause = AppCompatResources.getDrawable(getContext(), R.drawable.ic_fab_pause);
        mIconStop = AppCompatResources.getDrawable(getContext(), R.drawable.ic_fab_stop);
        mIconEdit = AppCompatResources.getDrawable(getContext(), R.drawable.ic_edit);
        mIconReset = AppCompatResources.getDrawable(getContext(), R.drawable.ic_reset);

        final int colorAccent = MaterialColors.getColor(getContext(), androidx.appcompat.R.attr.colorPrimary, Color.BLACK);
        final int textColorPrimary = mBinding.timerTimeText.getCurrentTextColor();
        final ColorStateList timeTextColor = new ColorStateList(
            new int[][]{{-state_activated, -state_pressed}, {}},
            new int[]{textColorPrimary, colorAccent});
        mBinding.timerTimeText.setTextColor(timeTextColor);
    }

    /**
     * Dynamically updates the {@code timer} display based on its current state.
     */
    void updateTimeDisplay(Timer timer, boolean animateProgress) {
        final boolean blinkOff = SystemClock.elapsedRealtime() % 1000 < 500;

        mTimerTextController.setTimeString(timer.getRemainingTime());

        final boolean isBlinking = timer.isExpired() || timer.isMissed();
        final float targetAlpha = isBlinking
            ? (blinkOff ? 0f : 1f)
            : 1f;

        // Apply circle blinking
        if (mBinding.linearProgressIndicator.getAlpha() != targetAlpha) {
            mBinding.linearProgressIndicator.animate()
                .alpha(targetAlpha)
                .setDuration(300)
                .start();
        }

        // Update circle only if visible
        if (!isBlinking || !blinkOff) {
            long totalLength = timer.getTotalLength();

            if (totalLength > 0) {
                int progress = (int) ((timer.getRemainingTime() * 1000) / totalLength);

                progress = Math.max(0, Math.min(1000, progress));

                if (mBinding.linearProgressIndicator.getProgress() != progress) {
                    mBinding.linearProgressIndicator.setProgress(progress, animateProgress);
                }
            } else {
                if (mBinding.linearProgressIndicator.getProgress() != 0) {
                    mBinding.linearProgressIndicator.setProgress(0, animateProgress);
                }
            }
        }

        final float textTargetAlpha = (!timer.isPaused() || !blinkOff || mBinding.timerTimeText.isPressed()) ? 1f : 0f;
        if (mBinding.timerTimeText.getAlpha() != textTargetAlpha) {
            mBinding.timerTimeText.animate()
                .alpha(textTargetAlpha)
                .setDuration(200)
                .start();
        }
    }

    /**
     * Initializes the {@code timer} static visual elements when binding to a ViewHolder.
     */
    public void bindTimer(Timer timer, boolean animate) {
        // Initialize the label
        final String label = timer.getLabel();

        if (!label.equals(mLastLabel)) {
            mLastLabel = label;

            if (label.isEmpty()) {
                mBinding.timerLabel.setText(null);
                mBinding.timerLabel.setTypeface(mRegularTypeface);
            } else {
                mBinding.timerLabel.setText(label);
                mBinding.timerLabel.setTypeface(mBoldTypeface);
                mBinding.timerLabel.setAlpha(1f);
            }
        }

        // Initialize the timer bar
        mBinding.linearProgressIndicator.animate().cancel();
        mBinding.linearProgressIndicator.setAlpha(1f);

        // Initialize the alpha value of the time text color
        mBinding.timerTimeText.animate().cancel();
        mBinding.timerTimeText.setAlpha(1f);

        // Initialize the time value to add to timer in the "Add time" button
        String buttonTime = timer.getButtonTime();

        if (!buttonTime.equals(mLastButtonTimeRaw)) {
            mLastButtonTimeRaw = buttonTime;

            long totalSeconds = Long.parseLong(buttonTime);
            long buttonTimeMinutes = (totalSeconds) / 60;
            long buttonTimeSeconds = totalSeconds % 60;

            String buttonTimeFormatted = String.format(
                Locale.getDefault(),
                buttonTimeMinutes < 10 ? "%d:%02d" : "%02d:%02d",
                buttonTimeMinutes,
                buttonTimeSeconds);

            mCachedAddButtonText = getContext().getString(R.string.timer_add_custom_time, buttonTimeFormatted);

            mCachedAddButtonContentDesc = buttonTimeSeconds == 0
                ? getContext().getString(R.string.timer_add_custom_time_description, String.valueOf(buttonTimeMinutes))
                : getContext().getString(R.string.timer_add_custom_time_with_seconds_description,
                String.valueOf(buttonTimeMinutes),
                String.valueOf(buttonTimeSeconds));
        }

        mBinding.timerAddTimeButton.setText(mCachedAddButtonText);
        mBinding.timerAddTimeButton.setContentDescription(mCachedAddButtonContentDesc);

        if (timer.getState() != mLastState) {
            mBinding.resetOrEditButton.setVisibility(VISIBLE);

            mLastState = timer.getState();

            switch (mLastState) {
                case RESET -> {
                    mBinding.resetOrEditButton.setIcon(mIconEdit);
                    mBinding.playPauseButton.setIcon(mIconPlay);
                }

                case PAUSED -> {
                    mBinding.resetOrEditButton.setIcon(mIconReset);
                    mBinding.playPauseButton.setIcon(mIconPlay);
                }

                case RUNNING -> {
                    mBinding.resetOrEditButton.setIcon(mIconReset);
                    mBinding.playPauseButton.setIcon(mIconPause);
                }

                case EXPIRED, MISSED -> {
                    mBinding.resetOrEditButton.setVisibility(INVISIBLE);
                    mBinding.playPauseButton.setIcon(mIconStop);
                }
            }
        }

        updateIndicator(timer.getState());

        updateEndTimeDisplay(timer);

        updateTimeDisplay(timer, animate);
    }

    @NonNull
    @Override
    TextView addTimeButton() {
        return mBinding.timerAddTimeButton;
    }

    @NonNull
    @Override
    TextView endTimeView() {
        return mBinding.timerEndTime;
    }

    @NonNull
    @Override
    TextView timeText() {
        return mBinding.timerTimeText;
    }

    @NonNull
    @Override
    View controlsContainer() {
        return mBinding.timerControlsContainer;
    }

    @NonNull
    @Override
    View indicatorView() {
        return mBinding.timerIndicatorState;
    }
}
