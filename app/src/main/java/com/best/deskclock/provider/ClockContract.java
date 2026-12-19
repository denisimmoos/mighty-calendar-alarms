/*
 * Copyright (C) 2013 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.provider;

import android.net.Uri;
import android.provider.BaseColumns;

import com.best.deskclock.BuildConfig;

/**
 * <p>
 * The contract between the clock provider and desk clock. Contains
 * definitions for the supported URIs and data columns.
 * </p>
 * <h3>Overview</h3>
 * <p>
 * ClockContract defines the data model of clock related information.
 * This data is stored in a number of tables:
 * </p>
 * <ul>
 * <li>The {@link AlarmsColumns} table holds the user created alarms</li>
 * <li>The {@link InstancesColumns} table holds the current state of each
 * alarm in the AlarmsColumn table.
 * </li>
 * </ul>
 */
public final class ClockContract {

    /**
     * This authority is used for writing to or querying from the clock
     * provider.
     */
    public static final String AUTHORITY = BuildConfig.APPLICATION_ID;

    /**
     * This utility class cannot be instantiated
     */
    private ClockContract() {
    }

    /**
     * Constants for tables with AlarmSettings.
     */
    private interface AlarmSettingColumns extends BaseColumns {

        /**
         * True if alarm should vibrate
         * <p>Type: BOOLEAN</p>
         */
        String VIBRATE = "vibrate";

        /**
         * Alarm vibration pattern.
         *
         * <p>Type: STRING</p>
         */
        String VIBRATION_PATTERN = "vibrationPattern";

        /**
         * True if flash should turn on
         * <p>Type: BOOLEAN</p>
         */
        String FLASH = "flash";

        /**
         * Alarm label.
         *
         * <p>Type: STRING</p>
         */
        String LABEL = "label";

        /**
         * True if alarms sharing the same label should be enabled or disabled together.
         *
         * <p>Type: BOOLEAN</p>
         */
        String SYNC_BY_LABEL = "syncByLabel";

        /**
         * Audio alert to play when alarm triggers. Null entry
         * means use system default and entry that equal
         * Uri.EMPTY.toString() means no ringtone.
         *
         * <p>Type: STRING</p>
         */
        String RINGTONE = "ringtone";

        /**
         * Alarm auto silence duration.
         * <p>Type: INTEGER</p>
         */
        String AUTO_SILENCE_DURATION = "autoSilenceDuration";

        /**
         * Alarm snooze duration.
         * <p>Type: INTEGER</p>
         */
        String SNOOZE_DURATION = "snoozeDuration";

        /**
         * Missed alarm repeat limit
         * <p>Type: INTEGER</p>
         */
        String MISSED_ALARM_REPEAT_LIMIT = "missed_alarm_repeat_limit";

        /**
         * Alarm crescendo duration.
         * <p>Type: INTEGER</p>
         */
        String CRESCENDO_DURATION = "crescendoDuration";

        /**
         * Alarm crescendo duration.
         * <p>Type: INTEGER</p>
         */
        String ALARM_VOLUME = "alarmVolume";

        /**
         * Manuel sort order.
         * <p>Type: INTEGER</p>
         */
        String MANUAL_SORT_ORDER = "manualSortOrder";

        /**
         * Start of the pause.
         * <p>Type: LONG</p>
         */
        String PAUSE_START_DATE = "pauseStartDate";

        /**
         * End of the pause.
         * <p>Type: LONG</p>
         */
        String PAUSE_END_DATE = "pauseEndDate";
    }

    /**
     * Column names shared by tables that track creation/update timestamps.
     */
    private interface TimestampColumns {

        /**
         * Timestamp (ms since epoch) when the row was created.
         * <p>Type: LONG</p>
         */
        String CREATED_AT = "created_at";

        /**
         * Timestamp (ms since epoch) when the row was last updated.
         * <p>Type: LONG</p>
         */
        String UPDATED_AT = "updated_at";
    }

