// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.CalendarContract;
import android.text.TextUtils;
import android.widget.Toast;

import androidx.annotation.VisibleForTesting;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.provider.EventLogStore;
import com.best.deskclock.utils.LogUtils;

import java.text.DateFormat;
import java.util.Date;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Moves the start of a calendar event when its alarm at the start is snoozed past the start, if
 * the profile asks for that: the event then starts when the snoozed alarm rings again. The end
 * stays, unless the new start passes it; then the event keeps its length. Only the user's own
 * events (they organize them), never Outlook or all-day events.
 * <p>
 * The snoozed alarm keeps ringing as planned: the event's row in the app moves with the event (a
 * new key), and calendar checks leave it alone while the alarm is snoozed or ringing, also if the
 * calendar still lists the old start for a while.
 */
public final class CalendarEventStartMover {

    enum Result {
        /** Not an alarm at the start that should move its event. */
        NOT_APPLICABLE,
        MOVED,
        NOT_OWN,
        NO_PERMISSION,
        FAILED
    }

    private static final String PREFS = "calendar_event_start_moved";
    /** Key of the row before the move -> key after it. */
    private static final String FROM_PREFIX = "from:";
    /** Key of the row after the move -> when it was moved. */
    private static final String MOVED_PREFIX = "moved:";
    /** How long a move protects the row from calendar checks that still see the old start. */
    private static final long KEEP_MS = TimeUnit.HOURS.toMillis(12);

    private CalendarEventStartMover() {
    }

    /**
     * @return {@code true} if snoozing the profile's alarm at the start moves the event: the
     *     profile does that and its calendar is not an Outlook calendar. Reads the calendars.
     */
    static boolean movesStarts(Context context, CalendarProfile profile) {
        return profile != null && profile.moveStartOnSnooze
            && !DeviceCalendars.isOutlookCalendar(context, profile.calendarId);
    }

    /**
     * @return the new start and end of an event from {@code begin} to {@code end} (after the
     *     begin), when its alarm at the start rings again at {@code newRing}: the start moves
     *     there, the end only if the new start reaches it, keeping the length. Times are moments,
     *     so a snooze past midnight moves the event into the next day. {@code null} if the snooze
     *     doesn't pass the start.
     */
    @VisibleForTesting
    static long[] newTimes(long begin, long end, long newRing) {
        if (newRing <= begin) {
            return null;
        }
        return new long[]{newRing, newRing >= end ? newRing + (end - begin) : end};
    }

    /** Called on the calendar thread when an alarm was snoozed until {@code newRing}. */
    static Result onSnoozed(Context context, long alarmId, long newRing) {
        Result result;
        try {
            result = move(context, alarmId, newRing);
        } catch (Throwable e) {
            LogUtils.e("CalendarEventStartMover: could not move the event of alarm " + alarmId, e);
            result = Result.FAILED;
        }
        report(context, alarmId, result);
        return result;
    }

