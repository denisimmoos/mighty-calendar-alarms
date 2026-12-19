// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;
import com.best.deskclock.mighty.tasker.CalendarTasker;
import com.best.deskclock.mighty.tasker.TaskerBridge;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.provider.EventLogStore;
import com.best.deskclock.utils.LogUtils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * What happened to each calendar alarm: rang, dismissed, snoozed, skipped and why, missed.
 * <p>
 * Kept in the app's event log table, which the app already had, next to its technical entries.
 * One log for all profiles; a profile's history is the same log filtered by the profile's id, so
 * renaming a profile keeps its history. A deleted profile's entries stay with the name it had.
 * Entries are only written when something happens to an alarm, and entries older than the time
 * set in Settings (30 days by default) are removed then.
 */
public final class CalendarAlarmLog {

    /** How many days entries are kept. Stored in the settings, and so in backups. */
    public static final String KEY_KEEP_DAYS = "key_alarm_log_keep_days";
    public static final int MIN_KEEP_DAYS = 1;
    public static final int MAX_KEEP_DAYS = 365;
    public static final int DEFAULT_KEEP_DAYS = 30;

    // Entry types. All start with TYPE_PREFIX, which tells them apart from technical entries.
    static final String TYPE_PREFIX = "CAL_";
    /** The alarm rang. Minutes: how late, 0 if on time. */
    public static final String RANG = "CAL_RANG";
    /** Stopped by the user while ringing or snoozed. Details: how, see the DISMISSED_ constants. */
    public static final String DISMISSED = "CAL_DISMISSED";
    /** Dismissed from the notification before it rang. */
    public static final String DISMISSED_EARLY = "CAL_DISMISSED_EARLY";
    /** Snoozed by the user. Minutes: snooze length. */
    public static final String SNOOZED = "CAL_SNOOZED";
    /** Rang until its maximum ring time without an answer and snoozes again. Minutes: snooze length. */
    public static final String AUTO_SNOOZED = "CAL_AUTO_SNOOZED";
    /** Rang until its maximum ring time without an answer and stopped. */
    public static final String NOT_ANSWERED = "CAL_NOT_ANSWERED";
    /** Did not ring at its time, for example because the phone was off. Minutes: how late it noticed. */
    public static final String MISSED = "CAL_MISSED";
    /** Stayed quiet on purpose. Details: why, see the SKIP_ constants. */
    public static final String SKIPPED = "CAL_SKIPPED";
    /** A snoozed alarm that a later alarm of the same event took over. */
    public static final String REPLACED = "CAL_REPLACED";

    /** A calendar check. Details: why it ran and what it changed, see {@link #recordCheck}. */
    public static final String CHECK = "CAL_CHECK";
    /**
     * The check of a profile failed (#101), or the whole check if there is no profile. Written
     * at most once a day per profile, see {@link #recordCheckFailed}.
     */
    public static final String CHECK_FAILED = "CAL_CHECK_FAILED";
    /** Snoozing the alarm at the end extended the event; minutes = by how much, details = new end. */
    public static final String EXTENDED = "CAL_EXTENDED";
    /** Snoozing the alarm at the start moved the event's start; details: the new start. */
    public static final String START_MOVED = "CAL_START_MOVED";
    /** The event could not be extended, or the calendar put the old end back; details = why. */
    public static final String NOT_EXTENDED = "CAL_NOT_EXTENDED";
    public static final String NOT_EXTENDED_FAILED = "failed";
    public static final String NOT_EXTENDED_NO_PERMISSION = "no_permission";
    /** Followed by ":" and the end the calendar put back. */
    public static final String NOT_EXTENDED_UNDONE = "undone";

    /** The profile was switched off until a set time; details = that time in milliseconds. */
    public static final String PAUSED = "CAL_PAUSED";
    /** A paused profile is on again; details = {@link #RESUMED_AUTO} or {@link #RESUMED_MANUAL}. */
    public static final String RESUMED = "CAL_RESUMED";
    public static final String RESUMED_AUTO = "auto";
    public static final String RESUMED_MANUAL = "manual";
    /**
     * The profile rings silently (bell, #36); details = the end in milliseconds, or empty until
     * the sound is turned back on.
     */
    public static final String SILENCED = "CAL_SILENCED";
    /** A silenced profile rings with sound again; details = {@link #RESUMED_AUTO} or {@link #RESUMED_MANUAL}. */
    public static final String SOUND_BACK = "CAL_SOUND_BACK";
    /** The alarm rang quieter than planned; details = a {@code CalendarRingMode.REASON_} value. */
    public static final String RING_MODE = "CAL_RING_MODE";
    /**
     * The profile's Tasker task was started or could not be (#77); details =
     * "status;trigger;task" with a {@code TaskerBridge.Status} name. Written without a slot, so
     * the queries that look for the last entry of an alarm (how long it rang) never see it.
     */
    public static final String TASKER = "CAL_TASKER";
    /**
     * The task list of the profile was finished with OK; details = the list's name. Written
     * without a slot, like {@link #TASKER}.
     */
    public static final String TASK_LIST = "CAL_TASK_LIST";
    /**
     * Focus turned Do Not Disturb on or off for an event (#112); details = the end in
     * milliseconds when it went on, empty when it went off, {@link #FOCUS_OFF_BY_USER} when the
     * user turned it off. Written without a slot, like {@link #TASKER}.
     */
    public static final String FOCUS = "CAL_FOCUS";
    /** Details of a {@link #FOCUS} entry: the user turned Do Not Disturb off or tapped "End now". */
    public static final String FOCUS_OFF_BY_USER = "user";

    /**
     * Leaves out the ring-mode note written right after "rang": it says how the alarm rang, not
     * that something happened to it, so the lookups of the last state skip it.
     */
    private static final String NOT_A_NOTE = EventLogStore.EVENT_TYPE + "!=?";

    /** Why a calendar check ran. */
    public static final String TRIGGER_INTERVAL = "interval";
    public static final String TRIGGER_CHANGE = "change";
    public static final String TRIGGER_BOOT = "boot";
    public static final String TRIGGER_TIME_CHANGE = "time";
    public static final String TRIGGER_APP = "app";
    public static final String TRIGGER_MANUAL = "manual";
    public static final String TRIGGER_OTHER = "other";

    /** Also log calendar checks that changed nothing. Off by default. In settings and backups. */
    public static final String KEY_LOG_ALL_CHECKS = "key_alarm_log_all_checks";

    public static final String DISMISSED_BY_USER = "user";
    public static final String DISMISSED_SNOOZE_LIMIT = "snooze_limit";
    /** Stopped because the app was switched off (Global off, #109). */
    public static final String DISMISSED_APP_OFF = "app_off";
    /** Stopped because its profile was switched off, also "Off until" (#109). */
    public static final String DISMISSED_PROFILE_OFF = "profile_off";

    // How the user snoozed or dismissed an alarm, kept in the details of the entry.
    // Older entries have no source (dismissed: "user").
    public static final String SOURCE_BUTTON = "button";
    public static final String SOURCE_NOTIFICATION = "notification";
    public static final String SOURCE_VOLUME = "volume";
    public static final String SOURCE_POWER = "power";
    public static final String SOURCE_FLIP = "flip";
    public static final String SOURCE_SHAKE = "shake";
    public static final String SOURCE_OTHER = "other";

    /** The source of the snooze or dismiss running on this thread, set by {@link #withSource}. */
    private static final ThreadLocal<String> sSource = new ThreadLocal<>();

    public static final String SKIP_WIFI_AWAY = "wifi_away";
    public static final String SKIP_WIFI_UNKNOWN = "wifi_unknown";
    public static final String SKIP_WIFI_OFF = "wifi_off";
    public static final String SKIP_ALARM_OFF = "alarm_off";
    public static final String SKIP_PROFILE_OFF = "profile_off";
    /** Settings > Quiet time > Global off was on. */
    public static final String SKIP_GLOBAL_OFF = "global_off";
    /** The event was added to the calendar too long after its start for its alarm to ring. */
    public static final String SKIP_ARRIVED_LATE = "arrived_late";
    /** Not near the chosen Wi-Fi as far as known, but Android refused a fresh Wi-Fi scan before. */
    public static final String SKIP_WIFI_NO_SCAN = "wifi_no_scan";