    /**
     * Constants for the Alarms table, which contains the user created alarms.
     */
    protected interface AlarmsColumns extends AlarmSettingColumns, TimestampColumns, BaseColumns {

        /**
         * The content:// style URL for this table.
         */
        Uri CONTENT_URI = Uri.parse("content://" + AUTHORITY + "/alarms");

        /**
         * The content:// style URL for the alarms with instance tables, which is used to get the
         * next firing instance and the current state of an alarm.
         */
        Uri ALARMS_WITH_INSTANCES_URI = Uri.parse("content://" + AUTHORITY + "/alarms_with_instances");

        /**
         * Alarm year.
         *
         * <p>Type: INTEGER</p>
         */
        String YEAR = "year";

        /**
         * Alarm month in year.
         *
         * <p>Type: INTEGER</p>
         */
        String MONTH = "month";

        /**
         * Alarm day in month.
         *
         * <p>Type: INTEGER</p>
         */
        String DAY = "day";

        /**
         * Hour in 24-hour localtime 0 - 23.
         * <p>Type: INTEGER</p>
         */
        String HOUR = "hour";

        /**
         * Minutes in localtime 0 - 59.
         * <p>Type: INTEGER</p>
         */
        String MINUTES = "minutes";

        /**
         * Days of the week encoded as a bit set.
         * <p>Type: INTEGER</p>
         * <p>
         * {@link com.best.deskclock.data.Weekdays}
         */
        String DAYS_OF_WEEK = "daysofweek";

        /**
         * True if alarm is active.
         * <p>Type: BOOLEAN</p>
         */
        String ENABLED = "enabled";

        /**
         * Determine if alarm is deleted after it has been used.
         * <p>Type: INTEGER</p>
         */
        String DELETE_AFTER_USE = "delete_after_use";

        /**
         * Stable unique identifier for the alarm that survives id reuse/renumbering.
         * <p>Type: TEXT</p>
         */
        String STABLE_UUID = "stable_uuid";

        /**
         * Number of times this alarm has rung.
         * <p>Type: INTEGER</p>
         */
        String RING_COUNT = "ring_count";

        /**
         * True if the snooze duration should be progressively extended on repeated snoozes.
         * <p>Type: BOOLEAN</p>
         */
        String SNOOZE_EXTEND_ENABLED = "snooze_extend_enabled";

        /**
         * Number of minutes to extend the snooze duration by on each successive snooze.
         * <p>Type: INTEGER</p>
         */
        String SNOOZE_EXTEND_MINUTES = "snooze_extend_minutes";

        /**
         * Maximum number of minutes the snooze duration is allowed to be extended to.
         * <p>Type: INTEGER</p>
         */
        String SNOOZE_EXTEND_MAX_MINUTES = "snooze_extend_max_minutes";

        /**
         * True if a Wi-Fi based rule should control this alarm.
         * <p>Type: BOOLEAN</p>
         */
        String WIFI_RULE_ENABLED = "wifi_rule_enabled";

        /**
         * SSID of the Wi-Fi network used by the Wi-Fi rule.
         * <p>Type: STRING</p>
         */
        String WIFI_SSID = "wifi_ssid";

        /**
         * Condition of the Wi-Fi rule. One of {@link #WIFI_CONDITION_PRESENT} or
         * {@link #WIFI_CONDITION_ABSENT}.
         * <p>Type: STRING</p>
         */
        String WIFI_CONDITION = "wifi_condition";

        /**
         * Action of the Wi-Fi rule. One of {@link #WIFI_ACTION_ENABLE} or
         * {@link #WIFI_ACTION_DISABLE}.
         * <p>Type: STRING</p>
         */
        String WIFI_ACTION = "wifi_action";

        /**
         * {@link #WIFI_CONDITION} value meaning the Wi-Fi network is in range/connected.
         */
        String WIFI_CONDITION_PRESENT = "PRESENT";

        /**
         * {@link #WIFI_CONDITION} value meaning the Wi-Fi network is out of range/disconnected.
         */
        String WIFI_CONDITION_ABSENT = "ABSENT";

