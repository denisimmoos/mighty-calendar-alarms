// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.provider;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import com.best.deskclock.mighty.calendar.CalendarWifi;

/**
 * A calendar alarm profile: it watches one device calendar and turns every upcoming event whose
 * title matches {@link #titleRegex} into a fullscreen alarm with the profile's sound settings.
 */
public final class CalendarProfile implements ClockContract.CalendarProfilesColumns {

    public static final long INVALID_ID = -1;

    /** Auto silence value meaning "ring until the user dismisses the alarm". */
    public static final int RING_UNTIL_DISMISSED = -1;

    /** Maximum ring time of a new profile in seconds: 20 minutes. Can be emptied to ring until dismissed. */
    public static final int DEFAULT_MAX_RING_SECONDS = 20 * 60;

    /** Snooze duration value meaning "snooze is disabled". */
    public static final int SNOOZE_DISABLED = -1;

    public static final int DEFAULT_SNOOZE_MINUTES = 5;
    public static final int DEFAULT_SNOOZE_MINUTES_2 = 10;
    public static final int DEFAULT_SNOOZE_MINUTES_3 = 20;
    public static final int MAX_SNOOZE_MINUTES = 999;

    public static final int MIN_VOLUME_PERCENT = 10;
    public static final int MAX_VOLUME_PERCENT = 100;
    public static final int DEFAULT_VOLUME_PERCENT = 100;

    public static final int MIN_LOOKAHEAD_DAYS = 7;
    public static final int MAX_LOOKAHEAD_DAYS = 30;
    public static final int DEFAULT_LOOKAHEAD_DAYS = 7;

    public static final int MIN_VIBRATION_STRENGTH = 10;
    public static final int MAX_VIBRATION_STRENGTH = 100;
    public static final int DEFAULT_VIBRATION_STRENGTH = 100;

    public static final int MIN_OFFSET_MINUTES = 1;
    public static final int MAX_OFFSET_MINUTES = 30 * 24 * 60;
    public static final int DEFAULT_OFFSET_MINUTES = 10;
    public static final int MIN_END_OFFSET_MINUTES = 1;
    public static final int MAX_END_OFFSET_MINUTES = 15;
    public static final int DEFAULT_END_OFFSET_MINUTES = 3;

    /** {@link #allDayMinutes} value meaning all-day events get no alarm. */
    public static final int ALL_DAY_IGNORED = -1;

    /** Titles are cut to this length before matching, which keeps a bad regex from taking long. */
    private static final int MAX_MATCHED_TITLE_LENGTH = 500;
    /** Descriptions are longer than titles; the read budget below still bounds the time. */
    private static final int MAX_MATCHED_DESCRIPTION_LENGTH = 5000;
    /**
     * Characters the regex engine may read for one title before the match is given up. Counting
     * reads instead of clock time gives the same answer on a slow or paused phone. Normal
     * patterns read a few thousand at most; a runaway pattern reaches this in well under a second.
     */
    private static final int MAX_MATCH_READS = 5_000_000;

    private static final String[] QUERY_COLUMNS = {
        _ID,
        NAME,
        ENABLED,
        CALENDAR_ID,
        ACCOUNT_NAME,
        CALENDAR_NAME,
        TITLE_REGEX,
        RINGTONE,
        VOLUME_PERCENT,
        VIBRATE,
        AUTO_SILENCE_DURATION,
        SNOOZE_DURATION,
        MAX_SNOOZE_COUNT,
        DISMISS_METHOD,
        LOOKAHEAD_DAYS,
        FLASH,
        VIBRATE_ONLY,
        VIBRATION_STRENGTH,
        FLASH_ONLY,
        IGNORE_CASE,
        SKIP_DECLINED,
        SKIP_TENTATIVE,
        ALL_DAY_MINUTES,
        CREATED_AT,
        UPDATED_AT,
        SHOW_DETAILS_LOCKED,
        OFFSET_ENABLED,
        OFFSET_MINUTES,
        ESCALATION,
        RING_AT_START,
        WIFI_NETWORKS,
        WIFI_CHECK,
        WIFI_OFF_RINGS,
        RING_AT_END,
        EXTEND_ON_SNOOZE,
        SNOOZE_MINUTES_2,
        SNOOZE_MINUTES_3,
        SORT_ORDER,
        OFF_UNTIL,
        DELETED_AT,
        LOCATION_REGEX,
        DESCRIPTION_REGEX,
        MATCH_ALL,
        RING_BEFORE_END,
        END_OFFSET_MINUTES,
        SILENT_UNTIL,
        VIBRATE_WIFI,
        VIBRATE_WIFI_NETWORKS,
        FLASH_WIFI,
        FLASH_WIFI_NETWORKS,
        MOVE_START_ON_SNOOZE,
        TASKER_ENABLED,
        TASKER_TASK,
        TASKER_WHEN,
        TASKER_ON_SNOOZE,
        TASKER_ON_SNOOZE_RING,
        TASKER_OFF_UNTIL,
        TASK_LIST_ENABLED,
        TASK_LIST_ID,
        TASK_LIST_WHEN,
        TASK_LIST_OFF_UNTIL,
        VIBRATION_PATTERN,
        FOCUS_ENABLED,
        FOCUS_FILTER,
        FOCUS_OFF_UNTIL
    };