    /** Details of a "rang" entry: it waited until another alarm that rang at the same time stopped. */
    public static final String RANG_AFTER_OTHER = "after_other";
    /** Followed by the name of the profile it rang with, because its own profile's Wi-Fi was not near. */
    public static final String RANG_FALLBACK_PREFIX = "fallback:";
    /** It rang although its profile's Wi-Fi couldn't be checked: no scan possible (deep sleep). */
    public static final String RANG_WIFI_UNCHECKED = "wifi_unchecked";
    /** It rang because the decision before ringing failed with an error (#99). */
    public static final String RANG_DECISION_FAILED = "decision_failed";

    /** Which alarm of the event an entry is about. */
    public static final int SLOT_UNKNOWN = 0;
    /** The alarm at the ring time: the start, or the offset before it. */
    public static final int SLOT_EARLY = 1;
    /** The second alarm at the start, with an offset. */
    public static final int SLOT_START = 2;
    public static final int SLOT_END = 3;
    /** The alarm a few minutes before the end of the event. */
    public static final int SLOT_BEFORE_END = 4;

    /** Backup key of one entry's fields. */
    private static final String JSON_TIME = "time";
    private static final String JSON_TYPE = "type";
    private static final String JSON_TITLE = "title";
    private static final String JSON_DETAILS = "details";
    private static final String JSON_PROFILE_ID = "profile_id";
    private static final String JSON_PROFILE_NAME = "profile_name";
    private static final String JSON_EVENT_KEY = "event_key";
    private static final String JSON_MINUTES = "minutes";
    private static final String JSON_SLOT = "slot";
    private static final String JSON_RANG_SECONDS = "rang_seconds";
    private static final String JSON_SNOOZE_COUNT = "snooze_count";
    private static final String JSON_SNOOZES = "snoozes";
    private static final String JSON_TOTAL_SECONDS = "total_seconds";

    private static final String[] COLUMNS = {
        EventLogStore._ID,
        EventLogStore.TIMESTAMP,
        EventLogStore.EVENT_TYPE,
        EventLogStore.ALARM_LABEL,
        EventLogStore.DETAILS,
        EventLogStore.PROFILE_ID,
        EventLogStore.PROFILE_NAME,
        EventLogStore.EVENT_KEY,
        EventLogStore.MINUTES,
        EventLogStore.SLOT,
        EventLogStore.RANG_SECONDS,
        EventLogStore.SNOOZE_COUNT,
        EventLogStore.SNOOZES,
        EventLogStore.TOTAL_SECONDS,
    };

    private CalendarAlarmLog() {
    }

    /** One entry of the log. */
    public static final class Entry {
        public long id;
        public long time;
        public String type;
        public String title;
        @Nullable
        public String details;
        public long profileId = CalendarProfile.INVALID_ID;
        @Nullable
        public String profileName;
        @Nullable
        public String eventKey;
        public int minutes;
        public int slot;
        /** How long it rang before it was dismissed or snoozed, 0 if unknown or not ringing. */
        public int rangSeconds;
        /** How often it was snoozed before it was dismissed. */
        public int snoozeCount;
        /** The snoozes before a dismiss by length in minutes, for example "5:3,10:2", or null. */
        @Nullable
        public String snoozes;
        /** From when it first rang until it was dismissed, snoozes included, 0 if unknown. */
        public int totalSeconds;

        ContentValues toValues() {
            final ContentValues values = new ContentValues();
            values.put(EventLogStore.TIMESTAMP, time);
            values.put(EventLogStore.EVENT_TYPE, type);
            values.putNull(EventLogStore.ALARM_UUID);
            values.put(EventLogStore.ALARM_LABEL, title == null ? "" : title);
            values.put(EventLogStore.DETAILS, details);
            values.put(EventLogStore.PROFILE_ID, profileId);
            values.put(EventLogStore.PROFILE_NAME, profileName);
            values.put(EventLogStore.EVENT_KEY, eventKey);
            values.put(EventLogStore.MINUTES, minutes);
            values.put(EventLogStore.SLOT, slot);
            values.put(EventLogStore.RANG_SECONDS, rangSeconds);
            values.put(EventLogStore.SNOOZE_COUNT, snoozeCount);
            values.put(EventLogStore.SNOOZES, snoozes);
            values.put(EventLogStore.TOTAL_SECONDS, totalSeconds);
            return values;
        }

        static Entry from(Cursor c) {
            final Entry entry = new Entry();
            entry.id = c.getLong(0);
            entry.time = c.getLong(1);
            entry.type = c.getString(2);
            entry.title = c.isNull(3) ? "" : c.getString(3);
            entry.details = c.isNull(4) ? null : c.getString(4);
            entry.profileId = c.getLong(5);
            entry.profileName = c.isNull(6) ? null : c.getString(6);
            entry.eventKey = c.isNull(7) ? null : c.getString(7);
            entry.minutes = c.getInt(8);
            entry.slot = c.getInt(9);
            entry.rangSeconds = c.getInt(10);
            entry.snoozeCount = c.getInt(11);
            entry.snoozes = c.isNull(12) ? null : c.getString(12);
            entry.totalSeconds = c.getInt(13);
            return entry;
        }
    }

    // ---------------------------------------------------------------------------------------
    // Keep time

    public static int getKeepDays(Context context) {
        final SharedPreferences prefs = DeskClockApplication.getDefaultSharedPreferences(context);
        int days;
        try {
            days = prefs.getInt(KEY_KEEP_DAYS, DEFAULT_KEEP_DAYS);
        } catch (ClassCastException e) {
            // A value of another type, for example from a hand-edited backup.
            days = DEFAULT_KEEP_DAYS;
        }
        return clampKeepDays(days);
    }

    /** Stores how many days entries are kept and removes older ones right away. */
    public static void setKeepDays(Context context, int days) {
        DeskClockApplication.getDefaultSharedPreferences(context).edit()
            .putInt(KEY_KEEP_DAYS, clampKeepDays(days)).apply();
        final Context appContext = context.getApplicationContext();
        com.best.deskclock.base.AppExecutors.getDiskIO().execute(() -> prune(appContext));
    }

    /** @return for example "30 days" */
    public static String describeDays(Context context, int days) {
        return context.getResources().getQuantityString(R.plurals.alarm_log_days, days, days);
    }

    /** @return the summary of the entry in the main settings, for example "Entries are kept 30 days" */
    public static String describeKeep(Context context, int days) {
        return context.getString(R.string.alarm_log_entry_summary, describeDays(context, days));
    }

    public static int clampKeepDays(int days) {
        return Math.max(MIN_KEEP_DAYS, Math.min(MAX_KEEP_DAYS, days));
    }

    /**
     * Removes entries older than the keep time. This also covers the app's technical entries in
     * the same table, which were never removed before.
     */
    public static void prune(Context context) {
        try {
            final long cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(getKeepDays(context));
            context.getContentResolver().delete(EventLogStore.CONTENT_URI,
                EventLogStore.TIMESTAMP + "<?", new String[]{String.valueOf(cutoff)});
        } catch (Exception e) {
            LogUtils.e("CalendarAlarmLog: could not remove old entries", e);
        }
    }

    // ---------------------------------------------------------------------------------------
    // Writing

    /**
     * Runs a snooze or dismiss: an entry it writes for it says how the user did it.
     */
    public static void withSource(@Nullable String source, Runnable action) {
        final String previous = sSource.get();
        sSource.set(source);
        try {
            action.run();
        } finally {
            if (previous == null) {
                sSource.remove();
            } else {
                sSource.set(previous);
            }
        }
    }