        /**
         * {@link #WIFI_ACTION} value meaning the alarm should be enabled when the Wi-Fi
         * condition is met.
         */
        String WIFI_ACTION_ENABLE = "ENABLE";

        /**
         * {@link #WIFI_ACTION} value meaning the alarm should be disabled when the Wi-Fi
         * condition is met.
         */
        String WIFI_ACTION_DISABLE = "DISABLE";

        /**
         * Interval in minutes between successive firings when interval repeat is enabled.
         * 0 means interval repeat is off (weekday or one-shot mode applies instead).
         * <p>Type: INTEGER</p>
         */
        String REPEAT_INTERVAL_MINUTES = "repeat_interval_minutes";

        /**
         * Maximum number of interval firings before the alarm is disabled.
         * 0 means unlimited.
         * <p>Type: INTEGER</p>
         */
        String REPEAT_MAX_COUNT = "repeat_max_count";

        /**
         * Number of times this interval alarm has fired since the counter was last reset.
         * <p>Type: INTEGER</p>
         */
        String INTERVAL_FIRE_COUNT = "interval_fire_count";
    }

    /**
     * Constants for the Instance table, which contains the state of each alarm.
     */
    protected interface InstancesColumns extends AlarmSettingColumns, BaseColumns {

        /**
         * The content:// style URL for this table.
         */
        Uri CONTENT_URI = Uri.parse("content://" + AUTHORITY + "/instances");

        /**
         * Alarm state when to show no notification.
         * <p>
         * Can transitions to:
         * NOTIFICATION_STATE
         */
        int SILENT_STATE = 0;

        /**
         * Alarm state to show alarm notification.
         * <p>
         * Can transitions to:
         * DISMISSED_STATE
         * FIRED_STATE
         */
        int NOTIFICATION_STATE = 1;

        /**
         * Alarm state when alarm is in snooze.
         * <p>
         * Can transitions to:
         * DISMISSED_STATE
         * FIRED_STATE
         */
        int SNOOZE_STATE = 2;

        /**
         * Alarm state when alarm is being fired.
         * <p>
         * Can transitions to:
         * DISMISSED_STATE
         * SNOOZED_STATE
         * MISSED_STATE
         */
        int FIRED_STATE = 3;

        /**
         * Alarm state when alarm has been missed.
         * <p>
         * Can transitions to:
         * DISMISSED_STATE
         */
        int MISSED_STATE = 4;

        /**
         * Alarm state when alarm is done.
         */
        int DISMISSED_STATE = 5;

        /**
         * Alarm state when alarm has been dismissed before its intended firing time.
         */
        int PREDISMISSED_STATE = 6;

        /**
         * Alarm year.
         *
         * <p>Type: INTEGER</p>
         */
        String YEAR = "year";

        /**
         * Alarm month in year.
         *
         * <p>Type: INTEGER</p>
         */
        String MONTH = "month";

        /**
         * Alarm day in month.
         *
         * <p>Type: INTEGER</p>
         */
        String DAY = "day";

        /**
         * Alarm hour in 24-hour localtime 0 - 23.
         * <p>Type: INTEGER</p>
         */
        String HOUR = "hour";

        /**
         * Alarm minutes in localtime 0 - 59
         * <p>Type: INTEGER</p>
         */
        String MINUTES = "minutes";

        /**
         * Foreign key to Alarms table
         * <p>Type: INTEGER (long)</p>
         */
        String ALARM_ID = "alarm_id";

        /**
         * Alarm state
         * <p>Type: INTEGER</p>
         */
        String ALARM_STATE = "alarm_state";

        /**
         * Missed alarm repeat count
         * <p>Type: INTEGER</p>
         */
        String MISSED_ALARM_REPEAT_COUNT = "missed_alarm_repeat_count";

        /**
         * Number of times this alarm instance has been snoozed.
         * <p>Type: INTEGER</p>
         */
        String SNOOZE_COUNT = "snooze_count";
    }

