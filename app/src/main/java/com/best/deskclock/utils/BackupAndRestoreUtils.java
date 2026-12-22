/*
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.best.deskclock.utils;

import static com.best.deskclock.data.CustomRingtoneDAO.NEXT_RINGTONE_ID;
import static com.best.deskclock.data.CustomRingtoneDAO.RINGTONE_IDS;
import static com.best.deskclock.data.CustomRingtoneDAO.RINGTONE_TITLE;
import static com.best.deskclock.data.CustomRingtoneDAO.RINGTONE_URI;
import static com.best.deskclock.data.SettingsDAO.KEY_SELECTED_ALARM_RINGTONE_URI;
import static com.best.deskclock.data.TimerDAO.STATE;
import static com.best.deskclock.data.TimerDAO.TIMER_IDS;
import static com.best.deskclock.settings.PreferencesKeys.*;

import android.annotation.SuppressLint;
import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.media.RingtoneManager;
import android.net.Uri;
import android.provider.MediaStore;
import android.text.format.DateFormat;

import androidx.annotation.Nullable;

import com.best.deskclock.BuildConfig;
import com.best.deskclock.R;
import com.best.deskclock.mighty.backup.PreferenceCleanup;
import com.best.deskclock.mighty.backup.PreferenceTypes;
import com.best.deskclock.alarms.AlarmStateManager;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.data.Timer;
import com.best.deskclock.mighty.calendar.CalendarAlarmLog;
import com.best.deskclock.mighty.calendar.CalendarAlarmStatus;
import com.best.deskclock.mighty.calendar.CalendarProfileRestore;
import com.best.deskclock.mighty.mute.GlobalMuteController;
import com.best.deskclock.provider.Alarm;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * This class lists all settings that can be backed up or restored.
 */
public class BackupAndRestoreUtils {

    public static boolean isRestoringBackupOrIsResettingApp = false;

    /** Key of the calendar alarm profiles in the backup's settings.json. */
    private static final String KEY_CALENDAR_ALARM_PROFILES = "Calendar alarm profiles";
    /** The same, in backups made before version 0.9.18. */
    private static final String OLD_KEY_CALENDAR_ALARM_PROFILES = "Calendar alert profiles";
    private static final String KEY_MIGHTY_SETTINGS = "Mighty settings";
    /** Key of the calendar alarm log in the backup's settings.json. */
    private static final String KEY_CALENDAR_ALARM_LOG = "Calendar alarm log";
    /** The custom sounds: title, URI on the old phone, and the audio file in the ZIP archive. */
    private static final String KEY_CUSTOM_RINGTONES = "Custom ringtones";
    /** The default alarm sound and the timer sound when they are custom sounds. */
    private static final String KEY_CUSTOM_SOUNDS = "Custom sounds";
    /** List settings other than the visible tabs and timer ids. */
    private static final String KEY_STRING_SET_SETTINGS = "String set settings";
    /** Decimal settings. */
    private static final String KEY_FLOAT_SETTINGS = "Float settings";
    // Stopwatch keys, see StopwatchDAO.
    private static final String STOPWATCH_IDS = "stopwatches_list";
    private static final String STOPWATCH_STATE = "sw_state_";
    private static final String STOPWATCH_START_TIME = "sw_start_time_";
    private static final String STOPWATCH_WALL_CLOCK_TIME = "sw_wall_clock_time_";
    /** Folder of the custom sounds' audio files in the ZIP archive. */
    public static final String RINGTONES_ZIP_DIR = "ringtones/";

    public static boolean appNeedsRestart = false;

    /** What the last restore could not restore, as names (string resources); empty if all is well. */
    public static List<Integer> failedRestoreParts = List.of();

