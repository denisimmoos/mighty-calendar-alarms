/*
 * Copyright (C) 2015 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.timer;


import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.TextPaint;
import android.util.AttributeSet;
import android.util.TypedValue;

import androidx.annotation.Nullable;

import com.best.deskclock.R;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.Timer;
import com.best.deskclock.databinding.TimerItemBinding;
import com.best.deskclock.settings.PreferencesDefaultValues;
import com.best.deskclock.uicomponents.CircleButtonsLayout;
import com.best.deskclock.utils.Utils;
import com.google.android.material.button.MaterialButton;


/**
 * This view is a visual representation of a {@link Timer}.
 */
public class TimerItem extends BaseTimerItem {

    private TimerItemBinding mBinding;

    private boolean mIsDiskStyle;
    private int mTimerId = -1;
    private int mDefaultTextPadding;


    /**
     * Formats and displays the text in the timer.
     */
    private TimerTextController mTimerTextController;
    private float mDefaultTextSize;


    public TimerItem(Context context) {
        this(context, null);
    }

    public TimerItem(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();

        if (isInEditMode()) {
            // Skip logic during Android Studio preview
            return;
        }

        mBinding = TimerItemBinding.bind(this);

        mTimerTextController = new TimerTextController(mBinding.timerTimeText);
        mDefaultTextPadding = mBinding.timerTimeText.getPaddingLeft();
        mDefaultTextSize = mBinding.timerTimeText.getTextSize();
        setOnViewSwitchListener(null);

        if (mBinding.timerDisk != null) {
            mBinding.timerDisk.setOnTimeDragListener(new TimerDiskView.OnTimeDragListener() {
                @Override
                public void onTimeDragging(long millis) {
                    mTimerTextController.setTimeString(millis);
                    fitTextToStyle();
                }

                @Override
                public void onTimeDragged(long millis) {
                    applyDraggedTime(millis);
                }
            });
            // Keep the time text inside the hub of the disk.
            mBinding.circleContainer.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> fitTextToStyle());
        }