    /**
     * Constants for the EventLog table, which contains a history of alarm-related events.
     */
    protected interface EventLogColumns extends BaseColumns {

        /**
         * The content:// style URL for this table.
         */
        Uri CONTENT_URI = Uri.parse("content://" + AUTHORITY + "/event_log");

        /**
         * Timestamp (ms since epoch) when the event occurred.
         * <p>Type: LONG</p>
         */
        String TIMESTAMP = "timestamp";

        /**
         * Type of event, e.g. "ALARM_FIRED", "ALARM_DISMISSED", "ALARM_SNOOZED".
         * <p>Type: TEXT</p>
         */
        String EVENT_TYPE = "event_type";

        /**
         * Stable UUID of the alarm the event refers to, if any.
         * <p>Type: TEXT</p>
         */
        String ALARM_UUID = "alarm_uuid";

        /**
         * Label of the alarm at the time the event occurred, if any.
         * <p>Type: TEXT</p>
         */
        String ALARM_LABEL = "alarm_label";

        /**
         * Free-form details about the event.
         * <p>Type: TEXT</p>
         */
        String DETAILS = "details";

        /**
         * Calendar alarm log: id of the profile the alarm belongs to, -1 if none or if the
         * profile was deleted.
         * <p>Type: INTEGER (long)</p>
         */
        String PROFILE_ID = "profile_id";

        /**
         * Calendar alarm log: name of the profile when the entry was written, shown once the
         * profile is deleted.
         * <p>Type: TEXT</p>
         */
        String PROFILE_NAME = "profile_name";

        /**
         * Calendar alarm log: key of the event occurrence (event id and start).
         * <p>Type: TEXT</p>
         */
        String EVENT_KEY = "event_key";

        /**
         * Calendar alarm log: minutes that belong to the entry, for example the snooze length or
         * how late the alarm rang.
         * <p>Type: INTEGER</p>
         */
        String MINUTES = "minutes";

        /**
         * Calendar alarm log: which alarm of the event, see the SLOT_ constants of the log.
         * <p>Type: INTEGER</p>
         */
        String SLOT = "slot";

        /**
         * Calendar alarm log: how many seconds the alarm rang before it was dismissed or
         * snoozed, 0 if unknown or it was not ringing.
         * <p>Type: INTEGER</p>
         */
        String RANG_SECONDS = "rang_seconds";

        /**
         * Calendar alarm log: how often the alarm was snoozed before it was dismissed.
         * <p>Type: INTEGER</p>
         */
        String SNOOZE_COUNT = "snooze_count";

        /**
         * Calendar alarm log: the snoozes before a dismiss by length, for example "5:3,10:2".
         * <p>Type: TEXT</p>
         */
        String SNOOZES = "snoozes";

        /**
         * Calendar alarm log: seconds from when the alarm first rang until it was dismissed,
         * snoozes included, 0 if unknown.
         * <p>Type: INTEGER</p>
         */
        String TOTAL_SECONDS = "total_seconds";
    }

    /**
     * Constants for the calendar alarm profiles table. A profile watches one device calendar
     * and turns every upcoming event whose title matches its regex into an alarm.
     */
    protected interface CalendarProfilesColumns extends TimestampColumns, BaseColumns {

        /**
         * The content:// style URL for this table.
         */
        Uri CONTENT_URI = Uri.parse("content://" + AUTHORITY + "/calendar_profiles");

        /**
         * Display name of the profile.
         * <p>Type: TEXT</p>
         */
        String NAME = "name";

        /**
         * True if the profile creates alarms.
         * <p>Type: BOOLEAN</p>
         */
        String ENABLED = "enabled";

        /**
         * Id of the calendar in the system calendar provider ({@code CalendarContract.Calendars._ID}).
         * <p>Type: INTEGER (long)</p>
         */
        String CALENDAR_ID = "calendar_id";

        /**
         * Account the calendar belongs to, kept for display when the calendar is unavailable.
         * <p>Type: TEXT</p>
         */
        String ACCOUNT_NAME = "account_name";