    @VisibleForTesting
    static Result move(Context context, long alarmId, long newRing) {
        final ContentResolver cr = context.getContentResolver();
        final CalendarAlarmEvent event = CalendarAlarmEvent.getEventForAlarm(cr, alarmId);
        if (event == null || event.isTest() || (event.alarmId != alarmId && event.startAlarmId != alarmId)
            || CalendarAlarmInfo.isAllDay(event) || event.end <= event.begin) {
            return Result.NOT_APPLICABLE;
        }
        final long[] times = newTimes(event.begin, event.end, newRing);
        if (times == null) {
            // Snoozed, but still before the start: nothing to move.
            return Result.NOT_APPLICABLE;
        }
        // The profile the alarm rings with, as for extending at the end.
        final CalendarProfile profile = CalendarAlarmRules.getProfileForAlarm(cr, alarmId);
        if (!movesStarts(context, profile)) {
            return Result.NOT_APPLICABLE;
        }
        if (!CalendarEventExtender.hasPermission(context)) {
            return Result.NO_PERMISSION;
        }
        if (!isOwnEvent(cr, event.eventId)) {
            return Result.NOT_OWN;
        }
        final String oldKey = event.eventKey;
        final long changedId = CalendarEventExtender.writeOccurrence(context, event, times[0], times[1]);
        if (changedId < 0) {
            return Result.FAILED;
        }
        // The row moves with the event, so the next check finds it under the new start and
        // doesn't add a second alarm there. The snoozed alarm stays linked to it.
        final String movingKey = event.eventKey;
        event.begin = times[0];
        event.end = times[1];
        event.eventKey = CalendarAlarmEvent.buildKey(changedId, times[0]);
        if (event.alarmId == alarmId && event.startAlarmId >= 0) {
            // The early alarm was snoozed: the second alarm at the start would ring together with
            // it at the new start. The snoozed one is that alarm now.
            CalendarAlarmSync.deleteAlarm(context, event.startAlarmId);
            event.startAlarmId = CalendarAlarmEvent.ALARM_CONSUMED;
        }
        event.save(cr);
        CalendarAlarmLog.renameEventKey(cr, event.profileId, movingKey, event.eventKey);
        CalendarAlarmFallback.renameEventKey(context, movingKey, event.eventKey);
        // A repeating event's occurrence became an exception first: the calendar may list it under
        // that key with the old start too, so both point to the moved row.
        remember(context, oldKey, event.eventKey);
        if (!movingKey.equals(oldKey)) {
            remember(context, movingKey, event.eventKey);
        }
        CalendarEventExtender.requestSync(context, profile.calendarId);
        EventLogStore.logEvent(cr, "CALENDAR_EVENT_START_MOVED", null, null, "event " + changedId
            + ": start -> " + times[0] + ", end -> " + times[1]);
        LogUtils.i("CalendarEventStartMover: event " + changedId + " now starts at " + times[0]);
        // The other alarms (at the start, before and at the end) follow at once, not at the next
        // check. A check never touches the snoozed alarm itself.
        CalendarAlarmSync.syncAll(context, CalendarAlarmLog.TRIGGER_CHANGE);
        return Result.MOVED;
    }

