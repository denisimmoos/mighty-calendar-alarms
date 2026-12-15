// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.timer;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.text.format.DateUtils;
import android.util.AttributeSet;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.constraintlayout.widget.ConstraintLayout;

import com.best.deskclock.R;
import com.best.deskclock.data.Timer;
import com.best.deskclock.utils.FormattedTextUtils;
import com.best.deskclock.utils.ThemeUtils;

import java.util.Locale;

/**
 * What the normal ({@link TimerItem}) and the compact ({@link TimerItemCompact}) timer rows
 * share: the fonts, the inverted buttons, the coloured state dot and the end time line.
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
     * Drawable used to style the timer state indicator as a circle with dynamic fill; set by the
     * subclass when its views are inflated.
     */
    GradientDrawable mGradientDrawable;

    BaseTimerItem(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    /** @return the "+1:00" button */
    @NonNull
    abstract TextView addTimeButton();

    /** @return the "Ends at …" line */
    @NonNull
    abstract TextView endTimeView();

    /** @return the remaining time */
    @NonNull
    abstract TextView timeText();

    /** @return the row of buttons that can be shown the other way round */
    @NonNull
    abstract View controlsContainer();

    /** @return the coloured state dot */
    @NonNull
    abstract View indicatorView();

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