        /**
         * Display name of the calendar, kept for display when the calendar is unavailable.
         * <p>Type: TEXT</p>
         */
        String CALENDAR_NAME = "calendar_name";

        /**
         * Regular expression that an event title must match (find semantics).
         * <p>Type: TEXT</p>
         */
        String TITLE_REGEX = "title_regex";

        /**
         * Alarm sound uri.
         * <p>Type: TEXT</p>
         */
        String RINGTONE = "ringtone";

        /**
         * Alarm volume in stream steps, same meaning as the alarm volume column.
         * <p>Type: INTEGER</p>
         */
        String ALARM_VOLUME = "alarm_volume";

        /**
         * True if the alarm should vibrate.
         * <p>Type: BOOLEAN</p>
         */
        String VIBRATE = "vibrate";

        /**
         * Maximum ring time in seconds, -1 to ring until dismissed.
         * <p>Type: INTEGER</p>
         */
        String AUTO_SILENCE_DURATION = "auto_silence_duration";

        /**
         * Snooze duration in minutes, -1 to disable snooze.
         * <p>Type: INTEGER</p>
         */
        String SNOOZE_DURATION = "snooze_duration";

        /**
         * Maximum number of snoozes per alarm, 0 for unlimited.
         * <p>Type: INTEGER</p>
         */
        String MAX_SNOOZE_COUNT = "max_snooze_count";

        /**
         * How the fullscreen alarm is dismissed: "default", "slide" or "button".
         * <p>Type: TEXT</p>
         */
        String DISMISS_METHOD = "dismiss_method";

        /**
         * How many days ahead the profile looks for matching events (7 to 30).
         * <p>Type: INTEGER</p>
         */
        String LOOKAHEAD_DAYS = "lookahead_days";

        /**
         * True if the camera flashlight should blink while the alarm rings.
         * <p>Type: BOOLEAN</p>
         */
        String FLASH = "flash";

        /**
         * True if the alarm should only vibrate, without any sound.
         * <p>Type: BOOLEAN</p>
         */
        String VIBRATE_ONLY = "vibrate_only";

        /**
         * Vibration strength in percent, 10 to 100.
         * <p>Type: INTEGER</p>
         */
        String VIBRATION_STRENGTH = "vibration_strength";

        /**
         * True if the alarm should only blink the flashlight, without sound or vibration.
         * <p>Type: BOOLEAN</p>
         */
        String FLASH_ONLY = "flash_only";

        /**
         * True if the title regex ignores upper and lower case.
         * <p>Type: BOOLEAN</p>
         */
        String IGNORE_CASE = "ignore_case";

        /**
         * True if events the user declined get no alarm.
         * <p>Type: BOOLEAN</p>
         */
        String SKIP_DECLINED = "skip_declined";

        /**
         * True if events the user answered "maybe" to get no alarm.
         * <p>Type: BOOLEAN</p>
         */
        String SKIP_TENTATIVE = "skip_tentative";

        /**
         * True if the event's description and place are shown on the alarm screen while the
         * phone is locked. If false, they are shown once the phone is unlocked.
         * <p>Type: BOOLEAN</p>
         */
        String SHOW_DETAILS_LOCKED = "show_details_locked";

        /**
         * True if the alarm rings {@link #OFFSET_MINUTES} before the event starts.
         * <p>Type: BOOLEAN</p>
         */
        String OFFSET_ENABLED = "offset_enabled";

        /**
         * How many minutes before the event the alarm rings, if {@link #OFFSET_ENABLED}.
         * <p>Type: INTEGER</p>
         */
        String OFFSET_MINUTES = "offset_minutes";

        /**
         * True if the alarm starts quietly and gets louder and vibrates stronger over time.
         * <p>Type: BOOLEAN</p>
         */
        String ESCALATION = "escalation";

        /**
         * True if a profile with an offset also rings again when the event starts.
         * <p>Type: BOOLEAN</p>
         */
        String RING_AT_START = "ring_at_start";

