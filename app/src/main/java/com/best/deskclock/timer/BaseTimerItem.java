// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.timer;

import static android.R.attr.state_activated;
import static android.R.attr.state_pressed;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.text.format.DateUtils;
import android.util.AttributeSet;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.constraintlayout.widget.ConstraintLayout;

import com.best.deskclock.R;
import com.best.deskclock.data.Timer;
import com.best.deskclock.utils.FormattedTextUtils;
import com.best.deskclock.utils.ThemeUtils;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;

import java.util.Locale;

/**
 * What the normal ({@link TimerItem}) and the compact ({@link TimerItemCompact}) timer rows
 * share: the fonts, the inverted buttons, the coloured state dot, the end time line, the label,
 * the "add time" button and the button icons.
 */
public abstract class BaseTimerItem extends ConstraintLayout {

    Typeface mRegularTypeface;
    Typeface mBoldTypeface;

    private CharSequence mTimerEndTimeFormatPattern;

    private boolean mIsTimerEndTimeDisplayed;
    private boolean mIsIndicatorStateDisplayed;

    private int mColorPaused;
    private int mColorRunning;
    private int mColorExpired;
    private int mColorMissed;

    /**
     * Drawable used to style the timer state indicator as a circle with dynamic fill; set by
     * {@link #initRow}.
     */
    GradientDrawable mGradientDrawable;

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
     * The last state of the timer that was rendered; used to avoid expensive operations.
     */
    private Timer.State mLastState;

    BaseTimerItem(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    private TextView mLabel;
    private TextView mTime;
    private TextView mEndTime;
    private TextView mAddTime;
    private View mControls;
    private View mIndicator;
    private MaterialButton mResetOrEdit;
    private MaterialButton mPlayPause;

    /**
     * Takes the views both rows have, makes the state dot a circle, loads the button icons and
     * colours the time; called by the subclass once its views are inflated.
     */
    void initRow(@NonNull TextView label, @NonNull TextView time, @NonNull TextView endTime,
                 @NonNull TextView addTime, @NonNull View controls, @NonNull View indicator,
                 @NonNull MaterialButton resetOrEdit, @NonNull MaterialButton playPause) {
        mLabel = label;
        mTime = time;
        mEndTime = endTime;
        mAddTime = addTime;
        mControls = controls;
        mIndicator = indicator;
        mResetOrEdit = resetOrEdit;
        mPlayPause = playPause;

        final Drawable drawable = ThemeUtils.circleDrawable();
        indicator.setBackground(drawable);
        mGradientDrawable = (GradientDrawable) indicator.getBackground();
        loadIconsAndTimeColor();
    }

    /** @return the "+1:00" button */
    @NonNull
    TextView addTimeButton() {
        return mAddTime;
    }

    /** @return the "Ends at …" line */
    @NonNull
    TextView endTimeView() {
        return mEndTime;
    }

    /** @return the remaining time */
    @NonNull
    TextView timeText() {
        return mTime;
    }

    /** @return the row of buttons that can be shown the other way round */
    @NonNull
    View controlsContainer() {
        return mControls;
    }

    /** @return the coloured state dot */
    @NonNull
    View indicatorView() {
        return mIndicator;
    }

    /** Shows the timer in this row. */
    public abstract void bindTimer(Timer timer, boolean animate);

    /** Shows the remaining time and the progress in the row's own way. */
    abstract void updateTimeDisplay(Timer timer, boolean animateProgress);

    /**
     * Shows what both rows have: label, time, "add time" button, button icons, state dot and end
     * time. The subclass resets its own progress view first.
     */
    void bindShared(Timer timer, boolean animate) {
        bindLabel(timer);

        // Initialize the alpha value of the time text color
        mTime.animate().cancel();
        mTime.setAlpha(1f);

        bindAddTimeButton(timer);
        bindButtons(timer);
        updateIndicator(timer.getState());
        updateEndTimeDisplay(timer);
        updateTimeDisplay(timer, animate);
    }

    /** Loads the button icons and lets the time turn the accent colour while it is pressed. */
    private void loadIconsAndTimeColor() {
        mIconPlay = AppCompatResources.getDrawable(getContext(), R.drawable.ic_fab_play);
        mIconPause = AppCompatResources.getDrawable(getContext(), R.drawable.ic_fab_pause);
        mIconStop = AppCompatResources.getDrawable(getContext(), R.drawable.ic_fab_stop);
        mIconEdit = AppCompatResources.getDrawable(getContext(), R.drawable.ic_edit);
        mIconReset = AppCompatResources.getDrawable(getContext(), R.drawable.ic_reset);

        final int colorAccent = MaterialColors.getColor(getContext(), androidx.appcompat.R.attr.colorPrimary, Color.BLACK);
        final int textColorPrimary = timeText().getCurrentTextColor();
        final ColorStateList timeTextColor = new ColorStateList(
            new int[][]{{-state_activated, -state_pressed}, {}},
            new int[]{textColorPrimary, colorAccent});
        timeText().setTextColor(timeTextColor);
    }

    /** Shows the label, bold, or nothing when the timer has none. */
    private void bindLabel(Timer timer) {
        final String label = timer.getLabel();
        if (!label.equals(mLastLabel)) {
            mLastLabel = label;
            if (label.isEmpty()) {
                mLabel.setText(null);
                mLabel.setTypeface(mRegularTypeface);
            } else {
                mLabel.setText(label);
                mLabel.setTypeface(mBoldTypeface);
                mLabel.setAlpha(1f);
            }
        }
    }

    /** Puts the timer's own time to add on the "add time" button. */
    private void bindAddTimeButton(Timer timer) {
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
                ? getContext().getResources().getQuantityString(
                    R.plurals.timer_add_custom_time_description, (int) buttonTimeMinutes, (int) buttonTimeMinutes)
                : getContext().getString(R.string.timer_add_custom_time_with_seconds_description,
                String.valueOf(buttonTimeMinutes),
                String.valueOf(buttonTimeSeconds));
        }

        addTimeButton().setText(mCachedAddButtonText);
        addTimeButton().setContentDescription(mCachedAddButtonContentDesc);
    }

