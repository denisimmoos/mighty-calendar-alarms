// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.net.Uri;

import androidx.annotation.Nullable;

import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.utils.LogUtils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.List;

/**
 * Writes calendar alarm profiles into the app's backups and restores them from there.
 *
 * <p>The alarms themselves are not in the backup; they are rebuilt from the calendar right after
 * the restore.</p>
 */
public final class CalendarProfileRestore {


    /**
     * Upcoming events of a profile whose alarm the user switched off or already dismissed, so
     * they don't ring again after a restore on the same phone. Event ids differ between phones,
     * so on another phone they simply match nothing.
     */
    private static final String KEY_HANDLED_EVENTS = "handled_events";

    /**
     * Columns that have a clearer name in backups: the first snooze length next to
     * snooze_minutes_2 and _3, and the longest ring time with its unit. Backups made before
     * version 0.9.18 have the column names, which are still read.
     */
    private static final java.util.Map<String, String> BACKUP_NAMES = java.util.Map.of(
        CalendarProfile.SNOOZE_DURATION, "snooze_minutes_1",
        CalendarProfile.AUTO_SILENCE_DURATION, "max_ring_seconds");

    /** The profile id; the backup has it once, as "id". */
    private static final String COLUMN_ID = android.provider.BaseColumns._ID;

    private CalendarProfileRestore() {
    }

    /** @return the name a profile column has in backups */
    static String backupName(String column) {
        final String name = BACKUP_NAMES.get(column);
        return name == null ? column : name;
    }

    /** Lengths, counts and times of day; an impossible number in a file must stay impossible. */
    private static final String[] INT_COLUMNS = {
        CalendarProfile.AUTO_SILENCE_DURATION,
        CalendarProfile.SNOOZE_DURATION,
        CalendarProfile.SNOOZE_MINUTES_2,
        CalendarProfile.SNOOZE_MINUTES_3,
        CalendarProfile.MAX_SNOOZE_COUNT,
        CalendarProfile.ALL_DAY_MINUTES,
    };

    /**
     * @return all calendar alarm profiles as JSON, as stored in backups.
     */
    public static JSONArray exportProfiles(ContentResolver cr) throws JSONException {
        final JSONArray profiles = new JSONArray();
        // Deleted profiles too: they can still be restored from Settings > Deleted profiles.
        for (CalendarProfile profile : CalendarProfile.getProfilesAndDeleted(cr)) {
            final JSONObject json = toJson(profile);
            json.put(KEY_HANDLED_EVENTS, exportHandledEvents(cr, profile.id));
            profiles.put(json);
        }
        return profiles;
    }

    /**
     * @return one profile's settings with the names of the backup, and its id as "id"; also the
     * content of a shared profile file ({@link ProfileFile})
     */
    static JSONObject toJson(CalendarProfile profile) throws JSONException {
        final ContentValues values = profile.createContentValues();
        final JSONObject json = new JSONObject();
        json.put("id", profile.id);
        for (String key : values.keySet()) {
            if (key.equals(COLUMN_ID)) {
                continue;
            }
            final Object value = values.get(key);
            json.put(backupName(key), value == null ? JSONObject.NULL : value);
        }
        return json;
    }

    private static JSONArray exportHandledEvents(ContentResolver cr, long profileId) throws JSONException {
        final JSONArray events = new JSONArray();
        final long now = System.currentTimeMillis();
        for (CalendarAlarmEvent event : CalendarAlarmEvent.getEventsForProfile(cr, profileId)) {
            final boolean dismissed = event.isDismissed();
            // The early alarm of a profile that rings before the event and again at its start.
            final boolean earlyDismissed = event.alarmId == CalendarAlarmEvent.ALARM_CONSUMED;
            final boolean startDismissed = event.startAlarmId == CalendarAlarmEvent.ALARM_CONSUMED;
            final boolean endDismissed = event.endAlarmId == CalendarAlarmEvent.ALARM_CONSUMED;
            final boolean beforeEndDismissed = event.beforeEndAlarmId == CalendarAlarmEvent.ALARM_CONSUMED;
            if (event.begin > now && (!event.userEnabled || dismissed || earlyDismissed || startDismissed
                || endDismissed || beforeEndDismissed || event.hasOwnTaskList())) {
                events.put(new JSONObject()
                    .put("event_id", event.eventId)
                    .put("begin", event.begin)
                    .put("title", event.title == null ? "" : event.title)
                    .put("switched_off", !event.userEnabled)
                    .put("dismissed", dismissed)
                    .put("early_dismissed", earlyDismissed)
                    .put("start_dismissed", startDismissed)
                    .put("end_dismissed", endDismissed)
                    .put("before_end_dismissed", beforeEndDismissed)
                    // The task list given to this alarm alone; the lists keep their ids in a restore.
                    .put("task_list_id", event.taskListId)
                    .put("task_list_when", event.taskListWhen));
            }
        }
        return events;
    }