    // These must be kept in sync with QUERY_COLUMNS above.
    private static final int ID_INDEX = 0;
    private static final int NAME_INDEX = 1;
    private static final int ENABLED_INDEX = 2;
    private static final int CALENDAR_ID_INDEX = 3;
    private static final int ACCOUNT_NAME_INDEX = 4;
    private static final int CALENDAR_NAME_INDEX = 5;
    private static final int TITLE_REGEX_INDEX = 6;
    private static final int RINGTONE_INDEX = 7;
    private static final int VOLUME_PERCENT_INDEX = 8;
    private static final int VIBRATE_INDEX = 9;
    private static final int AUTO_SILENCE_DURATION_INDEX = 10;
    private static final int SNOOZE_DURATION_INDEX = 11;
    private static final int MAX_SNOOZE_COUNT_INDEX = 12;
    private static final int DISMISS_METHOD_INDEX = 13;
    private static final int LOOKAHEAD_DAYS_INDEX = 14;
    private static final int FLASH_INDEX = 15;
    private static final int VIBRATE_ONLY_INDEX = 16;
    private static final int VIBRATION_STRENGTH_INDEX = 17;
    private static final int FLASH_ONLY_INDEX = 18;
    private static final int IGNORE_CASE_INDEX = 19;
    private static final int SKIP_DECLINED_INDEX = 20;
    private static final int SKIP_TENTATIVE_INDEX = 21;
    private static final int ALL_DAY_MINUTES_INDEX = 22;
    private static final int CREATED_AT_INDEX = 23;
    private static final int UPDATED_AT_INDEX = 24;
    private static final int SHOW_DETAILS_LOCKED_INDEX = 25;
    private static final int OFFSET_ENABLED_INDEX = 26;
    private static final int OFFSET_MINUTES_INDEX = 27;
    private static final int ESCALATION_INDEX = 28;
    private static final int RING_AT_START_INDEX = 29;
    private static final int WIFI_NETWORKS_INDEX = 30;
    private static final int WIFI_CHECK_INDEX = 31;
    private static final int WIFI_OFF_RINGS_INDEX = 32;
    private static final int RING_AT_END_INDEX = 33;
    private static final int EXTEND_ON_SNOOZE_INDEX = 34;
    private static final int SNOOZE_MINUTES_2_INDEX = 35;
    private static final int SNOOZE_MINUTES_3_INDEX = 36;
    private static final int SORT_ORDER_INDEX = 37;
    private static final int OFF_UNTIL_INDEX = 38;
    private static final int DELETED_AT_INDEX = 39;
    private static final int LOCATION_REGEX_INDEX = 40;
    private static final int DESCRIPTION_REGEX_INDEX = 41;
    private static final int MATCH_ALL_INDEX = 42;
    private static final int RING_BEFORE_END_INDEX = 43;
    private static final int END_OFFSET_MINUTES_INDEX = 44;
    private static final int SILENT_UNTIL_INDEX = 45;
    private static final int VIBRATE_WIFI_INDEX = 46;
    private static final int VIBRATE_WIFI_NETWORKS_INDEX = 47;
    private static final int FLASH_WIFI_INDEX = 48;
    private static final int FLASH_WIFI_NETWORKS_INDEX = 49;
    private static final int MOVE_START_ON_SNOOZE_INDEX = 50;
    private static final int TASKER_ENABLED_INDEX = 51;
    private static final int TASKER_TASK_INDEX = 52;
    private static final int TASKER_WHEN_INDEX = 53;
    private static final int TASKER_ON_SNOOZE_INDEX = 54;
    private static final int TASKER_ON_SNOOZE_RING_INDEX = 55;
    private static final int TASKER_OFF_UNTIL_INDEX = 56;
    private static final int TASK_LIST_ENABLED_INDEX = 57;
    private static final int TASK_LIST_ID_INDEX = 58;
    private static final int TASK_LIST_WHEN_INDEX = 59;
    private static final int TASK_LIST_OFF_UNTIL_INDEX = 60;
    private static final int VIBRATION_PATTERN_INDEX = 61;
    private static final int FOCUS_ENABLED_INDEX = 62;
    private static final int FOCUS_FILTER_INDEX = 63;
    private static final int FOCUS_OFF_UNTIL_INDEX = 64;

    /** {@link #focusFilter}: only alarms get through while Focus is on. The default. */
    public static final int FOCUS_ALARMS_ONLY = 0;
    /** {@link #focusFilter}: the phone's own Do Not Disturb exceptions get through. */
    public static final int FOCUS_PRIORITY = 1;

    /** Default of {@link #taskerWhen}: no alarm chosen; every Tasker option starts off. */
    public static final int DEFAULT_TASKER_WHEN = 0;

