// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.content.Context;
import android.util.AttributeSet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.best.deskclock.R;

/**
 * Settings slider for how many days the alarm log keeps its entries, from 1 to 365 days.
 * Uses the app's usual slider row, like the calendar sync interval.
 */
public class CalendarAlarmLogKeepPreference extends IntSliderPreference {

    public CalendarAlarmLogKeepPreference(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected int min() {
        return CalendarAlarmLog.MIN_KEEP_DAYS;
    }

    @Override
    protected int max() {
        return CalendarAlarmLog.MAX_KEEP_DAYS;
    }

    @Override
    protected int step() {
        return 1;
    }

    @Override
    protected int defaultValue() {
        return CalendarAlarmLog.DEFAULT_KEEP_DAYS;
    }

    @Override
    protected int load() {
        return CalendarAlarmLog.getKeepDays(getContext());
    }

    @Override
    protected void store(int value) {
        CalendarAlarmLog.setKeepDays(getContext(), value);
    }

    @Override
    protected String describe(int value) {
        return CalendarAlarmLog.describeDays(getContext(), value);
    }

    @Override
    protected int lessDescription() {
        return R.string.alarm_log_keep_shorter;
    }

    @Override
    protected int moreDescription() {
        return R.string.alarm_log_keep_longer;
    }
}