    /**
     * Settings of removed features: the normal alarms (list, editor, per-alarm defaults, exchange)
     * and the screensaver. Older
     * backups still contain them; they are skipped when restoring.
     */
    private static final Set<String> REMOVED_NORMAL_ALARM_SETTINGS = Set.of(
        // The screensaver was removed too.
        "key_screensaver_settings",
        "key_screensaver_clock_style",
        "key_screensaver_clock_dial",
        "key_screensaver_clock_dial_material",
        "key_screensaver_digital_clock_font",
        "key_screensaver_analog_clock_size",
        "key_display_screensaver_clock_seconds",
        "key_screensaver_clock_second_hand",
        "key_display_screensaver_battery",
        "key_screensaver_clock_dynamic_colors",
        "key_screensaver_clock_color_picker",
        "key_screensaver_battery_color_picker",
        "key_screensaver_date_color_picker",
        "key_screensaver_next_alarm_color_picker",
        "key_screensaver_brightness",
        "key_screensaver_digital_clock_font_size",
        "key_screensaver_display_text_uppercase",
        "key_screensaver_digital_clock_in_bold",
        "key_screensaver_digital_clock_in_italic",
        "key_screensaver_battery_in_bold",
        "key_screensaver_battery_in_italic",
        "key_screensaver_date_in_bold",
        "key_screensaver_date_in_italic",
        "key_screensaver_next_alarm_in_bold",
        "key_screensaver_next_alarm_in_italic",
        "key_screensaver_keep_screen_on",
        "key_screensaver_background_image",
        "key_enable_screensaver_blur_effect",
        "key_screensaver_blur_intensity",
        "key_calendar_alert_tab_added",
        "key_swipe_action",
        "key_display_snooze_selector",
        "key_slide_zone_color",
        "key_alarm_button_color",
        "key_snooze_button_color",
        "key_dismiss_title_color",
        "key_snooze_minus_button_color",
        "key_snooze_plus_button_color",
        "key_snooze_minus_symbol_color",
        "key_snooze_plus_symbol_color",
        "key_sample_alarms_seeded",
        "key_material_time_picker_style",
        "key_material_date_picker_style",
        "key_enable_per_alarm_auto_silence",
        "key_auto_silence_duration",
        "key_enable_per_alarm_snooze_duration",
        "key_alarm_snooze_duration",
        "key_enable_per_alarm_missed_repeat_limit",
        "key_repeat_missed_alarm",
        "key_enable_per_alarm_volume_crescendo_duration",
        "key_alarm_volume_crescendo_duration",
        "key_enable_per_alarm_volume",
        "key_sort_alarm",
        "key_display_enabled_alarms_first",
        "key_enable_alarm_fab_long_press",
        "key_week_start",
        "key_display_dismiss_button",
        "key_enable_per_alarm_vibration_pattern",
        "key_enable_alarm_vibrations_by_default",
        "key_turn_on_back_flash_for_triggered_alarm",
        "key_enable_delete_occasional_alarm_by_default",
        "key_mighty_exchange_nudge_syncthing",
        "key_alarm_list_filter_enabled",
        "key_alarm_list_filter_repeating",
        "key_alarm_list_filter_one_shot",
        "key_alarm_list_extra_sort",
        "key_alarm_list_filter_tag_id"
    );

    private static final String NUMBER_OF_CITIES = "number_of_cities";

    /**
     * @return {@code true} for a setting that is neither saved nor restored: settings of removed
     * features and other leftovers that nothing reads any more
     */
    private static boolean isLeftover(String key, int numberOfCities) {
        return REMOVED_NORMAL_ALARM_SETTINGS.contains(key)
            || PreferenceCleanup.isObsolete(key)
            || PreferenceCleanup.isStaleCity(key, numberOfCities);
    }