    public long id;
    public String name;
    public boolean enabled;
    public long calendarId;
    public String accountName;
    public String calendarName;
    public String titleRegex;
    /** Regular expression for the event's place, see {@link #LOCATION_REGEX}. Empty when not used. */
    public String locationRegex;
    /** Regular expression for the event's description. Empty when not used. */
    public String descriptionRegex;
    /**
     * {@code true}: every filled-in filter must match. {@code false} (the default): one matching
     * filter is enough. Empty filters never count.
     */
    public boolean matchAll;
    /** Alarm sound, or {@code null} for the app's default alarm sound. */
    @Nullable
    public Uri ringtone;
    /** Volume in percent of the alarm volume set in the app, see {@link #clampVolumePercent}. */
    public int volumePercent;
    public boolean vibrate;
    /** Maximum ring time in seconds, or {@link #RING_UNTIL_DISMISSED}. */
    public int autoSilenceDuration;
    /** Snooze length in minutes, or {@link #SNOOZE_DISABLED}. */
    public int snoozeDuration;
    /** Maximum number of snoozes, 0 for unlimited. */
    public int maxSnoozeCount;
    public String dismissMethod;
    /** How many days ahead to look for events, {@link #MIN_LOOKAHEAD_DAYS} to {@link #MAX_LOOKAHEAD_DAYS}. */
    public int lookaheadDays;
    /** Blink the camera flashlight while ringing. Off by default. */
    public boolean flash;
    /** Only vibrate, without any sound. Off by default. */
    public boolean vibrateOnly;
    /** Vibration strength in percent, {@link #MIN_VIBRATION_STRENGTH} to {@link #MAX_VIBRATION_STRENGTH}. */
    public int vibrationStrength;
    /** Only blink the flashlight, without sound or vibration. Off by default. */
    public boolean flashOnly;
    /** Match the title regex regardless of upper and lower case. */
    public boolean ignoreCase;
    /** Give no alarm for events the user declined. On by default. */
    public boolean skipDeclined;
    /** Give no alarm for events the user answered "maybe" to. */
    public boolean skipTentative;
    /** Shows the event's description and place on the alarm screen also while the phone is locked. */
    public boolean showDetailsLocked;
    /** Rings {@link #offsetMinutes} before the event starts. Off by default. */
    public boolean offsetEnabled;
    /** Minutes before the event, {@link #MIN_OFFSET_MINUTES} to {@link #MAX_OFFSET_MINUTES}. */
    public int offsetMinutes;
    /** Starts quietly, then gets louder and vibrates stronger. Off by default. */
    public boolean escalation;
    /** With an offset, also rings again when the event starts. On by default. */
    public boolean ringAtStart;
    /**
     * Wi-Fi networks to ring near, see {@link CalendarWifi}.
     * Empty to ring anywhere.
     */
    public String wifiNetworks;
    /** Only rings near one of the {@link #wifiNetworks}. Off by default. */
    public boolean wifiCheck;
    /** With the Wi-Fi check, rings anyway while the phone's Wi-Fi is turned off. Off by default. */
    public boolean wifiOffRings;
    /** Also rings when the event ends. Off by default. */
    public boolean ringAtEnd;
    /** Snoozing the alarm at the end extends the calendar event. Off by default. */
    public boolean extendOnSnooze;
    /**
     * Also rings {@link #endOffsetMinutes} before the event ends. Off by default. Never stored
     * together with {@link #extendOnSnooze}: that one wins.
     */
    public boolean ringBeforeEnd;
    /** Minutes before the end, {@link #MIN_END_OFFSET_MINUTES} to {@link #MAX_END_OFFSET_MINUTES}. */
    public int endOffsetMinutes;
    /** Place in the list; the profile higher up rings when several match an event. */
    public int sortOrder;
    /**
     * Switched off until this time (milliseconds since the epoch), then on again by itself.
     * 0 when not paused. Only set while {@link #enabled} is false.
     */
    public long offUntil;
    /**
     * Rings silently (no sound, only vibration) until this time (milliseconds since the epoch),
     * {@link #SILENT_FOREVER} until the user turns the sound back on, 0 when not silenced (#36).
     */
    public long silentUntil;
    /** Near one of {@link #vibrateWifiNetworks}: vibrate without sound (#35). Off by default. */
    public boolean vibrateWifi;
    /** JSON list of Wi-Fi networks, see {@link com.best.deskclock.mighty.calendar.CalendarWifi}. */
    public String vibrateWifiNetworks = "";
    /** Near one of {@link #flashWifiNetworks}: blink the flashlight without sound (#35). Off by default. */
    public boolean flashWifi;
    /** JSON list of Wi-Fi networks, see {@link com.best.deskclock.mighty.calendar.CalendarWifi}. */
    public String flashWifiNetworks = "";
    /**
     * Snoozing the alarm at the start past the event's start moves the start in the calendar to
     * when the alarm rings again; the end only moves if the new start passes it. Only for the
     * user's own events. Off by default.
     */
    public boolean moveStartOnSnooze;
    /** Starts {@link #taskerTask} in Tasker when the alarm rings (#77). Off by default. */
    public boolean taskerEnabled;
    /** The Tasker task's name, empty when none was picked. */
    public String taskerTask = "";
    /** Bit mask of the alarms that start the task, see {@link #TASKER_WHEN}. */
    public int taskerWhen = DEFAULT_TASKER_WHEN;
    /** The task also starts when one of those alarms is snoozed. */
    public boolean taskerOnSnooze;
    /** The task also starts when a snoozed one of those alarms rings again. */
    public boolean taskerOnSnoozeRing;
    /** While {@link #taskerEnabled} is off: when it is on again by itself, 0 for never. */
    public long taskerOffUntil;
    /** Shows the task list {@link #taskListId} when the alarm rings. Off by default. */
    public boolean taskListEnabled;
    /** Id of the task list in Settings > Task lists, 0 when none was picked. */
    public long taskListId;
    /** Bit mask of the alarms that show the list, the WHEN_ bits of {@link #TASKER_WHEN}. */
    public int taskListWhen;
    /** While {@link #taskListEnabled} is off: when it is on again by itself, 0 for never. */
    public long taskListOffUntil;
    /**
     * Vibration pattern key (see Settings &gt; Alarms &gt; Vibration pattern), or empty to use that
     * setting. New and existing profiles start empty.
     */
    public String vibrationPattern = "";
    /** Focus: Do Not Disturb during each matching event (#112). Off by default. */
    public boolean focusEnabled;
    /** What gets through while Focus is on: {@link #FOCUS_ALARMS_ONLY} or {@link #FOCUS_PRIORITY}. */
    public int focusFilter = FOCUS_ALARMS_ONLY;
    /** While {@link #focusEnabled} is off: when it is on again by itself, 0 for never. */
    public long focusOffUntil;
    /**
     * When the profile was deleted (milliseconds since the epoch), 0 if it is not. A deleted
     * profile stays in Settings > Deleted profiles until it is restored or deleted permanently.
     */
    public long deletedAt;
    /** Second and third snooze length in minutes; the first is {@link #snoozeDuration}. */
    public int snoozeMinutes2;
    public int snoozeMinutes3;
    /** Time of day for all-day events in minutes after midnight, or {@link #ALL_DAY_IGNORED}. */
    public int allDayMinutes;
    public long createdAt;
    public long updatedAt;

    public CalendarProfile() {
        id = INVALID_ID;
        name = "";
        enabled = true;
        calendarId = -1;
        accountName = "";
        calendarName = "";
        titleRegex = "^Alarm:";
        locationRegex = "";
        descriptionRegex = "";
        matchAll = false;
        ringtone = null;
        volumePercent = DEFAULT_VOLUME_PERCENT;
        vibrate = true;
        autoSilenceDuration = DEFAULT_MAX_RING_SECONDS;
        snoozeDuration = DEFAULT_SNOOZE_MINUTES;
        maxSnoozeCount = 0;
        dismissMethod = DISMISS_METHOD_DEFAULT;
        lookaheadDays = DEFAULT_LOOKAHEAD_DAYS;
        flash = false;
        vibrateOnly = false;
        vibrationStrength = DEFAULT_VIBRATION_STRENGTH;
        flashOnly = false;
        ignoreCase = false;
        skipDeclined = true;
        skipTentative = false;
        allDayMinutes = ALL_DAY_IGNORED;
        showDetailsLocked = true;
        offsetEnabled = false;
        offsetMinutes = DEFAULT_OFFSET_MINUTES;
        escalation = false;
        ringAtStart = true;
        wifiNetworks = "";
        wifiCheck = false;
        wifiOffRings = false;
        ringAtEnd = false;
        extendOnSnooze = false;
        moveStartOnSnooze = false;
        ringBeforeEnd = false;
        endOffsetMinutes = DEFAULT_END_OFFSET_MINUTES;
        snoozeMinutes2 = DEFAULT_SNOOZE_MINUTES_2;
        snoozeMinutes3 = DEFAULT_SNOOZE_MINUTES_3;
        final long now = System.currentTimeMillis();
        createdAt = now;
        updatedAt = now;
    }