    /**
     * Writes an entry for a calendar alarm. Never throws: the log must not get in the way of an alarm.
     */
    public static void record(Context context, AlarmInstance instance, String type, int minutes,
                              @Nullable String details) {
        try {
            final ContentResolver cr = context.getContentResolver();
            final Entry entry = new Entry();
            entry.time = System.currentTimeMillis();
            entry.type = type;
            entry.title = instance.mLabel == null ? "" : instance.mLabel;
            entry.minutes = minutes;
            entry.details = details;
            final String source = sSource.get();
            if (source != null && ((SNOOZED.equals(type) && details == null)
                || (DISMISSED.equals(type) && DISMISSED_BY_USER.equals(details)))) {
                entry.details = source;
            }
            if (instance.mAlarmId != null) {
                final CalendarAlarmEvent event = CalendarAlarmEvent.getEventForAlarm(cr, instance.mAlarmId);
                if (event != null) {
                    entry.eventKey = event.eventKey;
                    entry.slot = slotOf(event, instance.mAlarmId);
                    if (event.title != null && !event.title.isEmpty()) {
                        // The alarm's label may be hidden on the lock screen; the log has the title.
                        entry.title = event.title;
                    }
                    final CalendarProfile profile = CalendarProfile.getProfile(cr, event.profileId);
                    entry.profileId = event.profileId;
                    entry.profileName = profile == null ? null : displayName(profile);
                }
            }
            if (DISMISSED.equals(type) || SNOOZED.equals(type) || NOT_ANSWERED.equals(type)) {
                entry.rangSeconds = secondsRinging(cr, entry);
            }
            if (DISMISSED.equals(type) || NOT_ANSWERED.equals(type)) {
                entry.snoozeCount = Math.max(0, instance.mSnoozeCount);
                if (entry.snoozeCount > 0) {
                    entry.snoozes = snoozesByLength(cr, entry);
                    entry.totalSeconds = secondsSinceFirstRang(cr, entry);
                }
            }
            // The counters since the start (#113), before the entry is in the log they start from.
            WidgetStats.countSinceStart(context, entry);
            insert(context, entry);
        } catch (Exception e) {
            LogUtils.e("CalendarAlarmLog: could not write " + type, e);
        }
    }

    /**
     * Writes that the profile's Tasker task was started, or why not. Never throws.
     *
     * @param status  how it went: a {@link TaskerBridge.Status}
     * @param trigger the task's %mca_trigger
     */
    public static void recordTasker(Context context, CalendarAlarmEvent event, CalendarProfile profile,
                                    String trigger, TaskerBridge.Status status) {
        try {
            final Entry entry = new Entry();
            entry.time = System.currentTimeMillis();
            entry.type = TASKER;
            entry.title = event.title == null ? "" : event.title;
            entry.details = status.name() + ";" + trigger + ";" + profile.taskerTask;
            entry.profileId = profile.id;
            entry.profileName = displayName(profile);
            entry.eventKey = event.eventKey;
            entry.slot = SLOT_UNKNOWN;
            insert(context, entry);
        } catch (Exception e) {
            LogUtils.e("CalendarAlarmLog: could not write " + TASKER, e);
        }
    }

    /** Writes that Focus went on until {@code end} for an event. Never throws. */
    static void recordFocusOn(Context context, @Nullable CalendarProfile profile, @Nullable String title, long end) {
        recordFocus(context, profile, title, String.valueOf(end));
    }

    /**
     * Writes that Focus went off for an event, turned off by the user or at its end. The profile
     * is {@code null} when the event or profile is gone. Never throws.
     */
    static void recordFocusOff(Context context, @Nullable CalendarProfile profile, @Nullable String title,
                               boolean byUser) {
        recordFocus(context, profile, title, byUser ? FOCUS_OFF_BY_USER : "");
    }

    private static void recordFocus(Context context, @Nullable CalendarProfile profile, @Nullable String title,
                                    String details) {
        try {
            final Entry entry = new Entry();
            entry.time = System.currentTimeMillis();
            entry.type = FOCUS;
            entry.title = title == null ? "" : title;
            entry.details = details;
            if (profile != null) {
                entry.profileId = profile.id;
                entry.profileName = displayName(profile);
            }
            entry.slot = SLOT_UNKNOWN;
            insert(context, entry);
        } catch (Exception e) {
            LogUtils.e("CalendarAlarmLog: could not write " + FOCUS, e);
        }
    }

    /** Writes that the task list {@code listName} was finished with OK. Never throws. */
    public static void recordTaskListDone(Context context, long profileId, @Nullable String profileName,
                                          @Nullable String eventKey, @Nullable String title, String listName) {
        try {
            final Entry entry = new Entry();
            entry.time = System.currentTimeMillis();
            entry.type = TASK_LIST;
            entry.title = title == null ? "" : title;
            entry.details = listName;
            entry.profileId = profileId;
            entry.profileName = profileName;
            entry.eventKey = eventKey;
            entry.slot = SLOT_UNKNOWN;
            insert(context, entry);
        } catch (Exception e) {
            LogUtils.e("CalendarAlarmLog: could not write " + TASK_LIST, e);
        }
    }

    /** @return the log line of a Tasker entry, from its details "status;trigger;task" */
    static String describeTasker(Context context, @Nullable String details) {
        final String[] parts = details == null ? new String[0] : details.split(";", 3);
        final String status = parts.length > 0 ? parts[0] : "";
        final String trigger = parts.length > 1 ? parts[1] : "";
        final String task = parts.length > 2 ? parts[2] : "";
        final String when = context.getString(switch (trigger) {
            case CalendarTasker.TRIGGER_BEFORE_START -> R.string.tasker_when_before_start;
            case CalendarTasker.TRIGGER_BEFORE_END -> R.string.tasker_when_before_end;
            case CalendarTasker.TRIGGER_END -> R.string.tasker_when_end;
            case CalendarTasker.TRIGGER_SNOOZE -> R.string.tasker_trigger_snooze;
            case CalendarTasker.TRIGGER_SNOOZE_RING -> R.string.tasker_trigger_snooze_ring;
            case CalendarTasker.TRIGGER_TEST -> R.string.tasker_trigger_test;
            default -> R.string.tasker_when_start;
        });
        final TaskerBridge.Status parsed = taskerStatus(status);
        if (parsed == TaskerBridge.Status.OK) {
            return context.getString(R.string.alarm_log_tasker_started, task, when);
        }
        return context.getString(R.string.alarm_log_tasker_not_started, task, when,
            parsed == null ? status : context.getString(TaskerBridge.describe(parsed)));
    }

    /** @return the status of a Tasker entry's details, or {@code null} if unknown */
    @Nullable
    private static TaskerBridge.Status taskerStatus(@Nullable String details) {
        final String name = details == null ? "" : details.split(";", 2)[0];
        for (TaskerBridge.Status status : TaskerBridge.Status.values()) {
            if (status.name().equals(name)) {
                return status;
            }
        }
        return null;
    }

    /**
     * Writes that the alarm of an event stayed quiet because it or its profile was switched off.
     * Written once, when the event has started, and only if nothing else was written for it.
     */
    static void recordSkippedIfNothingLogged(Context context, CalendarProfile profile, CalendarAlarmEvent event,
                                             String reason) {
        try {
            if (hasEntryForEvent(context.getContentResolver(), profile.id, event.eventKey)) {
                return;
            }
            final Entry entry = new Entry();
            final long minute = TimeUnit.MINUTES.toMillis(1);
            // An all-day event rings at its all-day time, without the offset (#71).
            final long ringTime = CalendarAlarmInfo.isAllDay(event) ? event.begin
                : event.begin - profile.getOffsetMillis();
            // When it would have rung, so the entry is in its place in the list.
            entry.time = ringTime - Math.floorMod(ringTime, minute);
            entry.type = SKIPPED;
            entry.title = event.title;
            entry.details = reason;
            entry.profileId = profile.id;
            entry.profileName = displayName(profile);
            entry.eventKey = event.eventKey;
            entry.slot = SLOT_EARLY;
            insert(context, entry);
        } catch (Exception e) {
            LogUtils.e("CalendarAlarmLog: could not write a skipped alarm", e);
        }
    }

    /**
     * Writes that a profile was switched off until a set time, or is on again after such a pause.
     * The title is the profile's name. Never throws.
     *
     * @param type    {@link #PAUSED} or {@link #RESUMED}
     * @param details for PAUSED the end of the pause in milliseconds, for RESUMED how it ended
     */
    static void recordPause(Context context, CalendarProfile profile, String type, String details) {
        try {
            final Entry entry = new Entry();
            entry.time = System.currentTimeMillis();
            entry.type = type;
            entry.title = displayName(profile);
            entry.details = details;
            entry.profileId = profile.id;
            entry.profileName = displayName(profile);
            insert(context, entry);
        } catch (Exception e) {
            LogUtils.e("CalendarAlarmLog: could not write " + type, e);
        }
    }

