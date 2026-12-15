// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.content.Context;
import android.util.AttributeSet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.Preference;

import com.best.deskclock.R;

/**
 * Settings slider for how often the app asks Android to fetch calendar changes made elsewhere
 * (for example by others in a shared calendar), from 5 minutes to 24 hours in 5-minute steps.
 * Uses the app's usual slider row; the battery hint below it gets stronger for short intervals.
 */
public class CalendarSyncIntervalPreference extends IntSliderPreference {

    /** The battery hint on the same screen, updated with the slider. */
    static final String KEY_BATTERY_HINT = "key_calendar_sync_battery_hint";

    public CalendarSyncIntervalPreference(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    public void onAttached() {
        super.onAttached();
        updateBatteryHint(load());
    }

    @Override
    protected int min() {
        return CalendarSyncInterval.MIN_MINUTES;
    }

    @Override
    protected int max() {
        return CalendarSyncInterval.MAX_MINUTES;
    }

    @Override
    protected int step() {
        return CalendarSyncInterval.STEP_MINUTES;
    }

    @Override
    protected int defaultValue() {
        return CalendarSyncInterval.DEFAULT_MINUTES;
    }

    @Override
    protected int load() {
        return CalendarSyncInterval.getMinutes(getContext());
    }

    @Override
    protected void store(int value) {
        CalendarSyncInterval.setMinutes(getContext(), value);
    }

    @Override
    protected String describe(int value) {
        return CalendarSyncInterval.describe(getContext(), value);
    }

    @Override
    protected int lessDescription() {
        return R.string.calendar_sync_interval_shorter;
    }

    @Override
    protected int moreDescription() {
        return R.string.calendar_sync_interval_longer;
    }

    /** Also rounds to whole 5-minute steps. */
    @Override
    protected int clamp(int value) {
        return CalendarSyncInterval.clamp(value);
    }

    @Override
    protected void onSaved(int value) {
        updateBatteryHint(value);
    }

    private void updateBatteryHint(int minutes) {
        final Preference hint = findPreferenceInHierarchy(KEY_BATTERY_HINT);
        if (hint != null) {
            hint.setSummary(minutes < CalendarSyncInterval.SHORT_MINUTES
                ? R.string.calendar_sync_interval_warning_short
                : R.string.calendar_sync_interval_warning);
        }
    }
}
