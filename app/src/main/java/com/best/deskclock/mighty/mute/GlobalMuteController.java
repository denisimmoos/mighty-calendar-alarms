// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.mute;

import android.content.Context;
import android.content.SharedPreferences;
import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.alarms.AlarmStateManager;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.widgets.QuietTimeAppWidgetProvider;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Settings > Quiet time, for the alarms of all profiles:
 * <ul>
 *   <li>Global mute: until an end time (or {@link #FOREVER}), every alarm still shows but rings
 *   without sound, and vibrates or not as chosen, whatever its profile says;</li>
 *   <li>Global off: until its own end time, no alarm rings at all (a profile test still does).</li>
 * </ul>
 * Both run on their own clock: when Global off ends first, Global mute goes on.
 */
public final class GlobalMuteController {

    /**
     * The behavior applied to alarms while global mute is active.
     */
    public enum Mode {
        /** No ringtone and no vibration at all. */
        SILENT,
        /** No ringtone, but force vibration on even if the alarm itself has vibration disabled. */
        VIBRATE
    }

    private static final String PREFS_NAME = "global_mute_prefs";
    private static final String KEY_END_TIME = "mute_end_time_millis";
    private static final String KEY_MODE = "mute_mode";
    /** End of "Global off" (no alarm rings at all), independent of the mute. */
    private static final String KEY_OFF_END_TIME = "off_end_time_millis";
    /** The mode last chosen, so a plain tap on the switch uses it again. */
    private static final String KEY_LAST_MODE = "last_mute_mode";

    /** End time of a mute or off that lasts until the switch is turned off again. */
    public static final long FOREVER = Long.MAX_VALUE;

    private GlobalMuteController() {
    }

    private static SharedPreferences prefs(Context context) {
        return DeskClockApplication.getDeviceSharedPreferences(context, PREFS_NAME);
    }

    /**
     * Enables global mute until the given time, using the given mode.
     */
    public static void enableUntil(Context context, long endTimeMillis, Mode mode) {
        prefs(context).edit()
            .putLong(KEY_END_TIME, endTimeMillis)
            .putString(KEY_MODE, mode.name())
            .putString(KEY_LAST_MODE, mode.name())
            .apply();
    }

    /**
     * Disables global mute immediately.
     */
    public static void disable(Context context) {
        prefs(context).edit().remove(KEY_END_TIME).remove(KEY_MODE).apply();
    }

    /**
     * @return {@code true} if global mute is currently active (end time in the future).
     */
    public static boolean isActive(Context context) {
        final long end = prefs(context).getLong(KEY_END_TIME, 0L);
        if (end <= 0L) {
            return false;
        }
        if (System.currentTimeMillis() >= end) {
            // Mute period has elapsed; clean it up lazily.
            disable(context);
            return false;
        }
        return true;
    }

    /**
     * @return the timestamp (ms since epoch) at which global mute will end, or 0 if not set.
     */
    public static long getEndTime(Context context) {
        return prefs(context).getLong(KEY_END_TIME, 0L);
    }

    /**
     * @return the currently configured mute {@link Mode}, defaulting to {@link Mode#SILENT}.
     */
    public static Mode getMode(Context context) {
        final String value = prefs(context).getString(KEY_MODE, Mode.SILENT.name());
        try {
            return Mode.valueOf(value);
        } catch (IllegalArgumentException | NullPointerException e) {
            return Mode.SILENT;
        }
    }

    /** @return the mode chosen last time, for a plain tap on the switch; Vibrate at first */
    public static Mode getLastMode(Context context) {
        final String value = prefs(context).getString(KEY_LAST_MODE, Mode.VIBRATE.name());
        try {
            return Mode.valueOf(value);
        } catch (IllegalArgumentException | NullPointerException e) {
            return Mode.VIBRATE;
        }
    }

    /**
     * A plain tap on a Global mute switch (Settings, widget, toolbar): on until switched off again,
     * in the mode chosen last; off now.
     */
    public static void setMuted(Context context, boolean muted) {
        if (muted) {
            enableUntil(context, FOREVER, getLastMode(context));
        } else {
            disable(context);
        }
    }

    /** A plain tap on a Global off switch: off until switched on again; on now. */
    public static void setOff(Context context, boolean off) {
        if (off) {
            offUntil(context, FOREVER);
        } else {
            disableOff(context);
        }
    }

    // Global off: no alarm rings at all. Runs on its own clock; a mute that lasts longer goes on
    // after the off ends.

    /**
     * Turns all alarms off until the given time, or until switched on again with {@link #FOREVER}.
     * Every way of switching off ends here (Settings, the "All" switch, the widget, "Off until"),
     * so a ringing or snoozed alarm stops here too (#109), off the main thread.
     */
    public static void offUntil(Context context, long endTimeMillis) {
        prefs(context).edit().putLong(KEY_OFF_END_TIME, endTimeMillis).apply();
        if (endTimeMillis > System.currentTimeMillis()) {
            final Context app = context.getApplicationContext();
            AppExecutors.getDiskIO().execute(() -> AlarmStateManager.dismissAllForAppOff(app));
        }
    }

    /** Ends "Global off" now. */
    public static void disableOff(Context context) {
        prefs(context).edit().remove(KEY_OFF_END_TIME).apply();
    }

    /** @return {@code true} while "Global off" is on (end time in the future) */
    public static boolean isOffActive(Context context) {
        final long end = prefs(context).getLong(KEY_OFF_END_TIME, 0L);
        return end > 0L && System.currentTimeMillis() < end;
    }

    /** @return the end of "Global off", or 0 if it isn't set */
    public static long getOffEndTime(Context context) {
        return prefs(context).getLong(KEY_OFF_END_TIME, 0L);
    }

    // Backup ("Mighty settings" > "globalMute")

    /** Global mute and Global off, with their end times and modes, for the backup. */
    public static JSONObject exportForBackup(Context context) throws JSONException {
        final SharedPreferences prefs = prefs(context);
        final JSONObject json = new JSONObject();
        json.put(KEY_END_TIME, prefs.getLong(KEY_END_TIME, 0L));
        json.put(KEY_MODE, prefs.getString(KEY_MODE, Mode.SILENT.name()));
        json.put(KEY_LAST_MODE, getLastMode(context).name());
        json.put(KEY_OFF_END_TIME, prefs.getLong(KEY_OFF_END_TIME, 0L));
        return json;
    }

    /**
     * Restores what {@link #exportForBackup} saved. An end that has passed means off. Older
     * backups ({@code null}) leave everything as it is.
     */
    public static void restoreFromBackup(Context context, JSONObject json) {
        if (json == null) {
            return;
        }
        final long now = System.currentTimeMillis();
        final SharedPreferences.Editor editor = prefs(context).edit();
        final long end = json.optLong(KEY_END_TIME, 0L);
        if (end > now) {
            editor.putLong(KEY_END_TIME, end).putString(KEY_MODE, json.optString(KEY_MODE, Mode.SILENT.name()));
        } else {
            editor.remove(KEY_END_TIME).remove(KEY_MODE);
        }
        editor.putString(KEY_LAST_MODE, json.optString(KEY_LAST_MODE, Mode.VIBRATE.name()));
        final long offEnd = json.optLong(KEY_OFF_END_TIME, 0L);
        if (offEnd > now) {
            editor.putLong(KEY_OFF_END_TIME, offEnd);
        } else {
            editor.remove(KEY_OFF_END_TIME);
        }
        editor.apply();
        // The Quick Settings tiles (#110) and the Quiet time widget only change when asked, and
        // their refresh at the restored end time has to be planned.
        QuietTimeAppWidgetProvider.refresh(context);
    }
}