    /**
     * Writes a calendar check if it added, changed or removed alarms, could not read the
     * calendars, or was started by the user; every check if {@link #KEY_LOG_ALL_CHECKS} is on.
     * Details hold "trigger;added;changed;removed;unreadable".
     */
    public static void recordCheck(Context context, String trigger, int added, int changed, int removed,
                                   boolean unreadable) {
        try {
            final boolean all = DeskClockApplication.getDefaultSharedPreferences(context)
                .getBoolean(KEY_LOG_ALL_CHECKS, false);
            if (!all && added == 0 && changed == 0 && removed == 0 && !unreadable
                && !TRIGGER_MANUAL.equals(trigger)) {
                return;
            }
            if (!all && unreadable && added == 0 && changed == 0 && removed == 0
                && !TRIGGER_MANUAL.equals(trigger) && lastCheckWasUnreadable(context)) {
                // Said once until the calendars can be read again.
                return;
            }
            final Entry entry = new Entry();
            entry.time = System.currentTimeMillis();
            entry.type = CHECK;
            entry.title = "";
            entry.details = trigger + ";" + added + ";" + changed + ";" + removed + ";" + (unreadable ? 1 : 0);
            insert(context, entry);
        } catch (Exception e) {
            LogUtils.e("CalendarAlarmLog: could not write a calendar check", e);
        }
    }

    /**
     * Writes that the check of a profile failed, or the whole check for {@code null}. At most
     * once a day per profile, so a check that fails every time does not fill the log. Never throws.
     */
    public static void recordCheckFailed(Context context, @Nullable CalendarProfile profile) {
        try {
            final long now = System.currentTimeMillis();
            final long profileId = profile == null ? CalendarProfile.INVALID_ID : profile.id;
            try (Cursor c = context.getContentResolver().query(EventLogStore.CONTENT_URI,
                new String[]{EventLogStore._ID},
                EventLogStore.EVENT_TYPE + "=? AND " + EventLogStore.PROFILE_ID + "=? AND "
                    + EventLogStore.TIMESTAMP + ">?",
                new String[]{CHECK_FAILED, String.valueOf(profileId),
                    String.valueOf(now - TimeUnit.DAYS.toMillis(1))}, null)) {
                if (c != null && c.moveToFirst()) {
                    return;
                }
            }
            final Entry entry = new Entry();
            entry.time = now;
            entry.type = CHECK_FAILED;
            entry.title = profile == null ? "" : displayName(profile);
            entry.profileId = profileId;
            entry.profileName = profile == null ? null : displayName(profile);
            insert(context, entry);
        } catch (Exception e) {
            LogUtils.e("CalendarAlarmLog: could not write a failed check", e);
        }
    }

    /** @return {@code true} for a failed check that belongs to no profile. */
    private static boolean isWholeCheckFailure(Entry entry) {
        return CHECK_FAILED.equals(entry.type) && entry.profileId == CalendarProfile.INVALID_ID
            && entry.profileName == null;
    }

    private static boolean lastCheckWasUnreadable(Context context) {
        try (Cursor c = context.getContentResolver().query(EventLogStore.CONTENT_URI,
            new String[]{EventLogStore.DETAILS}, EventLogStore.EVENT_TYPE + "=?", new String[]{CHECK},
            EventLogStore.TIMESTAMP + " DESC LIMIT 1")) {
            return c != null && c.moveToFirst() && !c.isNull(0) && c.getString(0).endsWith(";1");
        }
    }

    private static String describeCheck(Context context, @Nullable String details) {
        final String[] parts = details == null ? new String[0] : details.split(";");
        final int added = parts.length > 1 ? parseInt(parts[1]) : 0;
        final int changed = parts.length > 2 ? parseInt(parts[2]) : 0;
        final int removed = parts.length > 3 ? parseInt(parts[3]) : 0;
        final boolean unreadable = parts.length > 4 && "1".equals(parts[4]);
        final List<String> what = new ArrayList<>();
        if (unreadable) {
            what.add(context.getString(R.string.alarm_log_check_unreadable));
        }
        if (added > 0) {
            what.add(context.getResources().getQuantityString(R.plurals.alarm_log_check_added, added, added));
        }
        if (changed > 0) {
            what.add(context.getResources().getQuantityString(R.plurals.alarm_log_check_changed, changed, changed));
        }
        if (removed > 0) {
            what.add(context.getResources().getQuantityString(R.plurals.alarm_log_check_removed, removed, removed));
        }
        if (what.isEmpty()) {
            what.add(context.getString(R.string.alarm_log_check_no_changes));
        }
        return android.text.TextUtils.join(", ", what);
    }