    /**
     * Read and export values in SharedPreferences to a file.
     */
    public static void settingsToJsonStream(Context context, SharedPreferences prefs, Map<String, ?> settings, OutputStream out)
        throws JSONException, IOException {

        Map<String, Boolean> booleans = new HashMap<>();
        Map<String, String> strings = new HashMap<>();
        Map<String, Integer> ints = new HashMap<>();
        Map<String, Long> longs = new HashMap<>();
        Set<String> timerIds = prefs.getStringSet(TIMER_IDS, Collections.emptySet());
        Set<String> visibleTabs = SettingsDAO.getVisibleTabs(prefs);
        Map<String, String> customSounds = new HashMap<>();
        // Every other list or decimal setting, so a new setting of these types is never left out
        // (the named stopwatches were, before).
        Map<String, Set<String>> stringSets = new HashMap<>();
        Map<String, Float> floats = new HashMap<>();

        final int numberOfCities = prefs.getInt(NUMBER_OF_CITIES, 0);
        for (Map.Entry<String, ?> entry : settings.entrySet()) {
            if (entry.getKey() != null) {
                String key = entry.getKey();
                // Exclude keys from custom ringtones and the selected alarm ringtone as this causes bugs when restoring.
                // Also, exclude keys related to images and fonts from the JSON backup. The physical files for these preferences are saved
                // directly within the ZIP archive.
                // Finally, exclude the essential permissions key, as it reflects the current system state and should not be saved,
                // restored, or reset like other preferences.
                if (isLeftover(key, numberOfCities)
                    || key.equals(RINGTONE_IDS)
                    || key.equals(KEY_GENERAL_FONT)
                    || key.startsWith(RINGTONE_URI)
                    || key.equals(NEXT_RINGTONE_ID)
                    || key.startsWith(RINGTONE_TITLE)
                    || key.equals(KEY_SELECTED_ALARM_RINGTONE_URI)
                    || key.equals(KEY_ALARM_FONT)
                    || key.equals(KEY_ALARM_BACKGROUND_IMAGE)
                    || key.equals(KEY_TIMER_DURATION_FONT)
                    || key.equals(KEY_TIMER_BACKGROUND_IMAGE)
                    || key.equals(KEY_SW_FONT)
                    || key.equals(KEY_DIGITAL_CLOCK_FONT)
                    || key.equals(KEY_ESSENTIAL_PERMISSIONS_GRANTED)) {
                    continue;
                }

                if (entry.getValue() instanceof Boolean) {
                    booleans.put(entry.getKey(), prefs.getBoolean(entry.getKey(), (Boolean) entry.getValue()));
                } else if (entry.getValue() instanceof String) {
                    // Exclude these keys if the URI does not match a system ringtone
                    if (KEY_TIMER_RINGTONE.equals(key) || KEY_DEFAULT_ALARM_RINGTONE.equals(key)) {
                        String value = prefs.getString(key, (String) entry.getValue());
                        Uri uri = Uri.parse(value);
                        if (!RingtoneUtils.isSystemRingtone(uri)) {
                            // A custom sound: saved with the custom sounds below.
                            customSounds.put(key, value);
                            continue;
                        }
                    }

                    strings.put(entry.getKey(), prefs.getString(entry.getKey(), (String) entry.getValue()));
                } else if (entry.getValue() instanceof Integer) {
                    int value = prefs.getInt(entry.getKey(), (Integer) entry.getValue());
                    // Always save the timers in the Reset state
                    if (key.startsWith(STATE)) {
                        value = Timer.State.RESET.getValue();
                    }
                    // A running stopwatch is saved paused, with the time it had before its last start.
                    if (key.startsWith(STOPWATCH_STATE)
                        && value == com.best.deskclock.data.Stopwatch.State.RUNNING.ordinal()) {
                        value = com.best.deskclock.data.Stopwatch.State.PAUSED.ordinal();
                    }

                    ints.put(entry.getKey(), value);
                } else if (entry.getValue() instanceof Long) {
                    // A running stopwatch is saved paused (below); its start times only make
                    // sense on this phone, until its next restart.
                    if (key.startsWith(STOPWATCH_START_TIME) || key.startsWith(STOPWATCH_WALL_CLOCK_TIME)) {
                        continue;
                    }
                    longs.put(entry.getKey(), prefs.getLong(entry.getKey(), (Long) entry.getValue()));
                } else if (entry.getValue() instanceof Float) {
                    floats.put(key, (Float) entry.getValue());
                } else if (entry.getValue() instanceof Set<?> set) {
                    // Visible tabs and timer ids have their own entries, kept for older versions.
                    if (!key.equals(KEY_VISIBLE_TABS) && !key.equals(TIMER_IDS)) {
                        final Set<String> items = new java.util.HashSet<>();
                        for (Object item : set) {
                            items.add(String.valueOf(item));
                        }
                        stringSets.put(key, items);
                    }
                }
            }
        }

        JSONObject jsonObject = new JSONObject();

        // Header
        JSONObject header = new JSONObject();

        header.put("packageName", context.getPackageName());
        header.put("versionName", BuildConfig.VERSION_NAME);
        header.put("versionCode", BuildConfig.VERSION_CODE);
        header.put("backupDate", DateFormat.format("yyyy_MM_dd_HH-mm-ss", new Date()).toString());

        jsonObject.put("Header", header);

        // Convert the Map of booleans to a JSONObject
        jsonObject.put("Boolean settings", convertMapToJsonObject(booleans));

        // Convert the Map of strings to a JSONObject
        jsonObject.put("String settings", convertMapToJsonObject(strings));

        // Convert the Map of integers to a JSONObject
        jsonObject.put("Integer settings", convertMapToJsonObject(ints));

        // Convert the Map of longs to a JSONObject
        jsonObject.put("Long settings", convertMapToJsonObject(longs));

        // Convert the Map of visible tabs to a JSONArray
        jsonObject.put("Visible tabs", new JSONArray(visibleTabs));

        // Convert the Map of timers IDs to a JSONArray
        jsonObject.put("Timers IDs", new JSONArray(timerIds));

        // All other list settings (for example the named stopwatches) and decimal settings.
        final JSONObject sets = new JSONObject();
        for (Map.Entry<String, Set<String>> entry : stringSets.entrySet()) {
            sets.put(entry.getKey(), new JSONArray(entry.getValue()));
        }
        jsonObject.put(KEY_STRING_SET_SETTINGS, sets);
        final JSONObject decimals = new JSONObject();
        for (Map.Entry<String, Float> entry : floats.entrySet()) {
            decimals.put(entry.getKey(), entry.getValue().doubleValue());
        }
        jsonObject.put(KEY_FLOAT_SETTINGS, decimals);

        // Normal alarms were removed from the app: alarms come only from calendar profiles, which
        // are saved below and rebuilt from the calendar after a restore.

        // Mighty settings kept outside the main settings: automatic backup.
        final JSONObject mighty = new JSONObject();
        mighty.put("backup", com.best.deskclock.mighty.backup.JsonBackupManager.exportSettings(context));
        mighty.put("stats", com.best.deskclock.mighty.stats.DeviceStats.exportForBackup(context));
        mighty.put("globalMute", GlobalMuteController.exportForBackup(context));
        jsonObject.put(KEY_MIGHTY_SETTINGS, mighty);

        // Calendar alarm profiles; their alarms are rebuilt from the calendar after a restore.
        jsonObject.put(KEY_CALENDAR_ALARM_PROFILES,
            CalendarProfileRestore.exportProfiles(context.getContentResolver()));

        // Custom sounds, with their audio files in the ZIP archive, so they come back on a new phone.
        final JSONArray ringtones = new JSONArray();
        for (com.best.deskclock.data.CustomRingtone ringtone
            : com.best.deskclock.data.CustomRingtoneDAO.getCustomRingtonesForBackup(prefs)) {
            final JSONObject item = new JSONObject();
            item.put("id", ringtone.getId());
            item.put("title", ringtone.getTitle());
            item.put("uri", String.valueOf(ringtone.getUri()));
            item.put("file", RINGTONES_ZIP_DIR + ringtone.getId());
            ringtones.put(item);
        }
        jsonObject.put(KEY_CUSTOM_RINGTONES, ringtones);
        jsonObject.put(KEY_CUSTOM_SOUNDS, convertMapToJsonObject(customSounds));

        // The alarm log, linked to the profiles above by their id.
        jsonObject.put(KEY_CALENDAR_ALARM_LOG,
            CalendarAlarmLog.export(context));

        out.write(jsonObject.toString(4).getBytes(StandardCharsets.UTF_8));

        out.flush();
    }