    /**
     * @return {@code true} if the user organizes the event (or it has no organizer): only those
     *     are moved, so an invitation from someone else never changes for everybody
     */
    @VisibleForTesting
    static boolean isOwnEvent(ContentResolver cr, long eventId) {
        final Uri uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId);
        try (Cursor c = cr.query(uri, new String[]{CalendarContract.Events.IS_ORGANIZER,
            CalendarContract.Events.ORGANIZER, CalendarContract.Events.OWNER_ACCOUNT}, null, null, null)) {
            if (c == null || !c.moveToFirst()) {
                return false;
            }
            final String isOrganizer = c.isNull(0) ? null : c.getString(0);
            if (isOrganizer != null) {
                return "1".equals(isOrganizer);
            }
            final String organizer = c.isNull(1) ? "" : c.getString(1);
            final String owner = c.isNull(2) ? "" : c.getString(2);
            return TextUtils.isEmpty(organizer) || organizer.equalsIgnoreCase(owner);
        } catch (RuntimeException e) {
            LogUtils.w("CalendarEventStartMover: could not read the organizer of event " + eventId + ": " + e);
            return false;
        }
    }

    private static SharedPreferences prefs(Context context) {
        return DeskClockApplication.getDeviceSharedPreferences(context, PREFS);
    }

    private static void remember(Context context, String oldKey, String newKey) {
        try {
            final SharedPreferences prefs = prefs(context);
            final SharedPreferences.Editor editor = prefs.edit();
            final long now = System.currentTimeMillis();
            for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
                final String key = entry.getKey();
                if (key.startsWith(MOVED_PREFIX) && entry.getValue() instanceof Long
                    && (Long) entry.getValue() < now - KEEP_MS) {
                    // Old entries go: a move only matters while its alarm is snoozed.
                    editor.remove(key);
                } else if (key.startsWith(FROM_PREFIX) && entry.getValue() instanceof String) {
                    final String to = (String) entry.getValue();
                    if (to.equals(oldKey)) {
                        // Snoozed again: earlier starts the calendar may still list point to the
                        // newest one, so none of them gets an alarm of its own.
                        editor.putString(key, newKey);
                    } else if (prefs.getLong(MOVED_PREFIX + to, -1) < now - KEEP_MS) {
                        editor.remove(key);
                    }
                }
            }
            editor.putString(FROM_PREFIX + oldKey, newKey).putLong(MOVED_PREFIX + newKey, now).apply();
        } catch (RuntimeException e) {
            LogUtils.w("CalendarEventStartMover: could not remember the move of " + oldKey + ": " + e);
        }
    }

    /**
     * Whether a calendar check keeps the row of a moved event as it is, although the calendar
     * doesn't list it under its new start (yet): moved in the last hours and its alarm at the
     * start is still snoozed or ringing.
     */
    static boolean keepsMovedStart(Context context, CalendarAlarmEvent event, long now) {
        final long moved;
        try {
            moved = prefs(context).getLong(MOVED_PREFIX + event.eventKey, -1);
        } catch (RuntimeException e) {
            return false;
        }
        if (moved <= 0 || moved < now - KEEP_MS) {
            return false;
        }
        final ContentResolver cr = context.getContentResolver();
        for (long id : new long[]{event.alarmId, event.startAlarmId}) {
            if (id < 0) {
                continue;
            }
            for (AlarmInstance instance : AlarmInstance.getInstancesByAlarmId(cr, id)) {
                if (instance.mAlarmState == AlarmInstance.SNOOZE_STATE
                    || instance.mAlarmState == AlarmInstance.FIRED_STATE) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * @return {@code true} if the calendar still lists an event under the start it had before the
     *     app moved it, while the moved row is kept: that occurrence gets no second alarm
     */
    static boolean isOldStartOfMovedEvent(Context context, String key, Map<String, CalendarAlarmEvent> rows,
                                          long now) {
        final String newKey;
        try {
            newKey = prefs(context).getString(FROM_PREFIX + key, null);
        } catch (RuntimeException e) {
            return false;
        }
        final CalendarAlarmEvent moved = newKey == null ? null : rows.get(newKey);
        return moved != null && keepsMovedStart(context, moved, now);
    }

    /** Tells the user what happened, since it happens after the alarm screen is gone. */
    private static void report(Context context, long alarmId, Result result) {
        final String message;
        switch (result) {
            case MOVED -> {
                // The row has the new times now.
                final CalendarAlarmEvent event =
                    CalendarAlarmEvent.getEventForAlarm(context.getContentResolver(), alarmId);
                if (event == null) {
                    return;
                }
                final DateFormat time = android.text.format.DateFormat.getTimeFormat(context);
                message = context.getString(R.string.calendar_alarm_start_moved,
                    time.format(new Date(event.begin)), time.format(new Date(event.end)));
                CalendarAlarmLog.recordForAlarm(context, alarmId, CalendarAlarmLog.START_MOVED, 0,
                    String.valueOf(event.begin));
            }
            case NOT_OWN -> message = context.getString(R.string.calendar_alarm_start_not_own);
            case NO_PERMISSION -> message = context.getString(R.string.calendar_alarm_start_no_permission);
            case FAILED -> message = context.getString(R.string.calendar_alarm_start_failed);
            default -> {
                return;
            }
        }
        EventLogStore.logEvent(context.getContentResolver(),
            result == Result.MOVED ? "CALENDAR_EVENT_MOVED" : "CALENDAR_EVENT_NOT_MOVED", null, null, message);
        new Handler(Looper.getMainLooper()).post(() -> Toast.makeText(context, message, Toast.LENGTH_LONG).show());
    }
}