    private static int parseInt(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** @return {@code true} for a calendar check rather than an alarm. */
    public static boolean isCheck(Entry entry) {
        return CHECK.equals(entry.type);
    }

    /** @return why a calendar check ran, for example "Regular check" */
    private static String describeTrigger(Context context, @Nullable String details) {
        final String trigger = details == null ? "" : details.split(";")[0];
        return context.getString(switch (trigger) {
            case TRIGGER_INTERVAL -> R.string.alarm_log_trigger_interval;
            case TRIGGER_CHANGE -> R.string.alarm_log_trigger_change;
            case TRIGGER_BOOT -> R.string.alarm_log_trigger_boot;
            case TRIGGER_TIME_CHANGE -> R.string.alarm_log_trigger_time;
            case TRIGGER_APP -> R.string.alarm_log_trigger_app;
            case TRIGGER_MANUAL -> R.string.alarm_log_trigger_manual;
            default -> R.string.alarm_log_trigger_other;
        });
    }

    @VisibleForTesting
    static void insert(Context context, Entry entry) {
        context.getContentResolver().insert(EventLogStore.CONTENT_URI, entry.toValues());
        prune(context);
    }

    /**
     * Removes the "rang" entry just written for the instance: it did not ring after all, it waits
     * for another alarm that is ringing.
     */
    public static void forgetLastRang(Context context, AlarmInstance instance) {
        try {
            if (instance.mAlarmId == null) {
                return;
            }
            final ContentResolver cr = context.getContentResolver();
            final CalendarAlarmEvent event = CalendarAlarmEvent.getEventForAlarm(cr, instance.mAlarmId);
            if (event == null) {
                return;
            }
            final int slot = slotOf(event, instance.mAlarmId);
            final long since = System.currentTimeMillis() - TimeUnit.MINUTES.toMillis(5);
            try (Cursor c = cr.query(EventLogStore.CONTENT_URI, new String[]{EventLogStore._ID, EventLogStore.EVENT_TYPE},
                EventLogStore.PROFILE_ID + "=? AND " + EventLogStore.EVENT_KEY + "=? AND " + EventLogStore.SLOT
                    + "=? AND " + EventLogStore.TIMESTAMP + ">=? AND " + NOT_A_NOTE,
                new String[]{String.valueOf(event.profileId), event.eventKey, String.valueOf(slot), String.valueOf(since),
                    RING_MODE},
                EventLogStore.TIMESTAMP + " DESC, " + EventLogStore._ID + " DESC LIMIT 1")) {
                if (c != null && c.moveToFirst() && RANG.equals(c.getString(1))) {
                    cr.delete(EventLogStore.CONTENT_URI, EventLogStore._ID + "=?",
                        new String[]{String.valueOf(c.getLong(0))});
                }
            }
        } catch (Exception e) {
            LogUtils.e("CalendarAlarmLog: could not take back a rang entry", e);
        }
    }

    /**
     * The event of a profile got a new key (a repeating event's occurrence became its own event
     * when it was extended): its entries move along, so its history stays in one piece.
     */
    static void renameEventKey(ContentResolver cr, long profileId, String oldKey, String newKey) {
        if (oldKey == null || newKey == null || oldKey.equals(newKey)) {
            return;
        }
        try {
            final ContentValues values = new ContentValues();
            values.put(EventLogStore.EVENT_KEY, newKey);
            cr.update(EventLogStore.CONTENT_URI, values,
                EventLogStore.PROFILE_ID + "=? AND " + EventLogStore.EVENT_KEY + "=?",
                new String[]{String.valueOf(profileId), oldKey});
        } catch (Exception e) {
            LogUtils.e("CalendarAlarmLog: could not move the entries of " + oldKey, e);
        }
    }

    /** Removes every entry, for a reset of the app. */
    public static void clearAll(Context context) {
        try {
            context.getContentResolver().delete(EventLogStore.CONTENT_URI, null, null);
        } catch (Exception e) {
            LogUtils.e("CalendarAlarmLog: could not clear the log", e);
        }
    }

    static boolean hasEntryForEvent(ContentResolver cr, long profileId, String eventKey) {
        try (Cursor c = cr.query(EventLogStore.CONTENT_URI,
            new String[]{EventLogStore._ID},
            EventLogStore.PROFILE_ID + "=? AND " + EventLogStore.EVENT_KEY + "=?",
            new String[]{String.valueOf(profileId), eventKey}, null)) {
            return c != null && c.moveToFirst();
        }
    }

    /**
     * @return how many seconds the alarm of the entry has been ringing: since its last "rang"
     * entry, if nothing else was written for it since; otherwise 0, for example when a snoozed
     * alarm is dismissed from the notification
     */
    @VisibleForTesting
    static int secondsRinging(ContentResolver cr, Entry entry) {
        if (entry.eventKey == null) {
            return 0;
        }
        try (Cursor c = cr.query(EventLogStore.CONTENT_URI,
            new String[]{EventLogStore.EVENT_TYPE, EventLogStore.TIMESTAMP},
            EventLogStore.PROFILE_ID + "=? AND " + EventLogStore.EVENT_KEY + "=? AND " + EventLogStore.SLOT + "=? AND "
                + NOT_A_NOTE,
            new String[]{String.valueOf(entry.profileId), entry.eventKey, String.valueOf(entry.slot), RING_MODE},
            EventLogStore.TIMESTAMP + " DESC, " + EventLogStore._ID + " DESC LIMIT 1")) {
            if (c == null || !c.moveToFirst() || !RANG.equals(c.getString(0))) {
                return 0;
            }
            final long seconds = (entry.time - c.getLong(1)) / 1000L;
            // At least one second, so a quick tap still says it rang.
            return (int) Math.max(1, Math.min(seconds, Integer.MAX_VALUE));
        } catch (Exception e) {
            LogUtils.e("CalendarAlarmLog: could not find when the alarm started ringing", e);
            return 0;
        }
    }

    /** @return seconds since the entry's alarm first rang, 0 if that is not in the log */
    @VisibleForTesting
    static int secondsSinceFirstRang(ContentResolver cr, Entry entry) {
        if (entry.eventKey == null) {
            return 0;
        }
        try (Cursor c = cr.query(EventLogStore.CONTENT_URI, new String[]{EventLogStore.TIMESTAMP},
            EventLogStore.PROFILE_ID + "=? AND " + EventLogStore.EVENT_KEY + "=? AND " + EventLogStore.SLOT
                + "=? AND " + EventLogStore.EVENT_TYPE + "=?",
            new String[]{String.valueOf(entry.profileId), entry.eventKey, String.valueOf(entry.slot), RANG},
            EventLogStore.TIMESTAMP + " ASC LIMIT 1")) {
            if (c == null || !c.moveToFirst()) {
                return 0;
            }
            final long seconds = (entry.time - c.getLong(0)) / 1000L;
            return (int) Math.max(1, Math.min(seconds, Integer.MAX_VALUE));
        } catch (Exception e) {
            LogUtils.e("CalendarAlarmLog: could not find when the alarm first rang", e);
            return 0;
        }
    }

    /**
     * @return the snoozes of the entry's alarm by length, shortest first, for example
     * "5:3,10:2,30:2", or null if none are in the log
     */
    @VisibleForTesting
    @Nullable
    static String snoozesByLength(ContentResolver cr, Entry entry) {
        if (entry.eventKey == null) {
            return null;
        }
        final java.util.TreeMap<Integer, Integer> counts = new java.util.TreeMap<>();
        try (Cursor c = cr.query(EventLogStore.CONTENT_URI, new String[]{EventLogStore.MINUTES},
            EventLogStore.PROFILE_ID + "=? AND " + EventLogStore.EVENT_KEY + "=? AND " + EventLogStore.SLOT
                + "=? AND " + EventLogStore.EVENT_TYPE + " IN (?,?)",
            new String[]{String.valueOf(entry.profileId), entry.eventKey, String.valueOf(entry.slot), SNOOZED,
                AUTO_SNOOZED}, null)) {
            while (c != null && c.moveToNext()) {
                counts.merge(c.getInt(0), 1, Integer::sum);
            }
        } catch (Exception e) {
            LogUtils.e("CalendarAlarmLog: could not count the snoozes", e);
            return null;
        }
        if (counts.isEmpty()) {
            return null;
        }
        final StringBuilder sb = new StringBuilder();
        for (Map.Entry<Integer, Integer> count : counts.entrySet()) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(count.getKey()).append(':').append(count.getValue());
        }
        return sb.toString();
    }

    public static int slotOf(CalendarAlarmEvent event, long alarmId) {
        if (alarmId == event.endAlarmId) {
            return SLOT_END;
        }
        if (alarmId == event.beforeEndAlarmId) {
            return SLOT_BEFORE_END;
        }
        if (alarmId == event.startAlarmId) {
            return SLOT_START;
        }
        if (alarmId == event.alarmId) {
            // The alarm at the ring time: the start itself without an offset.
            return SLOT_EARLY;
        }
        return SLOT_UNKNOWN;
    }

    public static String displayName(CalendarProfile profile) {
        return profile.name == null || profile.name.isEmpty() ? profile.calendarName : profile.name;
    }

    /**
     * A deleted profile's entries stay in the log under the name the profile had, and no longer
     * belong to an id that a new profile could get.
     */
    static void detachProfile(Context context, long profileId) {
        try {
            final ContentResolver cr = context.getContentResolver();
            final CalendarProfile profile = CalendarProfile.getProfileOrDeleted(cr, profileId);
            final ContentValues values = new ContentValues();
            values.put(EventLogStore.PROFILE_ID, CalendarProfile.INVALID_ID);
            if (profile != null) {
                // The latest name, which is the one the user knows.
                values.put(EventLogStore.PROFILE_NAME, displayName(profile));
            }
            cr.update(EventLogStore.CONTENT_URI, values,
                EventLogStore.PROFILE_ID + "=?", new String[]{String.valueOf(profileId)});
        } catch (Exception e) {
            LogUtils.e("CalendarAlarmLog: could not keep the entries of profile " + profileId, e);
        }
    }

    /** A profile was deleted permanently: its entries go with it. */
    static void deleteProfileEntries(Context context, long profileId) {
        try {
            context.getContentResolver().delete(EventLogStore.CONTENT_URI,
                EventLogStore.EVENT_TYPE + " LIKE '" + TYPE_PREFIX + "%' AND " + EventLogStore.PROFILE_ID + "=?",
                new String[]{String.valueOf(profileId)});
        } catch (Exception e) {
            LogUtils.e("CalendarAlarmLog: could not remove the entries of profile " + profileId, e);
        }
    }

    // ---------------------------------------------------------------------------------------
    // Reading

    /**
     * @param profileId a profile's id for its history, or {@link CalendarProfile#INVALID_ID} for all
     * @return the alarm entries within the keep time, newest first
     */
    @NonNull
    public static List<Entry> getEntries(Context context, long profileId) {
        return getEntriesSince(context, profileId,
            System.currentTimeMillis() - TimeUnit.DAYS.toMillis(getKeepDays(context)));
    }