        /**
         * Wi-Fi networks the profile only rings near, as a JSON array of objects with "ssid" and
         * "bssid". Empty to ring anywhere.
         * <p>Type: TEXT</p>
         */
        String WIFI_NETWORKS = "wifi_networks";

        /**
         * True if the profile only rings near one of its {@link #WIFI_NETWORKS}. Off by default.
         * <p>Type: BOOLEAN</p>
         */
        String WIFI_CHECK = "wifi_check";

        /**
         * True if an alarm with the Wi-Fi check rings anyway while the phone's Wi-Fi is turned
         * off. Off by default.
         * <p>Type: BOOLEAN</p>
         */
        String WIFI_OFF_RINGS = "wifi_off_rings";

        /**
         * True if the profile also rings when the event ends. Off by default.
         * <p>Type: BOOLEAN</p>
         */
        String RING_AT_END = "ring_at_end";

        /**
         * True if snoozing the alarm at the end of an event extends the event until the alarm
         * rings again. Off by default.
         * <p>Type: BOOLEAN</p>
         */
        String EXTEND_ON_SNOOZE = "extend_on_snooze";

        /**
         * True if the profile also rings {@link #END_OFFSET_MINUTES} before the event ends. Off by
         * default. Never on together with {@link #EXTEND_ON_SNOOZE}.
         * <p>Type: BOOLEAN</p>
         */
        String RING_BEFORE_END = "ring_before_end";

        /**
         * Minutes before the end of the event for {@link #RING_BEFORE_END}, 1 to 15, default 3.
         * <p>Type: INTEGER</p>
         */
        String END_OFFSET_MINUTES = "end_offset_minutes";

        /**
         * Second and third snooze length in minutes, offered next to the first one
         * ({@link #SNOOZE_DURATION}) on the alarm screen. Defaults 10 and 20.
         * <p>Type: INTEGER</p>
         */
        String SNOOZE_MINUTES_2 = "snooze_minutes_2";
        String SNOOZE_MINUTES_3 = "snooze_minutes_3";

        /**
         * Place of the profile in the list, set by dragging it. When several profiles match an
         * event, the one higher up rings. 0 for profiles never moved, which keep the order they
         * were created in.
         * <p>Type: INTEGER</p>
         */
        String SORT_ORDER = "sort_order";

        /**
         * The profile is switched off until this time and then turns back on by itself, in
         * milliseconds since the epoch. 0 when it isn't paused. Switching the profile on clears it.
         * <p>Type: INTEGER</p>
         */
        String OFF_UNTIL = "off_until";

        /**
         * The profile's alarms ring silently (no sound, only vibration) until this time, in
         * milliseconds since the epoch; -1 until the user turns the sound back on; 0 when not
         * silenced. Independent of {@link #ENABLED} (issue #36).
         * <p>Type: INTEGER</p>
         */
        String SILENT_UNTIL = "silent_until";

        /**
         * Near one of {@link #VIBRATE_WIFI_NETWORKS} the alarm vibrates without sound (#35).
         * <p>Type: INTEGER (boolean)</p>
         */
        String VIBRATE_WIFI = "vibrate_wifi";

        /** Wi-Fi networks for {@link #VIBRATE_WIFI}, JSON like {@link #WIFI_NETWORKS}. <p>Type: TEXT</p> */
        String VIBRATE_WIFI_NETWORKS = "vibrate_wifi_networks";

        /**
         * Near one of {@link #FLASH_WIFI_NETWORKS} the alarm blinks the flashlight without sound
         * (#35). With {@link #VIBRATE_WIFI} also near, it vibrates and blinks.
         * <p>Type: INTEGER (boolean)</p>
         */
        String FLASH_WIFI = "flash_wifi";

        /** Wi-Fi networks for {@link #FLASH_WIFI}, JSON like {@link #WIFI_NETWORKS}. <p>Type: TEXT</p> */
        String FLASH_WIFI_NETWORKS = "flash_wifi_networks";
        /**
         * True if snoozing the alarm at the start of an event past its start moves the event's
         * start to when the alarm rings again; the end moves only if the new start passes it.
         * Off by default.
         * <p>Type: BOOLEAN</p>
         */
        String MOVE_START_ON_SNOOZE = "move_start_on_snooze";