    public CalendarProfile(Cursor c) {
        id = c.getLong(ID_INDEX);
        name = c.getString(NAME_INDEX);
        enabled = c.getInt(ENABLED_INDEX) == 1;
        calendarId = c.getLong(CALENDAR_ID_INDEX);
        accountName = c.getString(ACCOUNT_NAME_INDEX);
        calendarName = c.getString(CALENDAR_NAME_INDEX);
        titleRegex = c.getString(TITLE_REGEX_INDEX);
        ringtone = c.isNull(RINGTONE_INDEX) ? null : Uri.parse(c.getString(RINGTONE_INDEX));
        volumePercent = clampVolumePercent(c.getInt(VOLUME_PERCENT_INDEX));
        vibrate = c.getInt(VIBRATE_INDEX) == 1;
        autoSilenceDuration = c.getInt(AUTO_SILENCE_DURATION_INDEX);
        snoozeDuration = c.getInt(SNOOZE_DURATION_INDEX);
        maxSnoozeCount = c.getInt(MAX_SNOOZE_COUNT_INDEX);
        dismissMethod = c.getString(DISMISS_METHOD_INDEX);
        lookaheadDays = clampLookaheadDays(c.getInt(LOOKAHEAD_DAYS_INDEX));
        flash = c.getInt(FLASH_INDEX) == 1;
        vibrateOnly = c.getInt(VIBRATE_ONLY_INDEX) == 1;
        vibrationStrength = clampVibrationStrength(c.getInt(VIBRATION_STRENGTH_INDEX));
        flashOnly = c.getInt(FLASH_ONLY_INDEX) == 1;
        ignoreCase = c.getInt(IGNORE_CASE_INDEX) == 1;
        skipDeclined = c.getInt(SKIP_DECLINED_INDEX) == 1;
        skipTentative = c.getInt(SKIP_TENTATIVE_INDEX) == 1;
        allDayMinutes = c.getInt(ALL_DAY_MINUTES_INDEX);
        createdAt = c.getLong(CREATED_AT_INDEX);
        updatedAt = c.getLong(UPDATED_AT_INDEX);
        showDetailsLocked = c.getInt(SHOW_DETAILS_LOCKED_INDEX) == 1;
        offsetEnabled = c.getInt(OFFSET_ENABLED_INDEX) == 1;
        offsetMinutes = clampOffsetMinutes(c.getInt(OFFSET_MINUTES_INDEX));
        escalation = c.getInt(ESCALATION_INDEX) == 1;
        ringAtStart = c.getInt(RING_AT_START_INDEX) == 1;
        wifiNetworks = c.isNull(WIFI_NETWORKS_INDEX) ? "" : c.getString(WIFI_NETWORKS_INDEX);
        wifiCheck = c.getInt(WIFI_CHECK_INDEX) == 1;
        wifiOffRings = c.getInt(WIFI_OFF_RINGS_INDEX) == 1;
        ringAtEnd = c.getInt(RING_AT_END_INDEX) == 1;
        extendOnSnooze = c.getInt(EXTEND_ON_SNOOZE_INDEX) == 1;
        snoozeMinutes2 = c.getInt(SNOOZE_MINUTES_2_INDEX);
        snoozeMinutes3 = c.getInt(SNOOZE_MINUTES_3_INDEX);
        sortOrder = c.getInt(SORT_ORDER_INDEX);
        offUntil = enabled ? 0 : Math.max(0, c.getLong(OFF_UNTIL_INDEX));
        deletedAt = Math.max(0, c.getLong(DELETED_AT_INDEX));
        locationRegex = c.isNull(LOCATION_REGEX_INDEX) ? "" : c.getString(LOCATION_REGEX_INDEX);
        descriptionRegex = c.isNull(DESCRIPTION_REGEX_INDEX) ? "" : c.getString(DESCRIPTION_REGEX_INDEX);
        matchAll = c.getInt(MATCH_ALL_INDEX) == 1;
        moveStartOnSnooze = c.getInt(MOVE_START_ON_SNOOZE_INDEX) == 1;
        ringBeforeEnd = c.getInt(RING_BEFORE_END_INDEX) == 1 && !extendOnSnooze && !moveStartOnSnooze;
        endOffsetMinutes = clampEndOffsetMinutes(c.getInt(END_OFFSET_MINUTES_INDEX));
        silentUntil = Math.max(SILENT_FOREVER, c.getLong(SILENT_UNTIL_INDEX));
        vibrateWifi = c.getInt(VIBRATE_WIFI_INDEX) == 1;
        vibrateWifiNetworks = c.isNull(VIBRATE_WIFI_NETWORKS_INDEX) ? "" : c.getString(VIBRATE_WIFI_NETWORKS_INDEX);
        flashWifi = c.getInt(FLASH_WIFI_INDEX) == 1;
        flashWifiNetworks = c.isNull(FLASH_WIFI_NETWORKS_INDEX) ? "" : c.getString(FLASH_WIFI_NETWORKS_INDEX);
        taskerEnabled = c.getInt(TASKER_ENABLED_INDEX) == 1;
        taskerTask = c.isNull(TASKER_TASK_INDEX) ? "" : c.getString(TASKER_TASK_INDEX);
        taskerWhen = c.getInt(TASKER_WHEN_INDEX);
        taskerOnSnooze = c.getInt(TASKER_ON_SNOOZE_INDEX) == 1;
        taskerOnSnoozeRing = c.getInt(TASKER_ON_SNOOZE_RING_INDEX) == 1;
        taskerOffUntil = taskerEnabled ? 0 : Math.max(0, c.getLong(TASKER_OFF_UNTIL_INDEX));
        taskListEnabled = c.getInt(TASK_LIST_ENABLED_INDEX) == 1;
        taskListId = c.getLong(TASK_LIST_ID_INDEX);
        taskListWhen = c.getInt(TASK_LIST_WHEN_INDEX);
        taskListOffUntil = taskListEnabled ? 0 : Math.max(0, c.getLong(TASK_LIST_OFF_UNTIL_INDEX));
        vibrationPattern = c.isNull(VIBRATION_PATTERN_INDEX) ? "" : c.getString(VIBRATION_PATTERN_INDEX);
        focusEnabled = c.getInt(FOCUS_ENABLED_INDEX) == 1;
        focusFilter = c.getInt(FOCUS_FILTER_INDEX) == FOCUS_PRIORITY ? FOCUS_PRIORITY : FOCUS_ALARMS_ONLY;
        focusOffUntil = focusEnabled ? 0 : Math.max(0, c.getLong(FOCUS_OFF_UNTIL_INDEX));
    }

