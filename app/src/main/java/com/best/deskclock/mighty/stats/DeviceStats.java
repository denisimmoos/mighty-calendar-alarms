// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.stats;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Tracks simple lifetime device statistics (total number of times any alarm has rung, total
 * number of times any alarm has been snoozed, missed alarms, ring time before a dismiss, rings per
 * profile) since a given "stats since" timestamp.
 */
public final class DeviceStats {

    private static final String PREFS_NAME = "device_stats";
    private static final String KEY_TOTAL_RING_COUNT = "total_ring_count";
    private static final String KEY_TOTAL_SNOOZE_COUNT = "total_snooze_count";
    private static final String KEY_STATS_SINCE = "stats_since";
    // Since 1.9.6 (#113), for the widgets' statistics since the start. Started from the alarm log
    // on first use (see seed), so they don't begin at zero.
    private static final String KEY_TOTAL_MISSED_COUNT = "total_missed_count";
    private static final String KEY_RING_SECONDS = "ring_seconds";
    private static final String KEY_TIMED_DISMISSALS = "timed_dismissals";
    private static final String KEY_LAST_MISSED = "last_missed";
    /** Rings per profile name, as JSON {"Work": 12}. */
    private static final String KEY_PROFILE_RINGS = "profile_rings";
    private static final String KEY_SEEDED = "seeded_from_log";

    /** One entry of the calendar alarm log, as far as these counters need it. */
    public record Logged(String type, long time, int rangSeconds, @androidx.annotation.Nullable String profileName) {
    }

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

    /** @return whether the counters were already started from the alarm log */
    public static boolean isSeeded(Context context) {
        return prefs(context).getBoolean(KEY_SEEDED, false);
    }

    /**
     * Starts the newer counters from what the alarm log still holds, once. The ring count of the
     * profiles counts only rings of the log; the total ring count was always kept.
     */
    public static synchronized void seed(Context context, java.util.List<Logged> logged) {
        if (isSeeded(context)) {
            return;
        }
        final SharedPreferences prefs = prefs(context);
        ensureStatsSince(prefs);
        final SharedPreferences.Editor editor = prefs.edit();
        int missed = prefs.getInt(KEY_TOTAL_MISSED_COUNT, 0);
        long seconds = prefs.getLong(KEY_RING_SECONDS, 0);
        int timed = prefs.getInt(KEY_TIMED_DISMISSALS, 0);
        long lastMissed = prefs.getLong(KEY_LAST_MISSED, 0);
        final java.util.Map<String, Integer> rings = profileRings(context);
        long oldest = Long.MAX_VALUE;
        for (Logged entry : logged) {
            oldest = Math.min(oldest, entry.time());
            switch (entry.type()) {
                case TYPE_MISSED, TYPE_NOT_ANSWERED -> {
                    missed++;
                    lastMissed = Math.max(lastMissed, entry.time());
                }
                case TYPE_DISMISSED -> {
                    if (entry.rangSeconds() > 0) {
                        seconds += entry.rangSeconds();
                        timed++;
                    }
                }
                case TYPE_RANG -> {
                    if (entry.profileName() != null) {
                        rings.merge(entry.profileName(), 1, Integer::sum);
                    }
                }
                default -> {
                }
            }
        }
        // The log can be older than the counters: the start is the older of the two.
        if (oldest < prefs.getLong(KEY_STATS_SINCE, Long.MAX_VALUE)) {
            editor.putLong(KEY_STATS_SINCE, oldest);
        }
        editor.putInt(KEY_TOTAL_MISSED_COUNT, missed).putLong(KEY_RING_SECONDS, seconds)
            .putInt(KEY_TIMED_DISMISSALS, timed).putLong(KEY_LAST_MISSED, lastMissed)
            .putString(KEY_PROFILE_RINGS, new org.json.JSONObject(rings).toString())
            .putBoolean(KEY_SEEDED, true).apply();
    }

    // The log's entry types, as in CalendarAlarmLog.
    private static final String TYPE_RANG = "CAL_RANG";
    private static final String TYPE_DISMISSED = "CAL_DISMISSED";
    private static final String TYPE_MISSED = "CAL_MISSED";
    private static final String TYPE_NOT_ANSWERED = "CAL_NOT_ANSWERED";