        /** True if the profile starts a Tasker task when its alarm rings (#77). Off by default. <p>Type: BOOLEAN</p> */
        String TASKER_ENABLED = "tasker_enabled";
        /** Name of the Tasker task to start, empty when none was picked. <p>Type: TEXT</p> */
        String TASKER_TASK = "tasker_task";
        /**
         * At which of the profile's alarms the task starts: a bit mask of
         * {@link com.best.deskclock.mighty.tasker.CalendarTasker#WHEN_BEFORE_START} and the other
         * WHEN_ bits. Default: none, like every Tasker option. <p>Type: INTEGER</p>
         */
        String TASKER_WHEN = "tasker_when";
        /** True if the task also starts when the user snoozes one of those alarms. <p>Type: BOOLEAN</p> */
        String TASKER_ON_SNOOZE = "tasker_on_snooze";
        /** True if the task also starts when a snoozed one of those alarms rings again. <p>Type: BOOLEAN</p> */
        String TASKER_ON_SNOOZE_RING = "tasker_on_snooze_ring";
        /**
         * While {@link #TASKER_ENABLED} is off: when it turns back on by itself, in milliseconds
         * since the epoch ("Off until"), 0 when it stays off. <p>Type: INTEGER</p>
         */
        String TASKER_OFF_UNTIL = "tasker_off_until";

        /** True if the profile shows a task list when its alarm rings. Off by default. <p>Type: BOOLEAN</p> */
        String TASK_LIST_ENABLED = "task_list_enabled";
        /**
         * Id of the task list to show, from Settings > Task lists
         * ({@link com.best.deskclock.mighty.tasklist.TaskLists}), 0 when none was picked. <p>Type: INTEGER</p>
         */
        String TASK_LIST_ID = "task_list_id";
        /**
         * At which of the profile's alarms the list shows: a bit mask of the WHEN_ bits of
         * {@link com.best.deskclock.mighty.tasker.CalendarTasker}. Default: none. <p>Type: INTEGER</p>
         */
        String TASK_LIST_WHEN = "task_list_when";
        /**
         * While {@link #TASK_LIST_ENABLED} is off: when it turns back on by itself, in milliseconds
         * since the epoch ("Off until"), 0 when it stays off. <p>Type: INTEGER</p>
         */
        String TASK_LIST_OFF_UNTIL = "task_list_off_until";

        /**
         * Vibration pattern of the profile's alarms, one of the keys of Settings &gt; Alarms &gt;
         * Vibration pattern, or empty to use that setting. <p>Type: TEXT</p>
         */
        String VIBRATION_PATTERN = "vibration_pattern";

        /**
         * Focus: Do Not Disturb from the start to the end of each matching event (#112). Off by
         * default. <p>Type: INTEGER (boolean)</p>
         */
        String FOCUS_ENABLED = "focus_enabled";
        /**
         * What Focus lets through: 0 = alarms only, 1 = the phone's own Do Not Disturb settings
         * (priority). <p>Type: INTEGER</p>
         */
        String FOCUS_FILTER = "focus_filter";
        /**
         * While {@link #FOCUS_ENABLED} is off: when it turns back on by itself, in milliseconds
         * since the epoch ("Off until"), 0 when it stays off. <p>Type: INTEGER</p>
         */
        String FOCUS_OFF_UNTIL = "focus_off_until";

        /**
         * When the profile was deleted, in milliseconds since the epoch. A deleted profile waits in
         * Settings > Deleted profiles until it is restored or deleted permanently, and rings no
         * alarms meanwhile. 0 for a profile that is not deleted.
         * <p>Type: INTEGER</p>
         */
        String DELETED_AT = "deleted_at";

        /**
         * Regular expression for the event's place (its location, or else the meeting rooms booked
         * for it). Empty when not used.
         * <p>Type: TEXT</p>
         */
        String LOCATION_REGEX = "location_regex";