    /**
     * @return {@code true} if the profile turns on Focus now: switched on, or switched off until
     * a time that has passed.
     */
    public boolean isFocusOn(long now) {
        return focusEnabled || (focusOffUntil > 0 && now >= focusOffUntil);
    }

    /**
     * @return {@code true} if the profile shows its task list now: switched on, or switched off
     * until a time that has passed. Does not say whether a list was picked.
     */
    public boolean isTaskListOn(long now) {
        return taskListEnabled || (taskListOffUntil > 0 && now >= taskListOffUntil);
    }

    /**
     * @return {@code true} if the profile starts its Tasker task now: switched on, or switched
     * off until a time that has passed. Does not say whether a task was picked.
     */
    public boolean isTaskerOn(long now) {
        return taskerEnabled || (taskerOffUntil > 0 && now >= taskerOffUntil);
    }

    /** @return {@code true} if the profile is in Settings > Deleted profiles. */
    public boolean isDeleted() {
        return deletedAt > 0;
    }

    /** {@link #silentUntil} for a silence that lasts until the user turns the sound back on. */
    public static final long SILENT_FOREVER = -1;

    /**
     * @return {@code true} if the profile rings without sound anyway (vibrate only, flash only or
     * the silent ringtone): the card shows no bell (#36).
     */
    public boolean hasNoSound() {
        return flashOnly || vibrateOnly || com.best.deskclock.utils.RingtoneUtils.RINGTONE_SILENT.equals(ringtone);
    }

    /** @return {@code true} if the profile's alarms ring silently at {@code now} (#36). */
    public boolean isSilent(long now) {
        return silentUntil == SILENT_FOREVER || silentUntil > now;
    }

    /** @return {@code true} if the profile's alarms ring silently until a set time. */
    public boolean isSilentUntil() {
        return silentUntil > 0;
    }

    /** @return {@code true} if the profile is switched off until a set time. */
    public boolean isPaused() {
        return !enabled && offUntil > 0;
    }

    public ContentValues createContentValues() {
        final ContentValues values = new ContentValues(QUERY_COLUMNS.length);
        if (id != INVALID_ID) {
            values.put(_ID, id);
        }
        values.put(NAME, name == null ? "" : name);
        values.put(ENABLED, enabled ? 1 : 0);
        values.put(CALENDAR_ID, calendarId);
        values.put(ACCOUNT_NAME, accountName == null ? "" : accountName);
        values.put(CALENDAR_NAME, calendarName == null ? "" : calendarName);
        values.put(TITLE_REGEX, titleRegex == null ? "" : titleRegex);
        if (ringtone == null) {
            values.putNull(RINGTONE);
        } else {
            values.put(RINGTONE, ringtone.toString());
        }
        values.put(VOLUME_PERCENT, clampVolumePercent(volumePercent));
        values.put(VIBRATE, vibrate ? 1 : 0);
        values.put(AUTO_SILENCE_DURATION, autoSilenceDuration);
        values.put(SNOOZE_DURATION, snoozeDuration);
        values.put(MAX_SNOOZE_COUNT, maxSnoozeCount);
        values.put(DISMISS_METHOD, dismissMethod == null ? DISMISS_METHOD_DEFAULT : dismissMethod);
        values.put(LOOKAHEAD_DAYS, clampLookaheadDays(lookaheadDays));
        values.put(FLASH, flash ? 1 : 0);
        values.put(VIBRATE_ONLY, vibrateOnly ? 1 : 0);
        values.put(VIBRATION_STRENGTH, clampVibrationStrength(vibrationStrength));
        values.put(FLASH_ONLY, flashOnly ? 1 : 0);
        values.put(IGNORE_CASE, ignoreCase ? 1 : 0);
        values.put(SKIP_DECLINED, skipDeclined ? 1 : 0);
        values.put(SKIP_TENTATIVE, skipTentative ? 1 : 0);
        values.put(ALL_DAY_MINUTES, allDayMinutes);
        values.put(SHOW_DETAILS_LOCKED, showDetailsLocked ? 1 : 0);
        values.put(OFFSET_ENABLED, offsetEnabled ? 1 : 0);
        values.put(OFFSET_MINUTES, clampOffsetMinutes(offsetMinutes));
        values.put(ESCALATION, escalation ? 1 : 0);
        values.put(RING_AT_START, ringAtStart ? 1 : 0);
        values.put(WIFI_NETWORKS, wifiNetworks == null ? "" : wifiNetworks);
        values.put(WIFI_CHECK, wifiCheck ? 1 : 0);
        values.put(WIFI_OFF_RINGS, wifiOffRings ? 1 : 0);
        values.put(RING_AT_END, ringAtEnd ? 1 : 0);
        values.put(EXTEND_ON_SNOOZE, extendOnSnooze ? 1 : 0);
        values.put(SNOOZE_MINUTES_2, snoozeMinutes2);
        values.put(SNOOZE_MINUTES_3, snoozeMinutes3);
        values.put(SORT_ORDER, sortOrder);
        // Switching a profile on, in any way, ends its pause.
        values.put(OFF_UNTIL, enabled ? 0 : Math.max(0, offUntil));
        values.put(SILENT_UNTIL, Math.max(SILENT_FOREVER, silentUntil));
        values.put(VIBRATE_WIFI, vibrateWifi ? 1 : 0);
        values.put(VIBRATE_WIFI_NETWORKS, vibrateWifiNetworks == null ? "" : vibrateWifiNetworks);
        values.put(FLASH_WIFI, flashWifi ? 1 : 0);
        values.put(FLASH_WIFI_NETWORKS, flashWifiNetworks == null ? "" : flashWifiNetworks);
        values.put(MOVE_START_ON_SNOOZE, moveStartOnSnooze ? 1 : 0);
        values.put(TASKER_ENABLED, taskerEnabled ? 1 : 0);
        values.put(TASKER_TASK, taskerTask == null ? "" : taskerTask);
        values.put(TASKER_WHEN, taskerWhen);
        values.put(TASKER_ON_SNOOZE, taskerOnSnooze ? 1 : 0);
        values.put(TASKER_ON_SNOOZE_RING, taskerOnSnoozeRing ? 1 : 0);
        // Switching the task on ends its "Off until".
        values.put(TASKER_OFF_UNTIL, taskerEnabled ? 0 : Math.max(0, taskerOffUntil));
        values.put(TASK_LIST_ENABLED, taskListEnabled ? 1 : 0);
        values.put(TASK_LIST_ID, Math.max(0, taskListId));
        values.put(TASK_LIST_WHEN, taskListWhen);
        values.put(TASK_LIST_OFF_UNTIL, taskListEnabled ? 0 : Math.max(0, taskListOffUntil));
        values.put(VIBRATION_PATTERN, vibrationPattern == null ? "" : vibrationPattern);
        values.put(FOCUS_ENABLED, focusEnabled ? 1 : 0);
        values.put(FOCUS_FILTER, focusFilter == FOCUS_PRIORITY ? FOCUS_PRIORITY : FOCUS_ALARMS_ONLY);
        values.put(FOCUS_OFF_UNTIL, focusEnabled ? 0 : Math.max(0, focusOffUntil));
        values.put(DELETED_AT, Math.max(0, deletedAt));
        values.put(LOCATION_REGEX, locationRegex == null ? "" : locationRegex);
        values.put(DESCRIPTION_REGEX, descriptionRegex == null ? "" : descriptionRegex);
        values.put(MATCH_ALL, matchAll ? 1 : 0);
        // "Ring before the end" is off while extending or moving the start on snooze.
        values.put(RING_BEFORE_END, ringBeforeEnd && !extendOnSnooze && !moveStartOnSnooze ? 1 : 0);
        values.put(END_OFFSET_MINUTES, clampEndOffsetMinutes(endOffsetMinutes));
        values.put(CREATED_AT, createdAt);
        values.put(UPDATED_AT, updatedAt);
        return values;
    }