    private static void restoreHandledEvents(ContentResolver cr, long profileId, @Nullable JSONArray events) {
        if (events == null) {
            return;
        }
        final long now = System.currentTimeMillis();
        for (int i = 0; i < events.length(); i++) {
            final JSONObject json = events.optJSONObject(i);
            if (json == null || json.optLong("begin") <= now) {
                continue;
            }
            final CalendarAlarmEvent event = new CalendarAlarmEvent(profileId, json.optLong("event_id"),
                json.optLong("begin"), json.optString("title"));
            event.userEnabled = !json.optBoolean("switched_off");
            event.taskListId = json.optLong("task_list_id", CalendarAlarmEvent.TASK_LIST_OF_PROFILE);
            event.taskListWhen = json.optInt("task_list_when");
            final boolean all = json.optBoolean("dismissed");
            if (all || json.optBoolean("early_dismissed")) {
                event.alarmId = CalendarAlarmEvent.ALARM_CONSUMED;
            }
            if (all || json.optBoolean("start_dismissed")) {
                event.startAlarmId = CalendarAlarmEvent.ALARM_CONSUMED;
            }
            if (all || json.optBoolean("end_dismissed")) {
                event.endAlarmId = CalendarAlarmEvent.ALARM_CONSUMED;
            }
            if (all || json.optBoolean("before_end_dismissed")) {
                event.beforeEndAlarmId = CalendarAlarmEvent.ALARM_CONSUMED;
            }
            try {
                event.save(cr);
            } catch (Exception e) {
                // Only a convenience; the profile itself is restored.
            }
        }
    }

    /**
     * Replaces all calendar alarm profiles with the ones in a full app backup, the way the app's
     * main restore replaces all alarms. Must not run on the main thread.
     *
     * @param profiles the profiles from the backup, or {@code null} for a backup made before
     *                 profiles were included; existing profiles are then kept.
     */
    public static void replaceAll(Context context, @Nullable JSONArray profiles) {
        replaceAll(context, profiles, null);
    }

    /**
     * Same, and also replaces the alarm log with the backup's.
     *
     * @param log the alarm log from the backup, or {@code null} for a backup made before the log
     *            was included; the log on the phone is then kept
     * @return {@code false} if a profile could not be restored
     */
    public static boolean replaceAll(Context context, @Nullable JSONArray profiles, @Nullable JSONArray log) {
        if (profiles == null) {
            return true;
        }
        final java.util.concurrent.atomic.AtomicInteger failed = new java.util.concurrent.atomic.AtomicInteger();
        final ContentResolver cr = context.getContentResolver();
        // One step for calendar checks: none runs halfway, and only one runs at the end.
        CalendarAlarmSync.runExclusive(() -> {
            for (CalendarProfile profile : CalendarProfile.getProfilesAndDeleted(cr)) {
                // Also removes their events and alarms now. The restored profiles often get the same
                // ids, and a restored event row would otherwise replace one that still has an alarm.
                CalendarAlarmSync.deleteProfile(context, profile.id, false);
            }
            final java.util.Map<Long, Long> newIds = insertAll(context, profiles, failed);
            CalendarAlarmLog.restore(context, log, newIds);
            CalendarAlarmSync.syncAll(context);
        });
        CalendarAlarmWorker.ensureScheduled(context);
        // The restored Settings > Morning agenda (on/off, time).
        MorningAgenda.schedule(context);
        // The restored Settings > Widgets > Statistics when empty, with its "Off until".
        WidgetStats.schedule(context);
        return failed.get() == 0;
    }

    /**
     * Adds the profiles of a backup. Does not start a calendar check. A damaged profile is left
     * out and counted in {@code failed}.
     *
     * @return the profile ids in the backup mapped to the ids of the added profiles
     */
    private static java.util.Map<Long, Long> insertAll(Context context, JSONArray profiles,
                                                           java.util.concurrent.atomic.AtomicInteger failed) {
        final java.util.Map<Long, Long> newIds = new java.util.HashMap<>();
        final ContentResolver cr = context.getContentResolver();
        final List<DeviceCalendars.CalendarInfo> calendars = DeviceCalendars.hasPermission(context)
            ? DeviceCalendars.getCalendars(context) : null;

        for (int i = 0; i < profiles.length(); i++) {
            final JSONObject json = profiles.optJSONObject(i);
            if (json == null) {
                failed.incrementAndGet();
                continue;
            }

            try {
                final ContentValues values = toValues(context, json, calendars);
                final Uri uri = cr.insert(CalendarProfile.CONTENT_URI, values);
                final long profileId = uri == null ? -1 : ContentUris.parseId(uri);
                if (profileId < 0) {
                    failed.incrementAndGet();
                    continue;
                }
                if (json.has("id")) {
                    newIds.put(json.optLong("id"), profileId);
                }
                // Read back and save once more so out-of-range numbers are brought into range.
                final CalendarProfile profile = CalendarProfile.getProfileOrDeleted(cr, profileId);
                if (profile != null) {
                    profile.updateProfile(cr);
                }
                restoreHandledEvents(cr, profileId, json.optJSONArray(KEY_HANDLED_EVENTS));
                // Checked now: an event that started shortly before the restore was already handled
                // (or not) before it, and must not ring as "arrived late". The id can also be one
                // a deleted profile had, with that profile's older check time.
                CalendarAlarmSync.markProfileChecked(context, profileId, System.currentTimeMillis());
            } catch (RuntimeException e) {
                LogUtils.e("Could not restore a calendar alarm profile", e);
                failed.incrementAndGet();
            }
        }
        return newIds;
    }

