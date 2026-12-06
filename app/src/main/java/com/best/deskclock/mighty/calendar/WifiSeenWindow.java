// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.content.Context;
import android.content.SharedPreferences;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;

/**
 * How long a Wi-Fi network counts as in range after the phone last saw it (Settings >
 * Calendars): 5 to 120 minutes in steps of 5, 30 by default and recommended. Used by every
 * Wi-Fi option of a profile.
 */
public final class WifiSeenWindow {

    public static final String KEY = "key_wifi_seen_minutes";
    public static final int MIN_MINUTES = 5;
    public static final int MAX_MINUTES = 120;
    public static final int STEP_MINUTES = 5;
    public static final int DEFAULT_MINUTES = 30;

    private WifiSeenWindow() {
    }

    public static int getMinutes(Context context) {
        final SharedPreferences prefs = DeskClockApplication.getDefaultSharedPreferences(context);
        try {
            return clamp(prefs.getInt(KEY, DEFAULT_MINUTES));
        } catch (ClassCastException e) {
            // A value of another type, for example from a hand-edited backup.
            return DEFAULT_MINUTES;
        }
    }

    public static void setMinutes(Context context, int minutes) {
        DeskClockApplication.getDefaultSharedPreferences(context).edit().putInt(KEY, clamp(minutes)).apply();
    }

    /** @return the value within the bounds, on a 5-minute step */
    public static int clamp(int minutes) {
        final int stepped = Math.round(minutes / (float) STEP_MINUTES) * STEP_MINUTES;
        return Math.max(MIN_MINUTES, Math.min(MAX_MINUTES, stepped));
    }

    public static long millis(Context context) {
        return getMinutes(context) * 60_000L;
    }

    /** @return for example "30 minutes" */
    public static String describe(Context context, int minutes) {
        return context.getResources().getQuantityString(R.plurals.minutes, minutes, String.valueOf(minutes));
    }
}