        /**
         * Regular expression for the event's description. Empty when not used.
         * <p>Type: TEXT</p>
         */
        String DESCRIPTION_REGEX = "description_regex";

        /**
         * 1 if every filled-in filter (title, location, description) must match, 0 if one
         * matching filter is enough (the default).
         * <p>Type: INTEGER</p>
         */
        String MATCH_ALL = "match_all";

        /**
         * Volume of the profile's alarms in percent of the alarm volume set in the app (10 to 100,
         * in steps of 10). Replaces {@link #ALARM_VOLUME}, which held absolute volume steps.
         * <p>Type: INTEGER</p>
         */
        String VOLUME_PERCENT = "volume_percent";

        /**
         * Time of day for all-day events in minutes after midnight, or -1 to ignore them.
         * <p>Type: INTEGER</p>
         */
        String ALL_DAY_MINUTES = "all_day_minutes";

        String DISMISS_METHOD_DEFAULT = "default";
        String DISMISS_METHOD_SLIDE = "slide";
        String DISMISS_METHOD_BUTTON = "button";
    }

    /**
     * Constants for the calendar alarm events table. Each row is one upcoming calendar event
     * matched by a profile, linked to the alarm created for it.
     */
    protected interface CalendarAlarmEventsColumns extends BaseColumns {

        /**
         * The content:// style URL for this table.
         */
        Uri CONTENT_URI = Uri.parse("content://" + AUTHORITY + "/calendar_alarm_events");

        /**
         * Foreign key to the calendar profiles table.
         * <p>Type: INTEGER (long)</p>
         */
        String PROFILE_ID = "profile_id";

        /**
         * Stable key of the event occurrence: event id and original start time.
         * <p>Type: TEXT</p>
         */
        String EVENT_KEY = "event_key";

        /**
         * Id of the event in the system calendar provider.
         * <p>Type: INTEGER (long)</p>
         */
        String EVENT_ID = "event_id";

        /**
         * Event title.
         * <p>Type: TEXT</p>
         */
        String TITLE = "title";

        /**
         * Start time of the occurrence in ms since epoch.
         * <p>Type: LONG</p>
         */
        String BEGIN = "begin";

        /**
         * False if the user switched off the alarm for this single event.
         * <p>Type: BOOLEAN</p>
         */
        String USER_ENABLED = "user_enabled";

        /**
         * Id of the alarm created for this event, or -1 if there is none.
         * <p>Type: INTEGER (long)</p>
         */
        String ALARM_ID = "alarm_id";

        /**
         * Id of the second alarm at the start of the event, when the profile rings early and
         * again at the start, -1 if there is none, or -2 once it was dismissed.
         * <p>Type: INTEGER (long)</p>
         */
        String START_ALARM_ID = "start_alarm_id";

        /**
         * When the event ends, 0 if unknown or for all-day events.
         * <p>Type: INTEGER (long)</p>
         */
        String END = "event_end";

        /**
         * Id of the alarm at the end of the event, -1 if there is none, or -2 once it was dismissed.
         * <p>Type: INTEGER (long)</p>
         */
        String END_ALARM_ID = "end_alarm_id";

        /**
         * Id of the alarm a few minutes before the end of the event, -1 if there is none, or -2
         * once it was dismissed.
         * <p>Type: INTEGER (long)</p>
         */
        String BEFORE_END_ALARM_ID = "before_end_alarm_id";

        /**
         * The task list of this one alarm: 0 to follow the profile, -1 for none this time, or the
         * id of a list, which then replaces the profile's list.
         * <p>Type: INTEGER (long)</p>
         */
        String TASK_LIST_ID = "task_list_id";

        /**
         * At which of this alarm's rings its own task list pops up, the bits of the profile's
         * "When" chips. Only used with a list in {@link #TASK_LIST_ID}.
         * <p>Type: INTEGER</p>
         */
        String TASK_LIST_WHEN = "task_list_when";
    }
}