    /**
     * @return the compiled title pattern, or {@code null} if the regex is empty or invalid.
     */
    @Nullable
    public Pattern compileTitlePattern() {
        return compileTitlePattern(titleRegex, ignoreCase);
    }

    @Nullable
    public static Pattern compileTitlePattern(String regex) {
        return compileTitlePattern(regex, false);
    }

    @Nullable
    public static Pattern compileTitlePattern(String regex, boolean ignoreCase) {
        if (TextUtils.isEmpty(regex)) {
            return null;
        }
        try {
            return ignoreCase
                ? Pattern.compile(regex, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE)
                : Pattern.compile(regex);
        } catch (PatternSyntaxException e) {
            return null;
        }
    }

    /** @return {@code true} if the profile filters by the event description, which must then be read */
    public boolean usesDescriptionFilter() {
        return !TextUtils.isEmpty(descriptionRegex);
    }

    /** @return the profile's title, location and description filters, ready to match events. */
    @NonNull
    public EventFilter compileFilter() {
        return new EventFilter(this);
    }

    /**
     * The title, location and description filters of a profile. A filter that is empty doesn't
     * count. With "one filter is enough" (the default) an event matches if any filled-in filter
     * matches; with {@link #matchAll} every filled-in filter must match. A profile without any
     * filter matches no event, and a filter that is not a valid regular expression never matches.
     */
    public static final class EventFilter {
        private final boolean mUsesTitle;
        private final boolean mUsesLocation;
        private final boolean mUsesDescription;
        @Nullable
        private final Pattern mTitle;
        @Nullable
        private final Pattern mLocation;
        @Nullable
        private final Pattern mDescription;
        private final boolean mMatchAll;

        EventFilter(CalendarProfile profile) {
            mUsesTitle = !TextUtils.isEmpty(profile.titleRegex);
            mUsesLocation = !TextUtils.isEmpty(profile.locationRegex);
            mUsesDescription = !TextUtils.isEmpty(profile.descriptionRegex);
            mTitle = compileTitlePattern(profile.titleRegex, profile.ignoreCase);
            mLocation = compileTitlePattern(profile.locationRegex, profile.ignoreCase);
            mDescription = compileTitlePattern(profile.descriptionRegex, profile.ignoreCase);
            mMatchAll = profile.matchAll;
        }

        /** @return whether the event's place is needed to match; reading rooms costs a query. */
        public boolean usesLocation() {
            return mUsesLocation;
        }

        /** @return {@code true} if only the title filter is filled in, as before the other filters. */
        public boolean usesOnlyTitle() {
            return !mUsesLocation && !mUsesDescription;
        }

        /**
         * @param location    the event's place, {@code null} if unknown
         * @param description the event's description, {@code null} if unknown
         * @return whether the event matches, or {@code null} if that is unknown: a regex gave up
         * (catastrophic backtracking) or the place or description could not be read, and the
         * other filters don't settle it.
         */
        @Nullable
        public Boolean match(@Nullable String title, @Nullable String location, @Nullable String description) {
            // Counts of matched, failed and unknown filters.
            final int[] counts = new int[3];
            if (mUsesTitle) {
                count(counts, mTitle == null ? Boolean.FALSE
                    : matchText(mTitle, title, MAX_MATCHED_TITLE_LENGTH));
            }
            if (mUsesLocation) {
                count(counts, mLocation == null ? Boolean.FALSE
                    : location == null ? null : matchText(mLocation, location, MAX_MATCHED_TITLE_LENGTH));
            }
            if (mUsesDescription) {
                count(counts, mDescription == null ? Boolean.FALSE
                    : description == null ? null : matchText(mDescription, description, MAX_MATCHED_DESCRIPTION_LENGTH));
            }
            final int matched = counts[0];
            final int failed = counts[1];
            final int unknown = counts[2];
            if (matched + failed + unknown == 0) {
                return false;
            }
            if (mMatchAll) {
                return failed > 0 ? Boolean.FALSE : unknown > 0 ? null : Boolean.TRUE;
            }
            return matched > 0 ? Boolean.TRUE : unknown > 0 ? null : Boolean.FALSE;
        }

        private static void count(int[] counts, @Nullable Boolean result) {
            counts[result == null ? 2 : result ? 0 : 1]++;
        }

        /** @return {@code true} only if the event surely matches. */
        public boolean matches(@Nullable String title, @Nullable String location, @Nullable String description) {
            return Boolean.TRUE.equals(match(title, location, description));
        }
    }