    /**
     * @return the entries from {@code since} on, newest first, of one profile or of all
     *     ({@link CalendarProfile#INVALID_ID})
     */
    public static List<Entry> getEntriesSince(Context context, long profileId, long since) {
        final List<Entry> entries = new ArrayList<>();
        final long cutoff = since;
        String selection = EventLogStore.EVENT_TYPE + " LIKE '" + TYPE_PREFIX + "%' AND "
            + EventLogStore.TIMESTAMP + ">=?";
        final List<String> args = new ArrayList<>();
        args.add(String.valueOf(cutoff));
        if (profileId != CalendarProfile.INVALID_ID) {
            selection += " AND " + EventLogStore.PROFILE_ID + "=?";
            args.add(String.valueOf(profileId));
        }
        try (Cursor c = context.getContentResolver().query(EventLogStore.CONTENT_URI, COLUMNS,
            selection, args.toArray(new String[0]),
            EventLogStore.TIMESTAMP + " DESC, " + EventLogStore._ID + " DESC")) {
            while (c != null && c.moveToNext()) {
                entries.add(Entry.from(c));
            }
        } catch (Exception e) {
            LogUtils.e("CalendarAlarmLog: could not read the log", e);
        }
        return entries;
    }

    /**
     * @return the current names of the profiles by id, to show entries with the name a profile
     * has now
     */
    @NonNull
    public static Map<Long, String> currentProfileNames(ContentResolver cr) {
        final Map<Long, String> names = new HashMap<>();
        for (CalendarProfile profile : CalendarProfile.getProfiles(cr)) {
            names.put(profile.id, displayName(profile));
        }
        return names;
    }

    /** @return the event title of the entry, or a placeholder for an event without one */
    @NonNull
    public static String title(Context context, Entry entry) {
        if (isCheck(entry) || isWholeCheckFailure(entry)) {
            return context.getString(R.string.alarm_log_check_title);
        }
        return entry.title == null || entry.title.isEmpty()
            ? context.getString(R.string.calendar_alarm_hidden_title) : entry.title;
    }

    /**
     * @return the line under the title, for example "Sun, 29 Nov, 07:00 · Work · Snoozed for 10 min"
     * @param names       the current profile names, see {@link #currentProfileNames(ContentResolver)}
     * @param withProfile {@code false} in a profile's own history, where the name is the title
     */
    @NonNull
    public static String describeLine(Context context, Entry entry, Map<Long, String> names, boolean withProfile) {
        // In a profile's history the time is shown large above, so the line only has the day.
        final String when = android.text.format.DateUtils.formatDateTime(context, entry.time,
            android.text.format.DateUtils.FORMAT_SHOW_WEEKDAY | android.text.format.DateUtils.FORMAT_ABBREV_WEEKDAY
                | android.text.format.DateUtils.FORMAT_SHOW_DATE | android.text.format.DateUtils.FORMAT_ABBREV_MONTH
                | (withProfile ? android.text.format.DateUtils.FORMAT_SHOW_TIME : 0));
        final StringBuilder line = new StringBuilder(when);
        if (isCheck(entry)) {
            // All profiles: says why the check ran instead.
            line.append(" · ").append(describeTrigger(context, entry.details));
        } else if (withProfile && !isWholeCheckFailure(entry)) {
            line.append(" · ").append(profileLabel(context, entry, names));
        }
        line.append(" · ").append(describeOutcome(context, entry));
        return line.toString();
    }

    /** @return the profile's current name, or the name it had if it was deleted */
    @NonNull
    public static String profileLabel(Context context, Entry entry, Map<Long, String> names) {
        final String current = names.get(entry.profileId);
        if (current != null) {
            return current;
        }
        if (entry.profileName != null && !entry.profileName.isEmpty()) {
            return context.getString(R.string.alarm_log_profile_deleted, entry.profileName);
        }
        return context.getString(R.string.alarm_log_profile_unknown);
    }

    private static String describeRingMode(Context context, @Nullable String reason) {
        if (reason == null) {
            return "";
        }
        return switch (reason) {
            case CalendarRingMode.REASON_SILENCED -> context.getString(R.string.alarm_log_ring_mode_silenced);
            case CalendarRingMode.REASON_VIBRATE -> context.getString(R.string.alarm_log_ring_mode_vibrate);
            case CalendarRingMode.REASON_FLASH -> context.getString(R.string.alarm_log_ring_mode_flash);
            case CalendarRingMode.REASON_VIBRATE_FLASH -> context.getString(R.string.alarm_log_ring_mode_vibrate_flash);
            case CalendarRingMode.REASON_UNCHECKED -> context.getString(R.string.alarm_log_ring_mode_unchecked);
            default -> reason;
        };
    }

    /**
     * @return what happened, for example "Snoozed for 10 min" or "Skipped: not near the Wi-Fi"
     */
    @NonNull
    public static String describeOutcome(Context context, Entry entry) {
        final String type = entry.type == null ? "" : entry.type;
        String text = switch (type) {
            case RANG -> RANG_AFTER_OTHER.equals(entry.details)
                ? (entry.minutes > 0
                    ? context.getString(R.string.alarm_log_rang_late_after_other, entry.minutes)
                    : context.getString(R.string.alarm_log_rang_after_other))
                : (entry.minutes > 0
                    ? context.getString(R.string.alarm_log_rang_late, entry.minutes)
                    : context.getString(R.string.alarm_log_rang))
                    + (entry.details != null && entry.details.startsWith(RANG_FALLBACK_PREFIX)
                    ? " · " + context.getString(R.string.alarm_log_rang_fallback,
                        entry.details.substring(RANG_FALLBACK_PREFIX.length()))
                    : RANG_WIFI_UNCHECKED.equals(entry.details)
                    ? " · " + context.getString(R.string.alarm_log_rang_wifi_unchecked)
                    : RANG_DECISION_FAILED.equals(entry.details)
                    ? " · " + context.getString(R.string.alarm_log_rang_decision_failed)
                    : "");
            case DISMISSED -> describeDismissed(context, entry);
            case DISMISSED_EARLY -> context.getString(R.string.alarm_log_dismissed_early);
            case SNOOZED -> withSource(context, entry.details, entry.rangSeconds > 0
                ? context.getString(R.string.alarm_log_snoozed_after, entry.minutes,
                    describeDuration(context, entry.rangSeconds))
                : context.getString(R.string.alarm_log_snoozed, entry.minutes));
            case AUTO_SNOOZED -> context.getString(R.string.alarm_log_auto_snoozed, entry.minutes);
            case NOT_ANSWERED -> withTotalAndSnoozes(context, entry, entry.rangSeconds > 0
                ? context.getString(R.string.alarm_log_timeout_after, describeDuration(context, entry.rangSeconds))
                : context.getString(R.string.alarm_log_not_answered));
            case MISSED -> context.getString(R.string.alarm_log_missed);
            case REPLACED -> context.getString(R.string.alarm_log_replaced);
            case CHECK -> describeCheck(context, entry.details);
            case CHECK_FAILED -> context.getString(R.string.alarm_log_check_failed);
            case EXTENDED -> context.getString(R.string.alarm_log_extended, entry.minutes,
                formatTime(context, parseLong(entry.details)));
            case NOT_EXTENDED -> describeNotExtended(context, entry.details);
            case START_MOVED -> context.getString(R.string.alarm_log_start_moved,
                formatTime(context, parseLong(entry.details)));
            case SKIPPED -> context.getString(R.string.alarm_log_skipped, describeSkip(context, entry.details));
            case PAUSED -> context.getString(R.string.alarm_log_paused, formatDateTime(context, parseLong(entry.details)));
            case RESUMED -> context.getString(RESUMED_MANUAL.equals(entry.details)
                ? R.string.alarm_log_resumed_manual : R.string.alarm_log_resumed_auto);
            case SILENCED -> entry.details == null || entry.details.isEmpty()
                ? context.getString(R.string.alarm_log_silenced)
                : context.getString(R.string.alarm_log_silenced_until, formatDateTime(context, parseLong(entry.details)));
            case RING_MODE -> describeRingMode(context, entry.details);
            case TASKER -> describeTasker(context, entry.details);
            case FOCUS -> entry.details == null || entry.details.isEmpty()
                ? context.getString(R.string.focus_off)
                : FOCUS_OFF_BY_USER.equals(entry.details) ? context.getString(R.string.focus_off_by_user)
                : context.getString(R.string.focus_on_until, formatTime(context, parseLong(entry.details)));
            case TASK_LIST -> context.getString(R.string.alarm_log_task_list_done,
                entry.details == null ? "" : entry.details);
            case SOUND_BACK -> context.getString(RESUMED_MANUAL.equals(entry.details)
                ? R.string.alarm_log_sound_back_manual : R.string.alarm_log_sound_back_auto);
            default -> type;
        };
        if (entry.slot == SLOT_END) {
            text = context.getString(R.string.alarm_log_at_end, text);
        } else if (entry.slot == SLOT_BEFORE_END) {
            text = context.getString(R.string.alarm_log_before_end, text);
        } else if (entry.slot == SLOT_START) {
            // The second alarm of an event that also rings before its start.
            text = context.getString(R.string.alarm_log_at_start, text);
        }
        return text;
    }