        initRow(mBinding.timerLabel, mBinding.timerTimeText, mBinding.timerEndTime,
            mBinding.timerAddTimeButton, mBinding.timerControlsContainer, mBinding.timerIndicatorState,
            mBinding.resetOrEditButton, mBinding.playPauseButton);
    }

    /**
     * Shows the timer as a ring, as a digital countdown only, or as a shrinking disk on a
     * 60-minute face.
     */
    public void setTimerStyle(String style) {
        if (mBinding.timerDisk == null) {
            return;
        }
        final boolean disk = PreferencesDefaultValues.TIMER_STYLE_DISK.equals(style);
        final boolean digital = PreferencesDefaultValues.TIMER_STYLE_DIGITAL.equals(style);
        mIsDiskStyle = disk;
        mBinding.timerDisk.setVisibility(disk ? VISIBLE : GONE);
        updateResetButtonBackground(disk);
        if (mBinding.circularProgressIndicator != null) {
            mBinding.circularProgressIndicator.setVisibility(disk || digital ? INVISIBLE : VISIBLE);
        }
        mBinding.circleContainer.setContentDescription(disk
            ? getContext().getString(R.string.timer_disk_description) : null);
        if (mBinding.timerViewButton != null) {
            mBinding.timerViewButton.setImageResource(disk ? R.drawable.ic_timer_view_disk
                : digital ? R.drawable.ic_timer_view_digital : R.drawable.ic_timer_view_ring);
        }
        updateVibrationRow();
        fitTextToStyle();
    }

    /** The timer card shows the vibration switches below the disk; not in the preview. */
    public void setVibrationRowEnabled(boolean enabled) {
        mVibrationRowEnabled = enabled;
        updateVibrationRow();
    }

    private boolean mVibrationRowEnabled;

    private void updateVibrationRow() {
        if (mBinding.timerDiskVibrationRow == null) {
            return;
        }
        mBinding.timerDiskVibrationRow.bind(mVibrationRowEnabled && mIsDiskStyle ? mTimerId : -1);
    }

    /** The reset/edit button's own background, before the disk style changed it. */
    private ColorStateList mResetButtonTint;

    /**
     * On the 60-minute face the reset/edit button sits inside the face, where the filled sector
     * can lie under it. It gets a round background in the colour of the hub, so it stays visible
     * at any timer position (issue #4). The button next to the circle in the list keeps its look.
     */
    private void updateResetButtonBackground(boolean disk) {
        final MaterialButton button = mBinding.resetOrEditButton;
        if (!(button.getParent() instanceof CircleButtonsLayout)) {
            return;
        }
        if (mResetButtonTint == null) {
            mResetButtonTint = button.getBackgroundTintList();
        }
        if (disk) {
            button.setBackgroundTintList(ColorStateList.valueOf(
                TimerDiskView.hubColor(getContext())));
        } else {
            button.setBackgroundTintList(mResetButtonTint);
        }
    }

    public void setOnViewSwitchListener(@Nullable OnClickListener listener) {
        if (mBinding.timerViewButton != null) {
            mBinding.timerViewButton.setOnClickListener(listener);
            mBinding.timerViewButton.setVisibility(listener == null ? GONE : VISIBLE);
        }
    }

    /** The settings preview shows the disk without a handle. */
    public void setDiskDragEnabled(boolean enabled) {
        if (mBinding.timerDisk != null) {
            mBinding.timerDisk.setDragEnabled(enabled);
        }
    }

    public boolean isDiskStyle() {
        return mIsDiskStyle;
    }

    /**
     * On the disk the time text stays inside the hub: side padding to the hub's width, and a
     * smaller text size when the time (for example 1:00:00) is wider than that.
     */
    private void fitTextToStyle() {
        int padding = mDefaultTextPadding;
        float size = mDefaultTextSize;
        if (mIsDiskStyle && mBinding.timerDisk != null) {
            final int width = mBinding.circleContainer.getWidth();
            final float hub = mBinding.timerDisk.getHubDiameter() * 0.86f;
            if (width > 0 && hub > 0) {
                padding = (int) Math.max(0, (width - hub) / 2f);
                size = fittingTextSize(mBinding.timerTimeText.getText(), hub);
            }
        }
        if (mBinding.timerTimeText.getPaddingLeft() != padding) {
            mBinding.timerTimeText.setPadding(padding, 0, padding, 0);
        }
        if (Math.abs(mBinding.timerTimeText.getTextSize() - size) > 0.5f) {
            mBinding.timerTimeText.setTextSize(TypedValue.COMPLEX_UNIT_PX, size);
        }
    }

    /**
     * The default text size, or smaller so that {@code text} fits in {@code width}. Every digit is
     * measured as the widest one, so the size doesn't change from second to second.
     */
    float fittingTextSize(CharSequence text, float width) {
        if (text == null || text.length() == 0 || width <= 0) {
            return mDefaultTextSize;
        }
        // Called every second while a timer runs: measure only when the shape of the text changes.
        final String shape = text.toString().replaceAll("[0-9]", "0");
        final Typeface typeface = mBinding.timerTimeText.getTypeface();
        if (!shape.equals(mFitShape) || width != mFitWidth || typeface != mFitTypeface) {
            mFitPaint.set(mBinding.timerTimeText.getPaint());
            mFitPaint.setTextSize(mDefaultTextSize);
            final float needed = mFitPaint.measureText(shape);
            mFitSize = needed <= width ? mDefaultTextSize : mDefaultTextSize * width / needed;
            mFitShape = shape;
            mFitWidth = width;
            mFitTypeface = typeface;
        }
        return mFitSize;
    }

    private final TextPaint mFitPaint = new TextPaint();
    private String mFitShape;
    private float mFitWidth;
    private Typeface mFitTypeface;
    private float mFitSize;

    private void applyDraggedTime(long millis) {
        final DataModel model = DataModel.getDataModel();
        final Timer timer = model.getTimer(mTimerId);
        if (timer == null) {
            return;
        }
        if (timer.isReset()) {
            final String oldDefaultLabel = Utils.buildDefaultTimerLabel(getContext(), timer.getLength());
            final boolean updateLabel = oldDefaultLabel.equals(timer.getLabel());
            model.setTimerRemainingTimeTo(timer, millis);
            if (updateLabel) {
                final Timer updated = model.getTimer(mTimerId);
                model.setTimerLabel(updated != null ? updated : timer,
                    Utils.buildDefaultTimerLabel(getContext(), millis));
            }
        } else {
            model.setTimerRemainingTimeTo(timer, millis);
        }
    }

    /**
     * Dynamically updates the {@code timer} display based on its current state.
     */
    @Override
    void updateTimeDisplay(Timer timer, boolean animateProgress) {
        final boolean blinkOff = SystemClock.elapsedRealtime() % 1000 < 500;

        final boolean dragging = mBinding.timerDisk != null && mBinding.timerDisk.isDragging();
        if (!dragging) {
            mTimerTextController.setTimeString(timer.getRemainingTime());
            fitTextToStyle();
        }

        if (mIsDiskStyle && mBinding.timerDisk != null) {
            final boolean isBlinking = timer.isExpired() || timer.isMissed();
            final float targetAlpha = isBlinking && blinkOff ? 0.35f : 1f;
            if (mBinding.timerDisk.getAlpha() != targetAlpha) {
                mBinding.timerDisk.animate().alpha(targetAlpha).setDuration(300).start();
            }
            mBinding.timerDisk.setRemainingTime(timer.getRemainingTime());
        } else if (mBinding.circularProgressIndicator != null) {
            final boolean isBlinking = timer.isExpired() || timer.isMissed();
            final float targetAlpha = isBlinking
                ? (blinkOff ? 0f : 1f)
                : 1f;

            // Apply circle blinking
            if (mBinding.circularProgressIndicator.getAlpha() != targetAlpha) {
                mBinding.circularProgressIndicator.animate()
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

                    if (mBinding.circularProgressIndicator.getProgress() != progress) {
                        mBinding.circularProgressIndicator.setProgress(progress, animateProgress);
                    }
                } else {
                    if (mBinding.circularProgressIndicator.getProgress() != 0) {
                        mBinding.circularProgressIndicator.setProgress(0, animateProgress);
                    }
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
        if (mTimerId != timer.getId()) {
            mTimerId = timer.getId();
            updateVibrationRow();
        }


        // Initialize the circle
        if (mBinding.circularProgressIndicator != null) {
            mBinding.circularProgressIndicator.animate().cancel();
            mBinding.circularProgressIndicator.setAlpha(1f);
        }

        bindShared(timer, animate);
    }
}