    /**
     * @return {@code true} if the pattern finds a match in the event title, with the same length
     * and time limits as a profile's title regex (a task list's regex coupling uses it)
     */
    public static boolean titleMatches(@NonNull Pattern pattern, @Nullable String title) {
        return Boolean.TRUE.equals(matchText(pattern, title, MAX_MATCHED_TITLE_LENGTH));
    }

    @Nullable
    private static Boolean matchText(@NonNull Pattern pattern, @Nullable String text, int maxLength) {
        if (text == null) {
            return false;
        }
        final String cut = text.length() > maxLength ? text.substring(0, maxLength) : text;
        try {
            return pattern.matcher(new BudgetCharSequence(cut, new int[]{MAX_MATCH_READS})).find();
        } catch (MatchTimeoutException e) {
            return null;
        }
    }

    private static final class MatchTimeoutException extends RuntimeException {
    }

    /**
     * Gives up once the regex engine has read too many characters. The engine reads characters all
     * the time, so this stops even a runaway match. The budget is shared with sub-sequences.
     */
    private static final class BudgetCharSequence implements CharSequence {
        private final CharSequence mText;
        private final int[] mReadsLeft;

        BudgetCharSequence(CharSequence text, int[] readsLeft) {
            mText = text;
            mReadsLeft = readsLeft;
        }

        @Override
        public char charAt(int index) {
            if (--mReadsLeft[0] < 0) {
                throw new MatchTimeoutException();
            }
            return mText.charAt(index);
        }

        @Override
        public int length() {
            return mText.length();
        }

        @NonNull
        @Override
        public CharSequence subSequence(int start, int end) {
            return new BudgetCharSequence(mText.subSequence(start, end), mReadsLeft);
        }

        @NonNull
        @Override
        public String toString() {
            return mText.toString();
        }
    }

    /** @return the percent brought into 10 to 100, rounded to a step of 10. */
    public static int clampVolumePercent(int percent) {
        final int rounded = Math.round(percent / 10f) * 10;
        return Math.max(MIN_VOLUME_PERCENT, Math.min(MAX_VOLUME_PERCENT, rounded));
    }

    /**
     * @return the percent for an old profile volume given in absolute steps of {@code maxSteps}.
     */
    public static int volumePercentFromSteps(int steps, int maxSteps) {
        return clampVolumePercent(Math.round(steps * 100f / Math.max(1, maxSteps)));
    }

    /**
     * @return the alarm stream volume to ring at: the profile's percent of the alarm volume set in
     * the app. A profile with sound never rings fully silent, so it rings at least at step 1.
     */
    public static int effectiveVolume(int masterVolume, int percent, int maxVolume) {
        final int volume = Math.round(Math.max(0, masterVolume) * clampVolumePercent(percent) / 100f);
        return Math.max(1, Math.min(maxVolume, volume));
    }

    public static int clampVibrationStrength(int percent) {
        return Math.max(MIN_VIBRATION_STRENGTH, Math.min(MAX_VIBRATION_STRENGTH, percent));
    }

    public static int clampEndOffsetMinutes(int minutes) {
        return Math.max(MIN_END_OFFSET_MINUTES, Math.min(MAX_END_OFFSET_MINUTES, minutes));
    }

    /** @return how many milliseconds before the end of an event it rings, 0 if it doesn't. */
    public long getEndOffsetMillis() {
        return ringBeforeEnd && !extendOnSnooze && !moveStartOnSnooze
            ? clampEndOffsetMinutes(endOffsetMinutes) * 60_000L : 0L;
    }

    public static int clampOffsetMinutes(int minutes) {
        return Math.max(MIN_OFFSET_MINUTES, Math.min(MAX_OFFSET_MINUTES, minutes));
    }

    /**
     * @return {@code true} if the profile rings before the event and again at its start.
     */
    public boolean ringsEarlyAndAtStart() {
        return offsetEnabled && ringAtStart;
    }

    /**
     * @return the three snooze lengths in minutes, each longer than the one before, or an empty
     * array if the profile doesn't snooze. Lengths stored out of order (for example from before
     * there were three) are moved up so the order holds.
     */
    public int[] getSnoozeChoices() {
        if (snoozeDuration == SNOOZE_DISABLED || snoozeDuration <= 0) {
            return new int[0];
        }
        final int first = Math.min(snoozeDuration, MAX_SNOOZE_MINUTES - 2);
        int second = snoozeMinutes2 > first ? snoozeMinutes2 : first * 2;
        second = Math.max(first + 1, Math.min(second, MAX_SNOOZE_MINUTES - 1));
        int third = snoozeMinutes3 > second ? snoozeMinutes3 : second * 2;
        third = Math.max(second + 1, Math.min(third, MAX_SNOOZE_MINUTES));
        return new int[]{first, second, third};
    }

    /**
     * @return {@code true} if the three snooze lengths are each longer than the one before.
     */
    public static boolean isSnoozeOrderValid(int first, int second, int third) {
        return first > 0 && first < second && second < third && third <= MAX_SNOOZE_MINUTES;
    }

    /**
     * @return how many milliseconds before the event the alarm rings, 0 without an offset.
     */
    public long getOffsetMillis() {
        return offsetEnabled ? clampOffsetMinutes(offsetMinutes) * 60_000L : 0L;
    }

    /**
     * Always added to the chosen look-ahead: an event exactly at its edge, for example one that
     * rings 30 days before, is already known half a day earlier and can't be missed between two
     * checks.
     */
    public static final long LOOKAHEAD_MARGIN_MS = 12L * 60 * 60 * 1000;

    /** @return how far ahead the calendar is read: the chosen days plus {@link #LOOKAHEAD_MARGIN_MS} */
    public long getLookaheadMillis() {
        return java.util.concurrent.TimeUnit.DAYS.toMillis(clampLookaheadDays(lookaheadDays)) + LOOKAHEAD_MARGIN_MS;
    }

    public static int clampLookaheadDays(int days) {
        return Math.max(MIN_LOOKAHEAD_DAYS, Math.min(MAX_LOOKAHEAD_DAYS, days));
    }

    public static Uri getContentUri(long profileId) {
        return ContentUris.withAppendedId(CONTENT_URI, profileId);
    }