    private static String describeNotExtended(Context context, @Nullable String details) {
        if (NOT_EXTENDED_NO_PERMISSION.equals(details)) {
            return context.getString(R.string.calendar_alarm_extend_no_permission);
        }
        if (details != null && details.startsWith(NOT_EXTENDED_UNDONE + ":")) {
            return context.getString(R.string.calendar_alarm_extend_reverted,
                formatTime(context, parseLong(details.substring(NOT_EXTENDED_UNDONE.length() + 1))));
        }
        return context.getString(R.string.alarm_log_extend_failed);
    }

    private static String formatDateTime(Context context, long millis) {
        return millis <= 0 ? "?" : android.text.format.DateUtils.formatDateTime(context, millis,
            android.text.format.DateUtils.FORMAT_SHOW_WEEKDAY | android.text.format.DateUtils.FORMAT_ABBREV_WEEKDAY
                | android.text.format.DateUtils.FORMAT_SHOW_DATE | android.text.format.DateUtils.FORMAT_ABBREV_MONTH
                | android.text.format.DateUtils.FORMAT_SHOW_TIME);
    }

    private static String formatTime(Context context, long millis) {
        return millis <= 0 ? "?" : android.text.format.DateFormat.getTimeFormat(context).format(new java.util.Date(millis));
    }

