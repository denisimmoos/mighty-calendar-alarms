// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.content.Context;
import android.content.SharedPreferences;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;

/**
 * How long finished series stay in "Edit an existing series" (Settings > Calendars &amp; series,
 * Denis 2026-11-30): 0 to 365 days, 30 by default.
 */
public final class FinishedSeries {

    public static final String KEY_DAYS = "key_series_finished_days";
    public static final int MIN_DAYS = 0;
    public static final int MAX_DAYS = 365;
    public static final int DEFAULT_DAYS = 30;

    private FinishedSeries() {
    }

    public static int getDays(Context context) {
        final SharedPreferences prefs = DeskClockApplication.getDefaultSharedPreferences(context);
        try {
            return clamp(prefs.getInt(KEY_DAYS, DEFAULT_DAYS));
        } catch (ClassCastException e) {
            // A value of another type, for example from a hand-edited backup.
            return DEFAULT_DAYS;
        }
    }

    public static void setDays(Context context, int days) {
        DeskClockApplication.getDefaultSharedPreferences(context).edit().putInt(KEY_DAYS, clamp(days)).apply();
    }

    public static int clamp(int days) {
        return Math.max(MIN_DAYS, Math.min(MAX_DAYS, days));
    }

    public static long millis(Context context) {
        return getDays(context) * 24L * 60 * 60 * 1000;
    }

    /** @return for example "30 days", or that finished series are not shown */
    public static String describe(Context context, int days) {
        return days == 0 ? context.getString(R.string.finished_series_none)
            : context.getResources().getQuantityString(R.plurals.alarm_log_days, days, days);
    }
}