    /**
     * Helper method to convert a Map to JSONObject.
     */
    private static JSONObject convertMapToJsonObject(Map<String, ?> map) throws JSONException {
        JSONObject jsonObject = new JSONObject();
        for (Map.Entry<String, ?> entry : map.entrySet()) {
            Object value = entry.getValue();
            if (value instanceof Boolean) {
                jsonObject.put(entry.getKey(), value);
            } else if (value instanceof String) {
                jsonObject.put(entry.getKey(), value);
            } else if (value instanceof Integer) {
                jsonObject.put(entry.getKey(), value);
            } else if (value instanceof Long) {
                jsonObject.put(entry.getKey(), value);
            } else if (value instanceof Set<?> set) {
                if (!set.isEmpty() && set.iterator().next() instanceof String) {
                    jsonObject.put(entry.getKey(), new JSONArray(set));
                } else {
                    LogUtils.w("Expected Set<String>, but got: " + set.getClass().getName());
                }
            }
        }
        return jsonObject;
    }

    /**
     * Checks the sections of a backup's settings.json, so a damaged file is refused before the
     * restore changes anything.
     *
     * @throws JSONException if a settings section is missing or a section is no object or list
     */
    public static void checkStructure(JSONObject json) throws JSONException {
        for (String section : List.of("Boolean settings", "String settings", "Integer settings", "Long settings")) {
            json.getJSONObject(section);
        }
        for (String section : List.of(KEY_STRING_SET_SETTINGS, KEY_FLOAT_SETTINGS, KEY_CUSTOM_SOUNDS,
            KEY_MIGHTY_SETTINGS)) {
            if (!json.isNull(section)) {
                json.getJSONObject(section);
            }
        }
        for (String section : List.of("Visible tabs", "Timers IDs", KEY_CUSTOM_RINGTONES,
            KEY_CALENDAR_ALARM_PROFILES, OLD_KEY_CALENDAR_ALARM_PROFILES, KEY_CALENDAR_ALARM_LOG)) {
            if (!json.isNull(section)) {
                json.getJSONArray(section);
            }
        }
    }

    /**
     * @param type    the type of the backup's section the setting is in
     * @param current the settings of this phone before the restore, for settings that
     *                {@link PreferenceTypes} doesn't know
     * @return {@code true} if the app reads this setting with another type. It must not be stored
     * then: reading it would crash the app.
     */
    private static boolean hasOtherType(String key, Class<?> type, Map<String, ?> current) {
        Class<?> known = PreferenceTypes.typeOf(key);
        if (known == null && current.get(key) != null) {
            known = current.get(key) instanceof Set<?> ? Set.class : current.get(key).getClass();
        }
        return known != null && known != type;
    }

    /**
     * @param ids {@code true} for a list of whole numbers, such as the ids of the timers
     * @return the texts of a list, or {@code null} if something else is in it
     */
    @Nullable
    private static Set<String> readTexts(JSONArray array, boolean ids) {
        final Set<String> texts = new HashSet<>();
        for (int i = 0; i < array.length(); i++) {
            if (!(array.opt(i) instanceof String text)) {
                return null;
            }
            if (ids) {
                try {
                    Integer.parseInt(text);
                } catch (NumberFormatException e) {
                    return null;
                }
            }
            texts.add(text);
        }
        return texts;
    }

    /**
     * @return a part of the settings kept outside the main settings, {@code null} if the backup
     * doesn't have it
     * @throws JSONException if it is damaged
     */
    @Nullable
    private static JSONObject optionalPart(JSONObject parent, String name) throws JSONException {
        return parent.isNull(name) ? null : parent.getJSONObject(name);
    }

    /** @return for example "These parts could not be restored: Statistics, Profiles." */
    public static String getFailedPartsText(Context context, Iterable<Integer> parts) {
        final StringBuilder names = new StringBuilder();
        for (int part : parts) {
            names.append(names.length() == 0 ? "" : ", ").append(context.getString(part));
        }
        return context.getString(R.string.restore_parts_failed, names);
    }

