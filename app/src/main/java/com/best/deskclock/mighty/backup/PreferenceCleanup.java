// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.backup;

import android.content.SharedPreferences;

import java.util.Map;
import java.util.Set;

/**
 * Tidies up stored settings: renames keys that changed their name, and removes settings that
 * no part of the app reads any more. Runs at every app start and after a restore; it does
 * nothing once the settings are clean.
 */
public final class PreferenceCleanup {

    /** Old key names mapped to the new ones. Old backups and old installs still have the old names. */
    public static final Map<String, String> RENAMED_KEYS = Map.of(
        "key_calendar_alert_last_check", "key_calendar_alarm_last_check",
        "key_calendar_alert_permission_notified", "key_calendar_alarm_permission_notified"
    );

    /**
     * The defaults of the last created normal alarm. Normal alarms were removed from the app, so
     * nothing reads them any more.
     */
    private static final String LAST_CREATED_ALARM_PREFIX = "last_created_alarm_";

    /** The selected world clock cities: city_id_0 to city_id_(number_of_cities - 1). */
    private static final String CITY_ID_PREFIX = "city_id_";
    private static final String NUMBER_OF_CITIES = "number_of_cities";

    /** Flag of the removed one-time switch of the flip default to "Snooze" (issue #26). */
    private static final String FLIP_SNOOZE_DEFAULT_APPLIED = "key_flip_snooze_default_applied";

    /** The removed setting "Delay before vibration starts" (issue #28). */
    private static final String VIBRATION_START_DELAY = "key_vibration_start_delay";

    /** The removed setting "Enable vibrations when alarm is snoozed or dismissed": profiles handle vibration. */
    private static final String SNOOZED_OR_DISMISSED_VIBRATIONS = "key_enable_snoozed_or_dismissed_alarm_vibrations";

    private PreferenceCleanup() {
    }

    /** @return {@code true} for a setting that no part of the app reads any more */
    public static boolean isObsolete(String key) {
        return key != null && (key.startsWith(LAST_CREATED_ALARM_PREFIX) || FLIP_SNOOZE_DEFAULT_APPLIED.equals(key)
            || VIBRATION_START_DELAY.equals(key) || SNOOZED_OR_DISMISSED_VIBRATIONS.equals(key));
    }

    /**
     * @param numberOfCities how many world clock cities are selected
     * @return {@code true} for a city slot beyond the selected cities, left over from a longer list
     */
    public static boolean isStaleCity(String key, int numberOfCities) {
        if (key == null || !key.startsWith(CITY_ID_PREFIX)) {
            return false;
        }
        try {
            return Integer.parseInt(key.substring(CITY_ID_PREFIX.length())) >= numberOfCities;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /** @return the key's current name; the key itself if it was never renamed */
    public static String currentName(String key) {
        final String renamed = RENAMED_KEYS.get(key);
        return renamed == null ? key : renamed;
    }

    /** Renames old keys and removes leftovers. */
    public static void cleanUp(SharedPreferences prefs) {
        final Map<String, ?> all = prefs.getAll();
        final SharedPreferences.Editor editor = prefs.edit();
        boolean changed = false;
        for (Map.Entry<String, String> renamed : RENAMED_KEYS.entrySet()) {
            final String oldKey = renamed.getKey();
            if (!all.containsKey(oldKey)) {
                continue;
            }
            final String newKey = renamed.getValue();
            if (!all.containsKey(newKey)) {
                put(editor, newKey, all.get(oldKey));
            }
            editor.remove(oldKey);
            changed = true;
        }
        final int numberOfCities = prefs.getInt(NUMBER_OF_CITIES, 0);
        for (String key : all.keySet()) {
            if (isObsolete(key) || isStaleCity(key, numberOfCities)) {
                editor.remove(key);
                changed = true;
            }
        }
        if (changed) {
            editor.apply();
        }
    }

    @SuppressWarnings("unchecked")
    private static void put(SharedPreferences.Editor editor, String key, Object value) {
        if (value instanceof Boolean bool) {
            editor.putBoolean(key, bool);
        } else if (value instanceof Integer number) {
            editor.putInt(key, number);
        } else if (value instanceof Long number) {
            editor.putLong(key, number);
        } else if (value instanceof Float number) {
            editor.putFloat(key, number);
        } else if (value instanceof String text) {
            editor.putString(key, text);
        } else if (value instanceof Set<?> set) {
            editor.putStringSet(key, (Set<String>) set);
        }
    }
}