    /** Counts a calendar alarm log entry: missed, ring time before a dismiss, rings per profile. */
    public static synchronized void onLogged(Context context, Logged entry) {
        final SharedPreferences prefs = prefs(context);
        ensureStatsSince(prefs);
        switch (entry.type()) {
            case TYPE_MISSED, TYPE_NOT_ANSWERED -> prefs.edit()
                .putInt(KEY_TOTAL_MISSED_COUNT, prefs.getInt(KEY_TOTAL_MISSED_COUNT, 0) + 1)
                .putLong(KEY_LAST_MISSED, entry.time()).apply();
            case TYPE_DISMISSED -> {
                if (entry.rangSeconds() > 0) {
                    prefs.edit().putLong(KEY_RING_SECONDS, prefs.getLong(KEY_RING_SECONDS, 0) + entry.rangSeconds())
                        .putInt(KEY_TIMED_DISMISSALS, prefs.getInt(KEY_TIMED_DISMISSALS, 0) + 1).apply();
                }
            }
            case TYPE_RANG -> {
                if (entry.profileName() != null) {
                    final java.util.Map<String, Integer> rings = profileRings(context);
                    rings.merge(entry.profileName(), 1, Integer::sum);
                    prefs.edit().putString(KEY_PROFILE_RINGS, new org.json.JSONObject(rings).toString()).apply();
                }
            }
            default -> {
            }
        }
    }

    public static int getTotalMissedCount(Context context) {
        return prefs(context).getInt(KEY_TOTAL_MISSED_COUNT, 0);
    }

    /** @return the average seconds an alarm rang before it was dismissed, 0 if unknown */
    public static int getAverageRingSeconds(Context context) {
        final SharedPreferences prefs = prefs(context);
        final int timed = prefs.getInt(KEY_TIMED_DISMISSALS, 0);
        return timed == 0 ? 0 : (int) Math.round((double) prefs.getLong(KEY_RING_SECONDS, 0) / timed);
    }

    /** @return when the last alarm was missed, 0 if none since the start */
    public static long getLastMissed(Context context) {
        return prefs(context).getLong(KEY_LAST_MISSED, 0);
    }

    /** @return the rings per profile name since the start */
    public static java.util.Map<String, Integer> profileRings(Context context) {
        final java.util.Map<String, Integer> rings = new java.util.HashMap<>();
        try {
            final org.json.JSONObject json = new org.json.JSONObject(prefs(context).getString(KEY_PROFILE_RINGS, "{}"));
            for (java.util.Iterator<String> it = json.keys(); it.hasNext(); ) {
                final String name = it.next();
                rings.put(name, json.optInt(name));
            }
        } catch (org.json.JSONException e) {
            // Unreadable: starts again.
        }
        return rings;
    }

    public static int getTotalRingCount(Context context) {
        return prefs(context).getInt(KEY_TOTAL_RING_COUNT, 0);
    }

    public static int getTotalSnoozeCount(Context context) {
        return prefs(context).getInt(KEY_TOTAL_SNOOZE_COUNT, 0);
    }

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
        json.put(KEY_TOTAL_MISSED_COUNT, prefs.getInt(KEY_TOTAL_MISSED_COUNT, 0));
        json.put(KEY_RING_SECONDS, prefs.getLong(KEY_RING_SECONDS, 0));
        json.put(KEY_TIMED_DISMISSALS, prefs.getInt(KEY_TIMED_DISMISSALS, 0));
        json.put(KEY_LAST_MISSED, prefs.getLong(KEY_LAST_MISSED, 0));
        json.put(KEY_PROFILE_RINGS, prefs.getString(KEY_PROFILE_RINGS, "{}"));
        json.put(KEY_SEEDED, prefs.getBoolean(KEY_SEEDED, false));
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
        // Backups before 1.9.6 lack these: the counters start again from the restored log.
        if (json.optBoolean(KEY_SEEDED, false)) {
            editor.putInt(KEY_TOTAL_MISSED_COUNT, Math.max(0, json.optInt(KEY_TOTAL_MISSED_COUNT, 0)));
            editor.putLong(KEY_RING_SECONDS, Math.max(0, json.optLong(KEY_RING_SECONDS, 0)));
            editor.putInt(KEY_TIMED_DISMISSALS, Math.max(0, json.optInt(KEY_TIMED_DISMISSALS, 0)));
            editor.putLong(KEY_LAST_MISSED, Math.max(0, json.optLong(KEY_LAST_MISSED, 0)));
            editor.putString(KEY_PROFILE_RINGS, json.optString(KEY_PROFILE_RINGS, "{}"));
            editor.putBoolean(KEY_SEEDED, true);
        } else {
            editor.remove(KEY_TOTAL_MISSED_COUNT).remove(KEY_RING_SECONDS).remove(KEY_TIMED_DISMISSALS)
                .remove(KEY_LAST_MISSED).remove(KEY_PROFILE_RINGS).remove(KEY_SEEDED);
        }
        editor.apply();
    }

    /**
     * Resets every counter and restarts the "stats since" timestamp at the current time.
     */
    public static void reset(Context context) {
        // Seeded: a reset starts at zero, not again from the alarm log.
        prefs(context).edit().clear().putLong(KEY_STATS_SINCE, System.currentTimeMillis())
            .putBoolean(KEY_SEEDED, true).apply();
    }
}
