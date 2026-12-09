// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.stats;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Tracks simple lifetime device statistics (total number of times any alarm has rung, total
 * number of times any alarm has been snoozed) since a given "stats since" timestamp.
 */
public final class DeviceStats {

    private static final String PREFS_NAME = "device_stats";
    private static final String KEY_TOTAL_RING_COUNT = "total_ring_count";
    private static final String KEY_TOTAL_SNOOZE_COUNT = "total_snooze_count";
    private static final String KEY_STATS_SINCE = "stats_since";

    private DeviceStats() {
    }

    private static SharedPreferences prefs(Context context) {
        return com.best.deskclock.DeskClockApplication.getDeviceSharedPreferences(context, PREFS_NAME);
    }

    private static void ensureStatsSince(SharedPreferences prefs) {
        if (!prefs.contains(KEY_STATS_SINCE)) {
            prefs.edit().putLong(KEY_STATS_SINCE, System.currentTimeMillis()).apply();
        }
    }

    public static void onAlarmFired(Context context) {
        final SharedPreferences prefs = prefs(context);
        ensureStatsSince(prefs);
        prefs.edit().putInt(KEY_TOTAL_RING_COUNT, prefs.getInt(KEY_TOTAL_RING_COUNT, 0) + 1).apply();
    }

    public static void onAlarmSnoozed(Context context) {
        final SharedPreferences prefs = prefs(context);
        ensureStatsSince(prefs);
        prefs.edit().putInt(KEY_TOTAL_SNOOZE_COUNT, prefs.getInt(KEY_TOTAL_SNOOZE_COUNT, 0) + 1).apply();
    }

    public static int getTotalRingCount(Context context) {
        return prefs(context).getInt(KEY_TOTAL_RING_COUNT, 0);
    }

    public static int getTotalSnoozeCount(Context context) {
        return prefs(context).getInt(KEY_TOTAL_SNOOZE_COUNT, 0);
    }

    @androidx.annotation.VisibleForTesting
    public static long getStatsSince(Context context) {
        final SharedPreferences prefs = prefs(context);
        ensureStatsSince(prefs);
        return prefs.getLong(KEY_STATS_SINCE, System.currentTimeMillis());
    }

    /** The counters for the main backup. */
    public static org.json.JSONObject exportForBackup(Context context) throws org.json.JSONException {
        final SharedPreferences prefs = prefs(context);
        final org.json.JSONObject json = new org.json.JSONObject();
        json.put(KEY_TOTAL_RING_COUNT, prefs.getInt(KEY_TOTAL_RING_COUNT, 0));
        json.put(KEY_TOTAL_SNOOZE_COUNT, prefs.getInt(KEY_TOTAL_SNOOZE_COUNT, 0));
        if (prefs.contains(KEY_STATS_SINCE)) {
            json.put(KEY_STATS_SINCE, prefs.getLong(KEY_STATS_SINCE, 0));
        }
        return json;
    }

    /** Puts back the counters of a backup. Backups made before they were included change nothing. */
    public static void restoreFromBackup(Context context, org.json.JSONObject json) {
        if (json == null) {
            return;
        }
        final SharedPreferences.Editor editor = prefs(context).edit().clear();
        editor.putInt(KEY_TOTAL_RING_COUNT, Math.max(0, json.optInt(KEY_TOTAL_RING_COUNT, 0)));
        editor.putInt(KEY_TOTAL_SNOOZE_COUNT, Math.max(0, json.optInt(KEY_TOTAL_SNOOZE_COUNT, 0)));
        final long since = json.optLong(KEY_STATS_SINCE, 0);
        editor.putLong(KEY_STATS_SINCE, since > 0 ? since : System.currentTimeMillis());
        editor.apply();
    }

    /**
     * Resets every counter and restarts the "stats since" timestamp at the current time.
     */
    public static void reset(Context context) {
        prefs(context).edit().clear().putLong(KEY_STATS_SINCE, System.currentTimeMillis()).apply();
    }
}
