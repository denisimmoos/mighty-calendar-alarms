/*
 * Copyright (C) 2015 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.timer;

import static android.R.attr.state_activated;
import static android.R.attr.state_pressed;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.text.format.DateUtils;
import android.util.AttributeSet;

import androidx.appcompat.content.res.AppCompatResources;
import androidx.constraintlayout.widget.ConstraintLayout;

import com.best.deskclock.R;
import com.best.deskclock.data.Timer;
import com.best.deskclock.databinding.TimerItemBinding;
import com.best.deskclock.utils.FormattedTextUtils;
import com.best.deskclock.utils.SdkUtils;
import com.best.deskclock.utils.ThemeUtils;
import com.google.android.material.color.MaterialColors;

import java.util.Locale;

/**
 * This view is a visual representation of a {@link Timer}.
 */
public class TimerItem extends ConstraintLayout {

    private TimerItemBinding mBinding;

    Typeface mRegularTypeface;
    Typeface mBoldTypeface;

    private CharSequence mTimerEndTimeFormatPattern;

    private boolean mIsTimerEndTimeDisplayed;
    private boolean mIsIndicatorStateDisplayed;
    private boolean mIsDiskStyle;
    private int mTimerId = -1;
    private int mDefaultTextPadding;

    private Drawable mIconPlay;
    private Drawable mIconPause;
    private Drawable mIconStop;
    private Drawable mIconEdit;
    private Drawable mIconReset;

    private int mColorPaused;
    private int mColorRunning;
    private int mColorExpired;
    private int mColorMissed;

    private String mLastButtonTimeRaw;
    private String mCachedAddButtonText;
    private String mCachedAddButtonContentDesc;
    private String mLastLabel = null;

    /**
     * Formats and displays the text in the timer.
     */
    private TimerTextController mTimerTextController;
    private float mDefaultTextSize;

    /**
     * Drawable used to style the timer state indicator as a circle with dynamic fill.
     */
    private GradientDrawable mGradientDrawable;

    /**
     * The last state of the timer that was rendered; used to avoid expensive operations.
     */
    private Timer.State mLastState;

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

    public void setGeneralFonts(Typeface regular, Typeface bold) {
        mRegularTypeface = regular;
        mBoldTypeface = bold;

        mBinding.timerAddTimeButton.setTypeface(bold);

        mBinding.timerEndTime.setTypeface(regular, Typeface.ITALIC);
    }

    public void setTimerTimeFont(Typeface timerTime) {
        mBinding.timerTimeText.setTypeface(timerTime);
    }

    public void setTimerEndTimeFormatPattern(CharSequence formatPattern) {
        mTimerEndTimeFormatPattern = formatPattern;
    }

    public void displayTimerEndTime(boolean isTimerEndTimeDisplayed) {
        mIsTimerEndTimeDisplayed = isTimerEndTimeDisplayed;
    }

    public void setButtonPosition(boolean areTimerButtonPositionsInverted) {
        if (areTimerButtonPositionsInverted) {
            mBinding.timerControlsContainer.setLayoutDirection(ThemeUtils.isRTL(getContext())
                ? LAYOUT_DIRECTION_LTR
                : LAYOUT_DIRECTION_RTL
            );
        } else {
            mBinding.timerControlsContainer.setLayoutDirection(LAYOUT_DIRECTION_LOCALE);
        }
    }

    public void setIndicatorStateDisplay(boolean isIndicatorStateDisplayed) {
        mIsIndicatorStateDisplayed = isIndicatorStateDisplayed;
    }