    /**
     * Read and apply values to restore in SharedPreferences.
     *
     * @return the names (string resources) of the parts that could not be restored completely
     */
    @SuppressLint("ApplySharedPref")
    public static Set<Integer> readJson(Context context, SharedPreferences prefs, InputStream inputStream)
        throws IOException, JSONException {

        BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8));
        StringBuilder jsonBuilder = new StringBuilder();
        String line;

        while ((line = reader.readLine()) != null) {
            jsonBuilder.append(line);
        }

        JSONObject jsonObject = new JSONObject(jsonBuilder.toString());
        // Before anything is changed: a broken file must leave everything as it is.
        checkStructure(jsonObject);

        final Set<Integer> failedParts = new LinkedHashSet<>();

        SharedPreferences.Editor editor = prefs.edit();

        // Exclude keys corresponding to custom ringtones and the selected alarm ringtone, as this causes bugs for alarms.
        // Next, exclude keys related to images and fonts because they are not stored in the JSON. They will be updated dynamically later
        // if the corresponding files are found in the ZIP archive.
        // Finally, exclude the essential permissions key, as it reflects the current system state and should not be saved, restored,
        // or reset like other preferences.
        final Map<String, ?> current = prefs.getAll();
        for (Map.Entry<String, ?> entry : current.entrySet()) {
            String key = entry.getKey();

            if (!key.equals(KEY_GENERAL_FONT)
                && !key.startsWith(RINGTONE_URI)
                && !key.equals(RINGTONE_IDS)
                && !key.equals(NEXT_RINGTONE_ID)
                && !key.startsWith(RINGTONE_TITLE)
                && !key.equals(KEY_SELECTED_ALARM_RINGTONE_URI)
                && !key.equals(KEY_ALARM_FONT)
                && !key.equals(KEY_ALARM_BACKGROUND_IMAGE)
                && !key.equals(KEY_TIMER_DURATION_FONT)
                && !key.equals(KEY_TIMER_BACKGROUND_IMAGE)
                && !key.equals(KEY_SW_FONT)
                && !key.equals(KEY_DIGITAL_CLOCK_FONT)
                && !key.equals(KEY_ESSENTIAL_PERMISSIONS_GRANTED)
            ) {
                editor.remove(key);
            }
        }

        // Custom sounds first: they get new URIs on this phone, which the settings and profiles
        // below are moved to.
        final Map<String, String> newSoundUris = restoreCustomRingtones(context, prefs,
            jsonObject.optJSONArray(KEY_CUSTOM_RINGTONES), failedParts);

        // City slots beyond this number are leftovers of a longer list of world clock cities.
        final int numberOfCities = jsonObject.getJSONObject("Integer settings").optInt(NUMBER_OF_CITIES, 0);

        JSONObject booleans = jsonObject.getJSONObject("Boolean settings");
        for (Iterator<String> it = booleans.keys(); it.hasNext(); ) {
            String key = it.next();
            if (isLeftover(key, numberOfCities)) {
                continue;
            }
            final String stored = key;
            key = PreferenceCleanup.currentName(key);
            if (!(booleans.opt(stored) instanceof Boolean)
                || hasOtherType(key, Boolean.class, current)) {
                failedParts.add(R.string.settings);
                continue;
            }
            boolean value = booleans.getBoolean(stored);
            editor.putBoolean(key, value);
        }

        JSONObject strings = jsonObject.getJSONObject("String settings");
        for (Iterator<String> it = strings.keys(); it.hasNext(); ) {
            String key = it.next();
            if (isLeftover(key, numberOfCities)) {
                continue;
            }
            final String stored = key;
            key = PreferenceCleanup.currentName(key);
            if (!(strings.opt(stored) instanceof String)
                || hasOtherType(key, String.class, current)) {
                failedParts.add(R.string.settings);
                continue;
            }
            String value = strings.getString(stored);

            if (isRingtoneKey(key)) {
                if (!isRingtoneAvailable(context, value)) {
                    if (KEY_TIMER_RINGTONE.equals(key)) {
                        editor.putString(key, RingtoneUtils.getResourceUri(context, R.raw.timer_expire).toString());
                    } else if (KEY_DEFAULT_ALARM_RINGTONE.equals(key)) {
                        editor.putString(key, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM).toString());
                    }
                } else {
                    editor.putString(key, value);
                }
            } else {
                editor.putString(key, value);
            }
        }

        JSONObject integers = jsonObject.getJSONObject("Integer settings");
        for (Iterator<String> it = integers.keys(); it.hasNext(); ) {
            String key = it.next();
            if (isLeftover(key, numberOfCities)) {
                continue;
            }
            final String stored = key;
            key = PreferenceCleanup.currentName(key);
            if (!(integers.opt(stored) instanceof Integer)
                || hasOtherType(key, Integer.class, current)) {
                failedParts.add(R.string.settings);
                continue;
            }
            int value = integers.getInt(stored);
            editor.putInt(key, value);
        }

        JSONObject longs = jsonObject.getJSONObject("Long settings");
        for (Iterator<String> it = longs.keys(); it.hasNext(); ) {
            String key = it.next();
            if (isLeftover(key, numberOfCities)) {
                continue;
            }
            final String stored = key;
            key = PreferenceCleanup.currentName(key);
            if (!(longs.opt(stored) instanceof Integer || longs.opt(stored) instanceof Long)
                || hasOtherType(key, Long.class, current)) {
                failedParts.add(R.string.settings);
                continue;
            }
            long value = longs.getLong(stored);
            editor.putLong(key, value);
        }

        for (Map.Entry<String, String> list : Map.of("Visible tabs", KEY_VISIBLE_TABS, "Timers IDs", TIMER_IDS).entrySet()) {
            final JSONArray array = jsonObject.optJSONArray(list.getKey());
            if (array == null) {
                continue;
            }
            final Set<String> values = readTexts(array, TIMER_IDS.equals(list.getValue()));
            if (values == null) {
                failedParts.add(R.string.settings);
            } else {
                editor.putStringSet(list.getValue(), values);
            }
        }

        final JSONObject sets = jsonObject.optJSONObject(KEY_STRING_SET_SETTINGS);
        if (sets != null) {
            for (Iterator<String> it = sets.keys(); it.hasNext(); ) {
                final String stored = it.next();
                if (isLeftover(stored, numberOfCities) || stored.equals(RINGTONE_IDS)) {
                    continue;
                }
                final String key = PreferenceCleanup.currentName(stored);
                final JSONArray array = sets.optJSONArray(stored);
                final Set<String> values = array == null || hasOtherType(key, Set.class, current) ? null
                    : readTexts(array, STOPWATCH_IDS.equals(key) || TIMER_IDS.equals(key));
                if (values == null) {
                    failedParts.add(R.string.settings);
                    continue;
                }
                editor.putStringSet(key, values);
            }
        }

        final JSONObject decimals = jsonObject.optJSONObject(KEY_FLOAT_SETTINGS);
        if (decimals != null) {
            for (Iterator<String> it = decimals.keys(); it.hasNext(); ) {
                final String stored = it.next();
                if (isLeftover(stored, numberOfCities)) {
                    continue;
                }
                final String key = PreferenceCleanup.currentName(stored);
                if (!(decimals.opt(stored) instanceof Number number) || hasOtherType(key, Float.class, current)) {
                    failedParts.add(R.string.settings);
                    continue;
                }
                editor.putFloat(key, number.floatValue());
            }
        }

        final JSONObject customSounds = jsonObject.optJSONObject(KEY_CUSTOM_SOUNDS);
        if (customSounds != null) {
            for (Iterator<String> it = customSounds.keys(); it.hasNext(); ) {
                final String key = it.next();
                if (!isRingtoneKey(key)) {
                    continue;
                }
                final String old = customSounds.optString(key, null);
                final String value = old == null ? null : newSoundUris.getOrDefault(old, old);
                if (value != null && (isSoundChoice(value) || isRingtoneAvailable(context, value))) {
                    editor.putString(key, value);
                }
            }
        }

        // These describe the calendar checks on the phone the backup came from, not this one.
        CalendarAlarmStatus.clearDeviceState(editor);

        editor.commit();
        PreferenceCleanup.cleanUp(prefs);

        final ContentResolver contentResolver = context.getContentResolver();
        // Remove any alarm that wasn't made from a calendar profile
        final List<Alarm> alarms = Alarm.getUserAlarms(contentResolver);
        for (Alarm alarm : alarms) {
            AlarmStateManager.deleteAllInstances(context, alarm.id);
            Alarm.deleteAlarm(contentResolver, alarm.id);
        }

        // Alarms, alarm tags and the alarm exchange in older backups belonged to the normal alarms,
        // which were removed from the app, so they are ignored.

        // Mighty settings kept outside the main settings. Older backups leave them as they are.
        final JSONObject mighty = jsonObject.optJSONObject(KEY_MIGHTY_SETTINGS);
        if (mighty != null) {
            try {
                com.best.deskclock.mighty.backup.JsonBackupManager.restoreSettings(context, optionalPart(mighty, "backup"));
            } catch (Throwable e) {
                LogUtils.e("Could not restore the automatic backup settings", e);
                failedParts.add(R.string.mighty_category_backup);
            }
            try {
                com.best.deskclock.mighty.stats.DeviceStats.restoreFromBackup(context, optionalPart(mighty, "stats"));
            } catch (Throwable e) {
                LogUtils.e("Could not restore the statistics", e);
                failedParts.add(R.string.mighty_category_stats);
            }
            try {
                GlobalMuteController.restoreFromBackup(context,
                    optionalPart(mighty, "globalMute"));
            } catch (Throwable e) {
                LogUtils.e("Could not restore Global mute and Global off", e);
                failedParts.add(R.string.quiet_time_title);
            }
        }

        // Calendar alarm profiles. Backups made before they were included leave them as they are.
        try {
            final JSONArray profiles = jsonObject.has(KEY_CALENDAR_ALARM_PROFILES)
                ? jsonObject.optJSONArray(KEY_CALENDAR_ALARM_PROFILES)
                : jsonObject.optJSONArray(OLD_KEY_CALENDAR_ALARM_PROFILES);
            moveProfileSounds(profiles, newSoundUris);
            if (!CalendarProfileRestore.replaceAll(context,
                profiles,
                jsonObject.optJSONArray(KEY_CALENDAR_ALARM_LOG))) {
                failedParts.add(R.string.deleted_profiles_list_category_title);
            }
        } catch (Throwable e) {
            // Never let the profiles stop the rest of the restore.
            LogUtils.e("Could not restore calendar alarm profiles", e);
            failedParts.add(R.string.deleted_profiles_list_category_title);
        }

        AlarmStateManager.updateNextAlarm(context);
        return failedParts;
    }

    /**
     * Adds the custom sounds of a backup. Each one's audio file comes from the ZIP archive
     * (restored before the settings), or else from its old URI if this phone can still read it.
     * A sound that is already here with the same title and size is used as it is.
     *
     * @return the sounds' URIs in the backup mapped to their URIs on this phone
     */
    @androidx.annotation.VisibleForTesting
    public static Map<String, String> restoreCustomRingtones(Context context, SharedPreferences prefs,
                                                             JSONArray ringtones,
                                                             Set<Integer> failedParts) {
        final Map<String, String> newUris = new HashMap<>();
        if (ringtones == null) {
            return newUris;
        }
        final File restoredDir = new File(context.getFilesDir(), RINGTONES_ZIP_DIR);
        final File soundDir = Utils.getSafeStorageContext(context).getFilesDir();
        for (int i = 0; i < ringtones.length(); i++) {
            final JSONObject item = ringtones.optJSONObject(i);
            if (item == null) {
                continue;
            }
            final String title = item.optString("title", "");
            final String oldUri = item.optString("uri", null);
            final String fileName = item.optString("file", null);
            try {
                final File restored = fileName == null ? null
                    : new File(restoredDir, new File(fileName).getName());
                String newUri = null;
                if (restored != null && restored.isFile()) {
                    final String existing = findCustomRingtone(prefs, title, restored.length());
                    if (existing != null) {
                        newUri = existing;
                    } else {
                        final String safeTitle = title.replaceAll("[^a-zA-Z0-9.\\-]", "_");
                        final File dest = new File(soundDir, safeTitle + "_" + java.util.UUID.randomUUID());
                        try {
                            copyFile(restored, dest);
                        } catch (IOException e) {
                            // Half a sound would only take up space.
                            //noinspection ResultOfMethodCallIgnored
                            dest.delete();
                            throw e;
                        }
                        newUri = Uri.fromFile(dest).toString();
                        com.best.deskclock.data.CustomRingtoneDAO.addRestoredRingtone(prefs, Uri.fromFile(dest), title);
                    }
                } else if (oldUri != null && isRingtoneAvailable(context, oldUri)) {
                    // Same phone: the sound is still there.
                    newUri = findCustomRingtoneByUri(prefs, oldUri) ? oldUri : null;
                    if (newUri == null) {
                        com.best.deskclock.data.CustomRingtoneDAO.addRestoredRingtone(prefs, Uri.parse(oldUri), title);
                        newUri = oldUri;
                    }
                }
                if (newUri == null) {
                    failedParts.add(R.string.restore_part_files);
                }
                if (oldUri != null && newUri != null) {
                    newUris.put(oldUri, newUri);
                }
            } catch (Exception e) {
                LogUtils.e("Could not restore a custom sound", e);
                failedParts.add(R.string.restore_part_files);
            }
        }
        // The copies from the ZIP archive are not needed any more.
        final File[] left = restoredDir.listFiles();
        if (left != null) {
            for (File file : left) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
        }
        //noinspection ResultOfMethodCallIgnored
        restoredDir.delete();
        return newUris;
    }

    /** @return the URI of a custom sound with this title and file size, or {@code null} */
    private static String findCustomRingtone(SharedPreferences prefs, String title, long size) {
        for (com.best.deskclock.data.CustomRingtone ringtone
            : com.best.deskclock.data.CustomRingtoneDAO.getCustomRingtonesForBackup(prefs)) {
            final Uri uri = ringtone.getUri();
            if (title.equals(ringtone.getTitle()) && uri != null && "file".equals(uri.getScheme())
                && uri.getPath() != null && new File(uri.getPath()).length() == size) {
                return uri.toString();
            }
        }
        return null;
    }

    private static boolean findCustomRingtoneByUri(SharedPreferences prefs, String uri) {
        for (com.best.deskclock.data.CustomRingtone ringtone
            : com.best.deskclock.data.CustomRingtoneDAO.getCustomRingtonesForBackup(prefs)) {
            if (uri.equals(String.valueOf(ringtone.getUri()))) {
                return true;
            }
        }
        return false;
    }

    private static void copyFile(File from, File to) throws IOException {
        try (java.io.FileInputStream in = new java.io.FileInputStream(from);
             java.io.FileOutputStream out = new java.io.FileOutputStream(to)) {
            final byte[] buffer = new byte[8192];
            int length;
            while ((length = in.read(buffer)) > 0) {
                out.write(buffer, 0, length);
            }
        }
    }

    /** Points the profiles' sounds to the custom sounds' URIs on this phone. */
    private static void moveProfileSounds(JSONArray profiles, Map<String, String> newUris) {
        if (profiles == null || newUris.isEmpty()) {
            return;
        }
        final String key = com.best.deskclock.provider.CalendarProfile.RINGTONE;
        for (int i = 0; i < profiles.length(); i++) {
            final JSONObject profile = profiles.optJSONObject(i);
            if (profile == null || profile.isNull(key)) {
                continue;
            }
            final String newUri = newUris.get(profile.optString(key));
            if (newUri != null) {
                try {
                    profile.put(key, newUri);
                } catch (JSONException e) {
                    LogUtils.e("Could not move the sound of a profile", e);
                }
            }
        }
    }

    /**
     * @return {@code true} if a key matches a ringtone key. {@code false} otherwise.
     */
    private static boolean isRingtoneKey(String key) {
        return KEY_TIMER_RINGTONE.equals(key) || KEY_DEFAULT_ALARM_RINGTONE.equals(key);
    }

    /** @return {@code true} for Silent, Random and Random custom, which need no audio file */
    private static boolean isSoundChoice(String value) {
        final Uri uri = Uri.parse(value);
        return RingtoneUtils.RINGTONE_SILENT.equals(uri) || RingtoneUtils.isRandomRingtone(uri)
            || RingtoneUtils.isRandomCustomRingtone(uri);
    }

    /**
     * @return {@code true} if a ringtone is available in the device. {@code false} otherwise.
     * Useful when restoring between different devices.
     */
    private static boolean isRingtoneAvailable(Context context, String ringtoneUriString) {
        Uri ringtoneUri = Uri.parse(ringtoneUriString);

        // Check if the URI is of type "content" or "file"
        if ("content".equals(ringtoneUri.getScheme()) || "file".equals(ringtoneUri.getScheme())) {
            try {
                if ("content".equals(ringtoneUri.getScheme())) {
                    // For URI content:// (managed by ContentResolver)
                    try (Cursor cursor = context.getContentResolver().query(ringtoneUri, null, null, null, null)) {
                        if (cursor != null && cursor.moveToFirst()) {
                            int columnIndex = cursor.getColumnIndex(MediaStore.Audio.Media.DATA);

                            if (columnIndex != -1) {
                                String filePath = cursor.getString(columnIndex);
                                File file = new File(filePath);
                                return file.exists();
                            }
                        }
                    }
                } else if ("file".equals(ringtoneUri.getScheme())) {
                    // For URI file:// (local files on the system)
                    String path = ringtoneUri.getPath();
                    if (path != null) {
                        File file = new File(path);
                        return file.exists();
                    }
                }
            } catch (Exception e) {
                LogUtils.e("Error checking ringtone availability", e);
            }
        }

        return false;
    }


    /** Name of the settings file inside a full backup. */
    public static final String BACKUP_JSON_FILE_NAME = "settings.json";

    /**
     * Writes a full backup (settings, calendar alarm profiles and their log, custom sounds, fonts
     * and images) as a ZIP archive. Used by the manual backup in the settings and by the automatic backup, so
     * both can be restored the same way.
     */
    public static void writeFullBackup(Context context, SharedPreferences prefs, OutputStream outputStream)
        throws IOException, JSONException {
        try (java.util.zip.ZipOutputStream zip = new java.util.zip.ZipOutputStream(outputStream)) {
            // The custom sounds' audio first: the restore reads the settings as soon as it meets
            // them, and then needs the sounds.
            for (com.best.deskclock.data.CustomRingtone ringtone
                : com.best.deskclock.data.CustomRingtoneDAO.getCustomRingtonesForBackup(prefs)) {
                appendUriToZip(context, zip, ringtone.getUri(), RINGTONES_ZIP_DIR + ringtone.getId());
            }

            zip.putNextEntry(new java.util.zip.ZipEntry(BACKUP_JSON_FILE_NAME));
            settingsToJsonStream(context, prefs, prefs.getAll(), zip);
            zip.closeEntry();

            appendFileToZip(zip, prefs.getString(KEY_GENERAL_FONT, null));
            appendFileToZip(zip, prefs.getString(KEY_ALARM_FONT, null));
            appendFileToZip(zip, prefs.getString(KEY_ALARM_BACKGROUND_IMAGE, null));
            appendFileToZip(zip, prefs.getString(KEY_TIMER_DURATION_FONT, null));
            appendFileToZip(zip, prefs.getString(KEY_TIMER_BACKGROUND_IMAGE, null));
            appendFileToZip(zip, prefs.getString(KEY_SW_FONT, null));
            appendFileToZip(zip, prefs.getString(KEY_DIGITAL_CLOCK_FONT, null));

            // Files linked in task lists stay on the phone: they are not in the backup. The lists
            // keep their links; on another phone a link shows "file missing" until picked again.
        }
    }

    private static void appendUriToZip(Context context, java.util.zip.ZipOutputStream zip, Uri uri, String name) {
        if (uri == null) {
            return;
        }
        // Read it all first, so a sound that can't be read leaves no broken entry behind.
        final byte[] data;
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            if (in == null) {
                return;
            }
            final java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            final byte[] buffer = new byte[8192];
            int length;
            while ((length = in.read(buffer)) > 0) {
                bytes.write(buffer, 0, length);
            }
            data = bytes.toByteArray();
        } catch (Exception e) {
            LogUtils.w("Custom sound not readable, not in the backup: " + uri);
            return;
        }
        try {
            zip.putNextEntry(new java.util.zip.ZipEntry(name));
            zip.write(data);
            zip.closeEntry();
        } catch (IOException e) {
            LogUtils.e("Could not save the custom sound " + uri, e);
        }
    }

    private static void appendFileToZip(java.util.zip.ZipOutputStream zip, String filePath) throws IOException {
        if (filePath == null) {
            return;
        }
        final File file = new File(filePath);
        appendFileToZip(zip, file, file.getName());
    }

    private static void appendFileToZip(java.util.zip.ZipOutputStream zip, File file, String name) throws IOException {
        if (!file.exists()) {
            return;
        }
        zip.putNextEntry(new java.util.zip.ZipEntry(name));
        try (java.io.FileInputStream in = new java.io.FileInputStream(file)) {
            final byte[] buffer = new byte[4096];
            int length;
            while ((length = in.read(buffer)) > 0) {
                zip.write(buffer, 0, length);
            }
        }
        zip.closeEntry();
    }
}