    /**
     * @return the profile, or {@code null} if there is none with that id or it was deleted (see
     * {@link #getProfileOrDeleted}).
     */
    @Nullable
    public static CalendarProfile getProfile(ContentResolver cr, long profileId) {
        final CalendarProfile profile = getProfileOrDeleted(cr, profileId);
        return profile == null || profile.isDeleted() ? null : profile;
    }

    /** @return the profile, also if it is in Settings > Deleted profiles. */
    @Nullable
    public static CalendarProfile getProfileOrDeleted(ContentResolver cr, long profileId) {
        try (Cursor cursor = cr.query(getContentUri(profileId), QUERY_COLUMNS, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                return new CalendarProfile(cursor);
            }
        }
        return null;
    }

    /** @return the profiles in the Calendar tab, in their order; deleted profiles are left out. */
    public static List<CalendarProfile> getProfiles(ContentResolver cr) {
        return query(cr, DELETED_AT + "=0", SORT_ORDER + " ASC, " + _ID + " ASC");
    }

    /** @return the profiles in Settings > Deleted profiles, the last deleted first. */
    public static List<CalendarProfile> getDeletedProfiles(ContentResolver cr) {
        return query(cr, DELETED_AT + ">0", DELETED_AT + " DESC, " + _ID + " DESC");
    }

    /** @return all profiles, the deleted ones after the others, as a backup holds them. */
    public static List<CalendarProfile> getProfilesAndDeleted(ContentResolver cr) {
        final List<CalendarProfile> result = getProfiles(cr);
        result.addAll(getDeletedProfiles(cr));
        return result;
    }

    private static List<CalendarProfile> query(ContentResolver cr, String selection, String order) {
        final List<CalendarProfile> result = new ArrayList<>();
        try (Cursor cursor = cr.query(CONTENT_URI, QUERY_COLUMNS, selection, null, order)) {
            if (cursor != null) {
                while (cursor.moveToNext()) {
                    result.add(new CalendarProfile(cursor));
                }
            }
        }
        return result;
    }

    public CalendarProfile addProfile(ContentResolver cr) {
        if (sortOrder <= 0) {
            // A new profile goes to the end of the list, also after profiles that were moved.
            int last = 0;
            for (CalendarProfile other : getProfiles(cr)) {
                last = Math.max(last, other.sortOrder);
            }
            // Never moved: the order they were created in, which puts this one last anyway.
            sortOrder = last == 0 ? 0 : last + 1;
        }
        final Uri uri = cr.insert(CONTENT_URI, createContentValues());
        id = ContentUris.parseId(uri);
        return this;
    }

    public void updateProfile(ContentResolver cr) {
        if (id == INVALID_ID) {
            return;
        }
        updatedAt = System.currentTimeMillis();
        final ContentValues values = createContentValues();
        // The order is only changed by dragging (saveOrder), so a profile read before a drag
        // and saved after it can't put its old place back.
        values.remove(SORT_ORDER);
        // Same for deleting: a profile read before it was deleted can't bring it back.
        values.remove(DELETED_AT);
        cr.update(getContentUri(id), values, null, null);
    }

    /**
     * Writes only the calendar the profile watches. A calendar check uses this, so its copy of
     * the profile, read when the check started, can't undo a change the user made meanwhile.
     */
    public void updateCalendar(ContentResolver cr) {
        if (id == INVALID_ID) {
            return;
        }
        final ContentValues values = new ContentValues(2);
        values.put(CALENDAR_ID, calendarId);
        values.put(CALENDAR_NAME, calendarName);
        cr.update(getContentUri(id), values, null, null);
    }

    /**
     * Switches the profile on again at the end of its "Off until", if that pause is still the one
     * set: a pause changed or ended meanwhile is left as the user set it.
     *
     * @return {@code true} if the profile was switched on
     */
    public static boolean endPause(ContentResolver cr, long profileId, long offUntil) {
        final ContentValues values = new ContentValues(2);
        values.put(ENABLED, 1);
        values.put(OFF_UNTIL, 0);
        return cr.update(getContentUri(profileId), values, OFF_UNTIL + "=? AND " + ENABLED + "=0",
            new String[]{String.valueOf(offUntil)}) > 0;
    }

    /**
     * Ends "Silence until" (the bell), if that silence is still the one set.
     *
     * @return {@code true} if the profile rings with sound again
     */
    public static boolean endSilence(ContentResolver cr, long profileId, long silentUntil) {
        final ContentValues values = new ContentValues(1);
        values.put(SILENT_UNTIL, 0);
        return cr.update(getContentUri(profileId), values, SILENT_UNTIL + "=?",
            new String[]{String.valueOf(silentUntil)}) > 0;
    }

    /**
     * Saves the order of the profiles as shown in the list: the first one rings when several
     * match an event.
     */
    public static void saveOrder(ContentResolver cr, List<Long> profileIds) {
        for (int i = 0; i < profileIds.size(); i++) {
            final ContentValues values = new ContentValues(1);
            values.put(SORT_ORDER, i + 1);
            cr.update(getContentUri(profileIds.get(i)), values, null, null);
        }
    }

    /**
     * Moves the profile to Settings > Deleted profiles at once and switches it off; see
     * {@code CalendarAlarmSync.moveToDeleted}, which also removes its alarms.
     */
    public static void markDeleted(ContentResolver cr, long profileId, long time) {
        if (profileId == INVALID_ID) {
            return;
        }
        final ContentValues values = new ContentValues(3);
        values.put(DELETED_AT, time);
        values.put(ENABLED, 0);
        values.put(OFF_UNTIL, 0);
        cr.update(getContentUri(profileId), values, DELETED_AT + "=0", null);
    }

    /** Takes the profile out of Settings > Deleted profiles, switched off. */
    public static void markRestored(ContentResolver cr, long profileId) {
        final ContentValues values = new ContentValues(3);
        values.put(DELETED_AT, 0);
        values.put(ENABLED, 0);
        values.put(OFF_UNTIL, 0);
        cr.update(getContentUri(profileId), values, null, null);
    }

    public static void deleteProfile(ContentResolver cr, long profileId) {
        if (profileId != INVALID_ID) {
            cr.delete(getContentUri(profileId), null, null);
        }
    }

    @NonNull
    @Override
    public String toString() {
        return "CalendarProfile{id=" + id + ", name='" + name + "', enabled=" + enabled
            + ", calendarId=" + calendarId + ", titleRegex='" + titleRegex + "'}";
    }
}