    /**
     * Shows the timer as a ring, as a digital countdown only, or as a shrinking disk on a
     * 60-minute face.
     */
    public void setTimerStyle(String style) {
        if (mBinding.timerDisk == null) {
            return;
        }
        final boolean disk = com.best.deskclock.settings.PreferencesDefaultValues.TIMER_STYLE_DISK.equals(style);
        final boolean digital = com.best.deskclock.settings.PreferencesDefaultValues.TIMER_STYLE_DIGITAL.equals(style);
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

    /**
     * Shows the button that switches the view of the timers; without a listener it is hidden.
     */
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
    private android.content.res.ColorStateList mResetButtonTint;

    /**
     * On the 60-minute face the reset/edit button sits inside the face, where the filled sector
     * can lie under it. It gets a round background in the colour of the hub, so it stays visible
     * at any timer position (issue #4). The button next to the circle in the list keeps its look.
     */
    private void updateResetButtonBackground(boolean disk) {
        final com.google.android.material.button.MaterialButton button = mBinding.resetOrEditButton;
        if (!(button.getParent() instanceof com.best.deskclock.uicomponents.CircleButtonsLayout)) {
            return;
        }
        if (mResetButtonTint == null) {
            mResetButtonTint = button.getBackgroundTintList();
        }
        if (disk) {
            button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                TimerDiskView.hubColor(getContext())));
        } else {
            button.setBackgroundTintList(mResetButtonTint);
        }
    }

    public void setOnViewSwitchListener(@androidx.annotation.Nullable OnClickListener listener) {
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
            mBinding.timerTimeText.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size);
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
        final android.graphics.Typeface typeface = mBinding.timerTimeText.getTypeface();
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

    private final android.text.TextPaint mFitPaint = new android.text.TextPaint();
    private String mFitShape;
    private float mFitWidth;
    private android.graphics.Typeface mFitTypeface;
    private float mFitSize;

    private void applyDraggedTime(long millis) {
        final com.best.deskclock.data.DataModel model = com.best.deskclock.data.DataModel.getDataModel();
        final Timer timer = model.getTimer(mTimerId);
        if (timer == null) {
            return;
        }
        if (timer.isReset()) {
            final String oldDefaultLabel = com.best.deskclock.utils.Utils.buildDefaultTimerLabel(getContext(), timer.getLength());
            final boolean updateLabel = oldDefaultLabel.equals(timer.getLabel());
            model.setTimerRemainingTimeTo(timer, millis);
            if (updateLabel) {
                final Timer updated = model.getTimer(mTimerId);
                model.setTimerLabel(updated != null ? updated : timer,
                    com.best.deskclock.utils.Utils.buildDefaultTimerLabel(getContext(), millis));
            }
        } else {
            model.setTimerRemainingTimeTo(timer, millis);
        }
    }

    public void setIndicatorColors(int colorPaused, int colorRunning, int colorExpired, int colorMissed) {
        mColorPaused = colorPaused;
        mColorRunning = colorRunning;
        mColorExpired = colorExpired;
        mColorMissed = colorMissed;
    }

    /**
     * Dynamically updates the {@code timer} display based on its current state.
     */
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
    public void bindTimer(Timer timer, boolean animate) {
        if (mTimerId != timer.getId()) {
            mTimerId = timer.getId();
            updateVibrationRow();
        }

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

        // Initialize the circle
        if (mBinding.circularProgressIndicator != null) {
            mBinding.circularProgressIndicator.animate().cancel();
            mBinding.circularProgressIndicator.setAlpha(1f);
        }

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

        // Initialize some potentially expensive areas of the user interface only on state changes.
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

    private void updateIndicator(Timer.State state) {
        if (!mIsIndicatorStateDisplayed || state == Timer.State.RESET) {
            mBinding.timerIndicatorState.setVisibility(GONE);
            return;
        }

        int color = switch (state) {
            case PAUSED -> mColorPaused;
            case RUNNING -> mColorRunning;
            case EXPIRED -> mColorExpired;
            case MISSED -> mColorMissed;
            default -> Color.TRANSPARENT;
        };

        mGradientDrawable.setColor(color);
        mBinding.timerIndicatorState.setVisibility(VISIBLE);
    }

    private void updateEndTimeDisplay(Timer timer) {
        if (!mIsTimerEndTimeDisplayed) {
            mBinding.timerEndTime.setVisibility(GONE);
            return;
        }

        if (timer.getState() == Timer.State.RUNNING) {
            long endTimeMillis = timer.getWallClockExpirationTime();

            CharSequence formattedTime;

            if (!DateUtils.isToday(endTimeMillis)) {
                String dayString = DateFormat.format("EEE", endTimeMillis).toString();
                String capitalizedDay = FormattedTextUtils.capitalizeFirstLetter(dayString, Locale.getDefault());
                CharSequence timeCharSequence = DateFormat.format(mTimerEndTimeFormatPattern, endTimeMillis);
                formattedTime = TextUtils.concat(capitalizedDay, ", ", timeCharSequence);
            } else {
                formattedTime = DateFormat.format(mTimerEndTimeFormatPattern, endTimeMillis);
            }

            CharSequence expandedText = TextUtils.expandTemplate(getContext().getText(R.string.timer_end_time_label), formattedTime);

            // Add a "No-Break Space" before and after the text to center it properly and prevent it
            // from being cut off at the end due to the italic formatting.
            CharSequence finalText = TextUtils.concat("\u00A0", expandedText, "\u00A0");

            mBinding.timerEndTime.setText(finalText);

            mBinding.timerEndTime.setVisibility(VISIBLE);
        } else {
            mBinding.timerEndTime.setVisibility(INVISIBLE);
        }
    }

}