    /**
     * @return a profile's column values from its backup JSON (or a shared profile file), with
     * defaults for options the JSON doesn't have, the calendar looked up on this phone and an
     * unreadable custom sound replaced by the default. The id is left out.
     *
     * @param calendars the calendars on this phone, or {@code null} without calendar permission
     */
    static ContentValues toValues(Context context, JSONObject json,
                                  @Nullable List<DeviceCalendars.CalendarInfo> calendars) {
        final ContentResolver cr = context.getContentResolver();
        // Start from the defaults so a backup from an older version gets sensible values for
        // options it didn't have yet. Keys this version doesn't know are ignored.
        final ContentValues values = new CalendarProfile().createContentValues();
        for (String key : values.keySet().toArray(new String[0])) {
            // The column name in backups made before version 0.9.18.
            final String name = json.has(backupName(key)) ? backupName(key) : key;
            if (!json.has(name) || key.equals(COLUMN_ID)) {
                continue;
            }
            final Object value = json.opt(name);
            if (value == null || value == JSONObject.NULL) {
                values.putNull(key);
            } else if (value instanceof Number number) {
                values.put(key, number.longValue());
            } else if (value instanceof Boolean bool) {
                values.put(key, bool ? 1 : 0);
            } else {
                values.put(key, value.toString());
            }
        }

        // Larger than an int: kept large instead of cut to any number. The profile brings it into
        // range when it is read back (#140).
        for (String key : INT_COLUMNS) {
            final Long number = values.getAsLong(key);
            if (number != null) {
                values.put(key, (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, number)));
            }
        }

        // Backups from before version 44 have the volume in absolute steps of the alarm stream.
        if (!json.has(CalendarProfile.VOLUME_PERCENT) && json.has(CalendarProfile.ALARM_VOLUME)) {
            final android.media.AudioManager audioManager = context.getSystemService(android.media.AudioManager.class);
            final int maxSteps = audioManager == null ? 7
                : audioManager.getStreamMaxVolume(android.media.AudioManager.STREAM_ALARM);
            values.put(CalendarProfile.VOLUME_PERCENT,
                CalendarProfile.volumePercentFromSteps(json.optInt(CalendarProfile.ALARM_VOLUME), maxSteps));
        }

        // Backups from before "Ring before the end" (DB 51): a profile without an offset always
        // rang at the start, whatever "Ring when the event starts" said.
        if (!json.has(CalendarProfile.RING_BEFORE_END)
            && Integer.valueOf(0).equals(values.getAsInteger(CalendarProfile.OFFSET_ENABLED))) {
            values.put(CalendarProfile.RING_AT_START, 1);
        }

        // Calendar ids differ between phones. Find the same calendar by account and name.
        final String account = values.getAsString(CalendarProfile.ACCOUNT_NAME);
        final String calendarName = values.getAsString(CalendarProfile.CALENDAR_NAME);
        final Long storedId = values.getAsLong(CalendarProfile.CALENDAR_ID);
        final DeviceCalendars.CalendarInfo calendar = findCalendar(calendars,
            storedId == null ? -1 : storedId, account, calendarName);
        if (calendar != null) {
            values.put(CalendarProfile.CALENDAR_ID, calendar.id);
        } else if (calendars != null) {
            // Not on this phone: the profile shows "Calendar not available" until one is chosen.
            values.put(CalendarProfile.CALENDAR_ID, -1L);
        }

        // A custom sound from the old phone may not exist here; fall back to the default.
        final String ringtone = values.getAsString(CalendarProfile.RINGTONE);
        if (ringtone != null && !isReadable(cr, Uri.parse(ringtone))) {
            values.putNull(CalendarProfile.RINGTONE);
        }
        return values;
    }

    @Nullable
    private static DeviceCalendars.CalendarInfo findCalendar(@Nullable List<DeviceCalendars.CalendarInfo> calendars,
                                                             long storedId, String account, String calendarName) {
        if (calendars == null) {
            return null;
        }
        // Same phone: the id still points to the same account's calendar.
        for (DeviceCalendars.CalendarInfo info : calendars) {
            if (info.id == storedId && info.accountName.equals(account) && info.displayName.equals(calendarName)) {
                return info;
            }
        }
        for (DeviceCalendars.CalendarInfo info : calendars) {
            if (info.accountName.equals(account) && info.displayName.equals(calendarName)) {
                return info;
            }
        }
        return null;
    }

    private static boolean isReadable(ContentResolver cr, Uri uri) {
        if (!ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())
            && !ContentResolver.SCHEME_FILE.equals(uri.getScheme())) {
            // Built-in sounds such as the silent ringtone.
            return true;
        }
        try (AssetFileDescriptor fd = cr.openAssetFileDescriptor(uri, "r")) {
            return fd != null;
        } catch (Exception e) {
            return false;
        }
    }
}