    private static long parseLong(@Nullable String text) {
        try {
            return text == null ? -1 : Long.parseLong(text.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /**
     * Writes an entry about the event of a calendar alarm (its extension) without an alarm
     * instance at hand. Never throws.
     */
    static void recordForAlarm(Context context, long alarmId, String type, int minutes, @Nullable String details) {
        final java.util.List<AlarmInstance> instances =
            AlarmInstance.getInstancesByAlarmId(context.getContentResolver(), alarmId);
        final AlarmInstance instance = instances.isEmpty()
            ? new AlarmInstance(java.util.Calendar.getInstance(), alarmId) : instances.get(0);
        record(context, instance, type, minutes, details);
    }

    /** @return for example "Dismissed after 1 min 23 s · snoozed 2×" */
    private static String describeDismissed(Context context, Entry entry) {
        String text;
        if (DISMISSED_SNOOZE_LIMIT.equals(entry.details)) {
            text = context.getString(R.string.alarm_log_dismissed_snooze_limit);
        } else if (DISMISSED_APP_OFF.equals(entry.details)) {
            text = context.getString(R.string.alarm_log_dismissed_app_off);
        } else if (DISMISSED_PROFILE_OFF.equals(entry.details)) {
            text = context.getString(R.string.alarm_log_dismissed_profile_off);
        } else if (entry.rangSeconds > 0) {
            text = context.getString(R.string.alarm_log_dismissed_after, describeDuration(context, entry.rangSeconds));
        } else {
            text = context.getString(R.string.alarm_log_dismissed);
        }
        return withTotalAndSnoozes(context, entry, withSource(context, entry.details, text));
    }

    /** @return the text, then how the user did it, for example "with the volume button" */
    private static String withSource(Context context, @Nullable String source, String text) {
        final int id = sourceText(source);
        return id == 0 ? text : context.getString(R.string.alarm_log_with_source, text, context.getString(id));
    }

    private static int sourceText(@Nullable String source) {
        if (source == null) {
            return 0;
        }
        return switch (source) {
            case SOURCE_BUTTON -> R.string.alarm_log_source_button;
            case SOURCE_NOTIFICATION -> R.string.alarm_log_source_notification;
            case SOURCE_VOLUME -> R.string.alarm_log_source_volume;
            case SOURCE_POWER -> R.string.alarm_log_source_power;
            case SOURCE_FLIP -> R.string.alarm_log_source_flip;
            case SOURCE_SHAKE -> R.string.alarm_log_source_shake;
            case SOURCE_OTHER -> R.string.alarm_log_source_other;
            default -> 0;
        };
    }

    /** @return the text, then the total time and the snoozes, if the alarm was snoozed */
    private static String withTotalAndSnoozes(Context context, Entry entry, String text) {
        if (entry.totalSeconds > 0 && entry.snoozeCount > 0) {
            text = context.getString(R.string.alarm_log_with_snoozes, text,
                context.getString(R.string.alarm_log_total, describeDuration(context, entry.totalSeconds)));
        }
        if (entry.snoozeCount > 0) {
            String snoozes = context.getResources()
                .getQuantityString(R.plurals.alarm_log_snooze_count, entry.snoozeCount, entry.snoozeCount);
            final String lengths = describeSnoozeLengths(context, entry.snoozes);
            if (!lengths.isEmpty()) {
                snoozes = context.getString(R.string.alarm_log_snooze_lengths, snoozes, lengths);
            }
            text = context.getString(R.string.alarm_log_with_snoozes, text, snoozes);
        }
        return text;
    }

    /** @return for example "5 min: 3×, 10 min: 2×" from "5:3,10:2", or "" */
    private static String describeSnoozeLengths(Context context, @Nullable String snoozes) {
        if (snoozes == null || snoozes.isEmpty()) {
            return "";
        }
        final StringBuilder sb = new StringBuilder();
        for (String part : snoozes.split(",")) {
            final String[] pair = part.split(":");
            if (pair.length != 2) {
                continue;
            }
            final int minutes = parseInt(pair[0]);
            final int count = parseInt(pair[1]);
            if (minutes <= 0 || count <= 0) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(", ");
            }
            sb.append(context.getString(R.string.alarm_log_snooze_length_count, minutes, count));
        }
        return sb.toString();
    }

    /** @return for example "1 min 23 s", "45 s" or "2 min" */
    static String describeDuration(Context context, int seconds) {
        if (seconds >= 3600) {
            final int hours = seconds / 3600;
            final int minutes = seconds % 3600 / 60;
            return minutes == 0
                ? context.getString(R.string.alarm_log_duration_hours, hours)
                : context.getString(R.string.alarm_log_duration_hours_minutes, hours, minutes);
        }
        final int minutes = seconds / 60;
        final int rest = seconds % 60;
        if (minutes == 0) {
            return context.getString(R.string.alarm_log_duration_seconds, rest);
        }
        if (rest == 0) {
            return context.getString(R.string.alarm_log_duration_minutes, minutes);
        }
        return context.getString(R.string.alarm_log_duration_minutes_seconds, minutes, rest);
    }

    private static String describeSkip(Context context, @Nullable String reason) {
        if (reason == null) {
            return "";
        }
        return switch (reason) {
            case SKIP_WIFI_AWAY -> context.getString(R.string.alarm_log_skip_wifi_away);
            case SKIP_WIFI_UNKNOWN -> context.getString(R.string.alarm_log_skip_wifi_unknown);
            case SKIP_WIFI_OFF -> context.getString(R.string.alarm_log_skip_wifi_off);
            case SKIP_ALARM_OFF -> context.getString(R.string.alarm_log_skip_alarm_off);
            case SKIP_PROFILE_OFF -> context.getString(R.string.alarm_log_skip_profile_off);
            case SKIP_GLOBAL_OFF -> context.getString(R.string.alarm_log_skip_global_off);
            case SKIP_ARRIVED_LATE -> context.getString(R.string.alarm_log_skip_arrived_late);
            case SKIP_WIFI_NO_SCAN -> context.getString(R.string.alarm_log_skip_wifi_no_scan);
            default -> reason;
        };
    }

    /** @return {@code true} for entries that mean the alarm did not ring or was not answered. */
    public static boolean isProblem(Entry entry) {
        if (isCheck(entry)) {
            return entry.details != null && entry.details.endsWith(";1");
        }
        return SKIPPED.equals(entry.type) || MISSED.equals(entry.type) || NOT_ANSWERED.equals(entry.type)
            || CHECK_FAILED.equals(entry.type)
            || (RANG.equals(entry.type) && entry.minutes > 0)
            || (TASKER.equals(entry.type) && taskerStatus(entry.details) != TaskerBridge.Status.OK);
    }

    // ---------------------------------------------------------------------------------------
    // Backup

    /** A calendar check in backups: why it ran and what it changed. */
    private static final String JSON_CHECK = "check";
    private static final String JSON_PROFILE_DELETED = "profile_deleted";
    private static final String CHECK_TRIGGER = "trigger";
    private static final String CHECK_ADDED = "added";
    private static final String CHECK_CHANGED = "changed";
    private static final String CHECK_REMOVED = "removed";
    private static final String CHECK_UNREADABLE = "calendars_unreadable";

    /** @return a calendar check's details ("trigger;added;changed;removed;unreadable") as JSON */
    static JSONObject checkToJson(@Nullable String details) throws org.json.JSONException {
        final String[] parts = details == null ? new String[0] : details.split(";", -1);
        return new JSONObject()
            .put(CHECK_TRIGGER, parts.length > 0 ? parts[0] : "")
            .put(CHECK_ADDED, parts.length > 1 ? parseInt(parts[1]) : 0)
            .put(CHECK_CHANGED, parts.length > 2 ? parseInt(parts[2]) : 0)
            .put(CHECK_REMOVED, parts.length > 3 ? parseInt(parts[3]) : 0)
            .put(CHECK_UNREADABLE, parts.length > 4 && "1".equals(parts[4]));
    }

    /** @return the details as stored, from {@link #checkToJson} */
    static String checkFromJson(JSONObject check) {
        return check.optString(CHECK_TRIGGER) + ";" + check.optInt(CHECK_ADDED) + ";"
            + check.optInt(CHECK_CHANGED) + ";" + check.optInt(CHECK_REMOVED) + ";"
            + (check.optBoolean(CHECK_UNREADABLE) ? 1 : 0);
    }

    /** @return all alarm entries for the app's main backup. */
    @NonNull
    public static JSONArray export(Context context) {
        final JSONArray array = new JSONArray();
        try (Cursor c = context.getContentResolver().query(EventLogStore.CONTENT_URI, COLUMNS,
            EventLogStore.EVENT_TYPE + " LIKE '" + TYPE_PREFIX + "%'", null,
            EventLogStore.TIMESTAMP + " ASC")) {
            while (c != null && c.moveToNext()) {
                final Entry entry = Entry.from(c);
                final JSONObject json = new JSONObject();
                json.put(JSON_TIME, entry.time);
                json.put(JSON_TYPE, entry.type);
                json.put(JSON_TITLE, entry.title);
                if (CHECK.equals(entry.type)) {
                    json.put(JSON_CHECK, checkToJson(entry.details));
                } else if (entry.details != null) {
                    json.put(JSON_DETAILS, entry.details);
                }
                if (entry.profileId != CalendarProfile.INVALID_ID) {
                    json.put(JSON_PROFILE_ID, entry.profileId);
                } else if (entry.profileName != null) {
                    // A profile that was deleted; its entries stay under its name.
                    json.put(JSON_PROFILE_DELETED, true);
                }
                if (entry.profileName != null) {
                    json.put(JSON_PROFILE_NAME, entry.profileName);
                }
                if (entry.eventKey != null) {
                    json.put(JSON_EVENT_KEY, entry.eventKey);
                }
                json.put(JSON_MINUTES, entry.minutes);
                json.put(JSON_SLOT, entry.slot);
                if (entry.rangSeconds > 0) {
                    json.put(JSON_RANG_SECONDS, entry.rangSeconds);
                }
                if (entry.snoozeCount > 0) {
                    json.put(JSON_SNOOZE_COUNT, entry.snoozeCount);
                }
                if (entry.snoozes != null) {
                    json.put(JSON_SNOOZES, entry.snoozes);
                }
                if (entry.totalSeconds > 0) {
                    json.put(JSON_TOTAL_SECONDS, entry.totalSeconds);
                }
                array.put(json);
            }
        } catch (Exception e) {
            LogUtils.e("CalendarAlarmLog: could not export the log", e);
        }
        return array;
    }

    /**
     * Replaces the alarm entries with the ones of a backup. Must run after the profiles were
     * restored. Profiles get new ids when restored, so each entry is moved to the new id of its
     * profile; entries of profiles that are not in the backup keep their name.
     *
     * @param entries      the backup's entries, or {@code null} for a backup made before the log
     *                     was included: the entries on the phone are then kept and moved to the
     *                     restored profile with the same name
     * @param newProfileId the backup's profile ids mapped to the ids of the restored profiles
     */
    public static void restore(Context context, @Nullable JSONArray entries, Map<Long, Long> newProfileId) {
        final ContentResolver cr = context.getContentResolver();
        if (entries == null) {
            reattachByName(context);
            return;
        }
        cr.delete(EventLogStore.CONTENT_URI,
            EventLogStore.EVENT_TYPE + " LIKE '" + TYPE_PREFIX + "%'", null);
        for (int i = 0; i < entries.length(); i++) {
            final JSONObject json = entries.optJSONObject(i);
            if (json == null || !json.optString(JSON_TYPE).startsWith(TYPE_PREFIX)) {
                continue;
            }
            final Entry entry = new Entry();
            entry.time = json.optLong(JSON_TIME);
            entry.type = json.optString(JSON_TYPE);
            entry.title = json.optString(JSON_TITLE);
            final JSONObject check = json.optJSONObject(JSON_CHECK);
            entry.details = check != null ? checkFromJson(check)
                : json.has(JSON_DETAILS) ? json.optString(JSON_DETAILS) : null;
            final long oldId = json.optLong(JSON_PROFILE_ID, CalendarProfile.INVALID_ID);
            final Long newId = newProfileId.get(oldId);
            entry.profileId = newId == null ? CalendarProfile.INVALID_ID : newId;
            entry.profileName = json.has(JSON_PROFILE_NAME) ? json.optString(JSON_PROFILE_NAME) : null;
            entry.eventKey = json.has(JSON_EVENT_KEY) ? json.optString(JSON_EVENT_KEY) : null;
            entry.minutes = json.optInt(JSON_MINUTES);
            entry.slot = json.optInt(JSON_SLOT);
            entry.rangSeconds = Math.max(0, json.optInt(JSON_RANG_SECONDS));
            entry.snoozeCount = Math.max(0, json.optInt(JSON_SNOOZE_COUNT));
            entry.snoozes = json.has(JSON_SNOOZES) ? json.optString(JSON_SNOOZES) : null;
            entry.totalSeconds = Math.max(0, json.optInt(JSON_TOTAL_SECONDS));
            cr.insert(EventLogStore.CONTENT_URI, entry.toValues());
        }
        prune(context);
    }

    /**
     * After restoring a backup without a log, the entries on the phone belong to profiles that
     * were replaced. Gives them to the restored profile with the same name, if there is exactly one.
     */
    private static void reattachByName(Context context) {
        final ContentResolver cr = context.getContentResolver();
        final Map<String, Long> idByName = new HashMap<>();
        final java.util.Set<String> duplicates = new java.util.HashSet<>();
        for (CalendarProfile profile : CalendarProfile.getProfiles(cr)) {
            final String name = displayName(profile);
            if (idByName.put(name, profile.id) != null) {
                duplicates.add(name);
            }
        }
        for (Map.Entry<String, Long> named : idByName.entrySet()) {
            if (duplicates.contains(named.getKey())) {
                continue;
            }
            final ContentValues values = new ContentValues();
            values.put(EventLogStore.PROFILE_ID, named.getValue());
            cr.update(EventLogStore.CONTENT_URI, values,
                EventLogStore.PROFILE_ID + "=? AND " + EventLogStore.PROFILE_NAME + "=?",
                new String[]{String.valueOf(CalendarProfile.INVALID_ID), named.getKey()});
        }
    }
}
