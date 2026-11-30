// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.timer;

import android.content.SharedPreferences;

import com.best.deskclock.data.SettingsDAO;

/**
 * The disk view vibrations of one timer, changed on the timer card below the disk. A timer that
 * has none yet uses the defaults from Settings > Timer > Timer view.
 *
 * @param everyMinute  one short vibration each minute
 * @param everyFive    two short vibrations each 5 minutes
 * @param sinceStart   count minutes since the start instead of full minutes left
 * @param vibrate      vibrate instead of beeping: always the setting in Settings > Timer > Timer view
 */
public record TimerDiskVibrationChoice(boolean everyMinute, boolean everyFive, boolean sinceStart, boolean vibrate) {

    static final String KEY_PREFIX = "timer_disk_vibration_";

    public static String key(int timerId) {
        return KEY_PREFIX + timerId;
    }

    public static TimerDiskVibrationChoice get(SharedPreferences prefs, int timerId) {
        final String stored = prefs.getString(key(timerId), null);
        if (stored != null) {
            final String[] parts = stored.split(",");
            if (parts.length >= 3) {
                // Beep or vibrate is not chosen per timer (Denis, 2026-11-30): the setting decides.
                final boolean vibrate = SettingsDAO.isTimerDiskSignalVibrate(prefs);
                return new TimerDiskVibrationChoice("1".equals(parts[0]), "1".equals(parts[1]),
                    "elapsed".equals(parts[2]), vibrate);
            }
        }
        return defaults(prefs);
    }

    public static TimerDiskVibrationChoice defaults(SharedPreferences prefs) {
        return new TimerDiskVibrationChoice(SettingsDAO.isTimerDiskVibrateEveryMinute(prefs),
            SettingsDAO.isTimerDiskVibrateEveryFiveMinutes(prefs), SettingsDAO.isTimerDiskVibrateSinceStart(prefs),
            SettingsDAO.isTimerDiskSignalVibrate(prefs));
    }

    public void save(SharedPreferences prefs, int timerId) {
        prefs.edit().putString(key(timerId),
            (everyMinute ? "1" : "0") + "," + (everyFive ? "1" : "0") + "," + (sinceStart ? "elapsed" : "left")
).apply();
    }

    public static void remove(SharedPreferences prefs, int timerId) {
        prefs.edit().remove(key(timerId)).apply();
    }

    public boolean any() {
        return everyMinute || everyFive;
    }
}
