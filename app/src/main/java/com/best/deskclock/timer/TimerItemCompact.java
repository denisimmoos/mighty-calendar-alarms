// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.timer;


import android.content.Context;
import android.os.SystemClock;
import android.util.AttributeSet;


import com.best.deskclock.data.Timer;
import com.best.deskclock.databinding.TimerItemCompactBinding;


/**
 * This view is a visual representation of a compact {@link Timer}.
 */
public class TimerItemCompact extends BaseTimerItem {

    private TimerItemCompactBinding mBinding;


    /**
     * Formats and displays the text in the timer.
     */
    private TimerTextController mTimerTextController;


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

        initRow(mBinding.timerLabel, mBinding.timerTimeText, mBinding.timerEndTime,
            mBinding.timerAddTimeButton, mBinding.timerControlsContainer, mBinding.timerIndicatorState,
            mBinding.resetOrEditButton, mBinding.playPauseButton);
    }

    /**
     * Dynamically updates the {@code timer} display based on its current state.
     */
    @Override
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
    @Override
    public void bindTimer(Timer timer, boolean animate) {

        // Initialize the timer bar
        mBinding.linearProgressIndicator.animate().cancel();
        mBinding.linearProgressIndicator.setAlpha(1f);

        bindShared(timer, animate);
    }
}