    /** Sets the button icons for the timer's state; only when the state changed, as it is costly. */
    private void bindButtons(Timer timer) {
        if (timer.getState() != mLastState) {
            mResetOrEdit.setVisibility(VISIBLE);
            mLastState = timer.getState();
            switch (mLastState) {
                case RESET -> {
                    mResetOrEdit.setIcon(mIconEdit);
                    mPlayPause.setIcon(mIconPlay);
                }
                case PAUSED -> {
                    mResetOrEdit.setIcon(mIconReset);
                    mPlayPause.setIcon(mIconPlay);
                }
                case RUNNING -> {
                    mResetOrEdit.setIcon(mIconReset);
                    mPlayPause.setIcon(mIconPause);
                }
                case EXPIRED, MISSED -> {
                    mResetOrEdit.setVisibility(INVISIBLE);
                    mPlayPause.setIcon(mIconStop);
                }
            }
        }
    }

    public void setGeneralFonts(Typeface regular, Typeface bold) {
        mRegularTypeface = regular;
        mBoldTypeface = bold;

        addTimeButton().setTypeface(bold);

        endTimeView().setTypeface(regular, Typeface.ITALIC);
    }

    public void setTimerTimeFont(Typeface timerTime) {
        timeText().setTypeface(timerTime);
    }

    public void setTimerEndTimeFormatPattern(CharSequence formatPattern) {
        mTimerEndTimeFormatPattern = formatPattern;
    }

    public void displayTimerEndTime(boolean isTimerEndTimeDisplayed) {
        mIsTimerEndTimeDisplayed = isTimerEndTimeDisplayed;
    }

    public void setButtonPosition(boolean areTimerButtonPositionsInverted) {
        if (areTimerButtonPositionsInverted) {
            controlsContainer().setLayoutDirection(ThemeUtils.isRTL(getContext())
                ? LAYOUT_DIRECTION_LTR
                : LAYOUT_DIRECTION_RTL
            );
        } else {
            controlsContainer().setLayoutDirection(LAYOUT_DIRECTION_LOCALE);
        }
    }

    public void setIndicatorStateDisplay(boolean isIndicatorStateDisplayed) {
        mIsIndicatorStateDisplayed = isIndicatorStateDisplayed;
    }

    public void setIndicatorColors(int colorPaused, int colorRunning, int colorExpired, int colorMissed) {
        mColorPaused = colorPaused;
        mColorRunning = colorRunning;
        mColorExpired = colorExpired;
        mColorMissed = colorMissed;
    }

    void updateIndicator(Timer.State state) {
        if (!mIsIndicatorStateDisplayed || state == Timer.State.RESET) {
            indicatorView().setVisibility(GONE);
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
        indicatorView().setVisibility(VISIBLE);
    }

    void updateEndTimeDisplay(Timer timer) {
        final TextView endTime = endTimeView();
        if (!mIsTimerEndTimeDisplayed) {
            endTime.setVisibility(GONE);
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

            endTime.setText(finalText);

            endTime.setVisibility(VISIBLE);
        } else {
            endTime.setVisibility(INVISIBLE);
        }
    }
}
