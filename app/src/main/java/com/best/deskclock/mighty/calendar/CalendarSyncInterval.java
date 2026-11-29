// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.content.Context;
import android.content.SharedPreferences;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;

import java.util.concurrent.TimeUnit;

/**
 * How often the app asks Android to fetch calendar changes made elsewhere and checks the
 * calendars, also while the phone sleeps. Set in Settings, 1 hour by default.
 */
public final class CalendarSyncInterval {

    /** Stored in the settings (and so in backups) as minutes. */
    public static final String KEY = "key_calendar_sync_interval_minutes";

    public static final int MIN_MINUTES = 5;
    public static final int MAX_MINUTES = 24 * 60;
    public static final int STEP_MINUTES = 5;
    public static final int DEFAULT_MINUTES = 60;

    /** Below this, the stronger battery warning is shown. */
    static final int SHORT_MINUTES = 15;

    private CalendarSyncInterval() {
    }

    public static int getMinutes(Context context) {
        final SharedPreferences prefs = DeskClockApplication.getDefaultSharedPreferences(context);
        int minutes;
        try {
            minutes = prefs.getInt(KEY, DEFAULT_MINUTES);
        } catch (ClassCastException e) {
            // A value of another type, for example from a hand-edited backup.
            minutes = DEFAULT_MINUTES;
        }
        return clamp(minutes);
    }

    public static long getMillis(Context context) {
        return TimeUnit.MINUTES.toMillis(getMinutes(context));
    }

    /**
     * Stores the interval and plans the next check with it right away.
     */
    public static void setMinutes(Context context, int minutes) {
        final int clamped = clamp(minutes);
        if (clamped == getMinutes(context)
            && DeskClockApplication.getDefaultSharedPreferences(context).contains(KEY)) {
            return;
        }
        DeskClockApplication.getDefaultSharedPreferences(context).edit().putInt(KEY, clamped).apply();
        CalendarAlarmWakeReceiver.onIntervalChanged(context);
    }

    /**
     * @return the minutes within the allowed range, on a 5-minute step.
     */
    public static int clamp(int minutes) {
        final int stepped = Math.round(minutes / (float) STEP_MINUTES) * STEP_MINUTES;
        return Math.max(MIN_MINUTES, Math.min(MAX_MINUTES, stepped));
    }

    /**
     * @return for example "Every 1 h 30 min", for the entry in the main settings
     */
    public static String describeShort(Context context, int minutes) {
        return context.getString(R.string.calendar_sync_interval_entry_summary, length(context, minutes));
    }

    /**
     * @return for example "Every 1 h 30 min · 16 times a day"
     */
    public static String describe(Context context, int minutes) {
        final int perDay = Math.max(1, (24 * 60) / minutes);
        return context.getString(R.string.calendar_sync_interval_summary, length(context, minutes), perDay);
    }

    private static String length(Context context, int minutes) {
        final int hours = minutes / 60;
        final int rest = minutes % 60;
        final String length;
        if (hours == 0) {
            length = context.getString(R.string.calendar_sync_interval_minutes, rest);
        } else if (rest == 0) {
            length = context.getString(R.string.calendar_sync_interval_hours, hours);
        } else {
            length = context.getString(R.string.calendar_sync_interval_hours_minutes, hours, rest);
        }
        return length;
    }
}
