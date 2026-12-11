// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.CalendarContract;
import android.text.TextUtils;
import android.widget.Toast;

import androidx.core.content.ContextCompat;

import com.best.deskclock.R;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.provider.EventLogStore;
import com.best.deskclock.utils.LogUtils;

/**
 * Extends a calendar event when its alarm at the end is snoozed, if the profile asks for that:
 * the event then ends when the snoozed alarm rings again.
 */
public final class CalendarEventExtender {

    private CalendarEventExtender() {
    }

    /**
     * @return {@code true} if the app may change calendar events.
     */
    /**
     * @return {@code true} if snoozing the profile's alarm at the end extends the event: the
     * profile does that and its calendar is not an Outlook calendar, which is never changed.
     * Reads the calendars, so call it off the main thread.
     */
    public static boolean extendsEvents(Context context, CalendarProfile profile) {
        return profile != null && profile.extendOnSnooze
            && !DeviceCalendars.isOutlookCalendar(context, profile.calendarId);
    }

    public static boolean hasPermission(Context context) {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR)
            == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * Called when an alarm was snoozed until {@code newEnd}, when it rings again. The alarm at the
     * end of an event may extend it; the alarm at the start may move its start
     * ({@link CalendarEventStartMover}). Does nothing for other alarms or profiles.
     */
    public static void onSnoozed(Context context, AlarmInstance instance, long newEnd) {
        if (instance.mAlarmId == null) {
            return;
        }
        final Context appContext = context.getApplicationContext();
        final long alarmId = instance.mAlarmId;
        CalendarAlarmSync.EXECUTOR.execute(() -> {
            Result result;
            long oldEnd = -1;
            try {
                final CalendarAlarmEvent before = CalendarAlarmEvent.getEventForAlarm(appContext.getContentResolver(), alarmId);
                oldEnd = before == null ? -1 : before.end;
                result = extend(appContext, alarmId, newEnd);
            } catch (Throwable e) {
                LogUtils.e("CalendarEventExtender: could not extend the event of alarm " + alarmId, e);
                result = Result.FAILED;
            }
            if (result == Result.NOT_APPLICABLE) {
                // Not the alarm at the end: the alarm at the start may move the event's start.
                CalendarEventStartMover.onSnoozed(appContext, alarmId, newEnd);
                return;
            }
            report(appContext, alarmId, result, oldEnd, newEnd);
            if (result == Result.EXTENDED) {
                // Look again a little later: a calendar sync could put the old end back.
                new Handler(Looper.getMainLooper()).postDelayed(() -> CalendarAlarmSync.EXECUTOR.execute(() -> {
                    try {
                        verifyLater(appContext, alarmId, newEnd);
                    } catch (Throwable e) {
                        LogUtils.e("CalendarEventExtender: could not check the extended event", e);
                    }
                }), VERIFY_DELAY_MS);
            }
        });
    }

    /** How long after extending the event its end is checked again. */
    static final long VERIFY_DELAY_MS = 90_000;

    /**
     * Checks that the calendar still has the new end of an extended event, and tells the user if
     * something (usually a calendar sync) put the old end back.
     */
    static boolean verifyLater(Context context, long alarmId, long newEnd) {
        final ContentResolver cr = context.getContentResolver();
        final CalendarAlarmEvent event = CalendarAlarmEvent.getEventForAlarm(cr, alarmId);
        if (event == null) {
            return true;
        }
        final Uri uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, event.eventId);
        final String details;
        final boolean kept;
        try (Cursor c = cr.query(uri, new String[]{CalendarContract.Events.DTEND,
            CalendarContract.Events.DURATION, CalendarContract.Events.DIRTY}, null, null, null)) {
            if (c == null || !c.moveToFirst()) {
                return true;
            }
            final long end = c.isNull(0) ? 0 : c.getLong(0);
            kept = c.isNull(0) || end == newEnd;
            details = "event " + event.eventId + ": end " + end + ", wanted " + newEnd
                + ", length " + c.getString(1) + ", not yet synced " + c.getString(2);
            if (!kept) {
                final String message = context.getString(R.string.calendar_alarm_extend_reverted,
                    android.text.format.DateFormat.getTimeFormat(context).format(new java.util.Date(end)));
                EventLogStore.logEvent(cr, "CALENDAR_EVENT_EXTEND_UNDONE", null, null, message + " (" + details + ")");
                CalendarAlarmLog.recordForAlarm(context, alarmId, CalendarAlarmLog.NOT_EXTENDED, 0,
                    CalendarAlarmLog.NOT_EXTENDED_UNDONE + ":" + end);
                new Handler(Looper.getMainLooper()).post(() ->
                    Toast.makeText(context, message, Toast.LENGTH_LONG).show());
                return false;
            }
        }
        EventLogStore.logEvent(cr, "CALENDAR_EVENT_EXTEND_CHECKED", null, null, details);
        return true;
    }

    /**
     * Asks Android to sync the calendar's account right away, so the longer event reaches Google
     * without waiting for the next regular sync. Written to the event log.
     */
    static boolean requestSync(Context context, long calendarId) {
        final boolean requested = DeviceCalendars.requestSync(context, calendarId);
        if (requested) {
            EventLogStore.logEvent(context.getContentResolver(), "CALENDAR_SYNC_REQUESTED", null, null,
                "calendar " + calendarId);
        }
        return requested;
    }

    /** What happened when an alarm was snoozed. */
    enum Result {
        /** Not the alarm at the end of an event that should be extended. */
        NOT_APPLICABLE,
        EXTENDED,
        NO_PERMISSION,
        FAILED
    }

    /**
     * Tells the user whether the event was extended, with a short message and in the event log,
     * since this happens in the background after the alarm screen is gone.
     */
    private static void report(Context context, long alarmId, Result result, long oldEnd, long newEnd) {
        final int minutesLonger = oldEnd > 0 ? (int) Math.max(1, Math.round((newEnd - oldEnd) / 60_000.0)) : 0;
        final String message;
        final String type;
        switch (result) {
            case EXTENDED -> {
                message = context.getString(R.string.calendar_alarm_extended_until,
                    android.text.format.DateFormat.getTimeFormat(context).format(new java.util.Date(newEnd)));
                type = "CALENDAR_EVENT_EXTENDED";
            }
            case NO_PERMISSION -> {
                message = context.getString(R.string.calendar_alarm_extend_no_permission);
                type = "CALENDAR_EVENT_NOT_EXTENDED";
            }
            case FAILED -> {
                message = context.getString(R.string.calendar_alarm_extend_failed);
                type = "CALENDAR_EVENT_NOT_EXTENDED";
            }
            default -> {
                return;
            }
        }
        EventLogStore.logEvent(context.getContentResolver(), type, null, null, message);
        // Also in the alarm log, at the snooze of the alarm at the end.
        if (result == Result.EXTENDED) {
            CalendarAlarmLog.recordForAlarm(context, alarmId, CalendarAlarmLog.EXTENDED,
                minutesLonger, String.valueOf(newEnd));
        } else {
            CalendarAlarmLog.recordForAlarm(context, alarmId, CalendarAlarmLog.NOT_EXTENDED, 0,
                result == Result.NO_PERMISSION ? CalendarAlarmLog.NOT_EXTENDED_NO_PERMISSION
                    : CalendarAlarmLog.NOT_EXTENDED_FAILED);
        }
        new Handler(Looper.getMainLooper()).post(() ->
            Toast.makeText(context, message, Toast.LENGTH_LONG).show());
    }


    /**
     * @return whether the event was extended.
     */
    static Result extend(Context context, long alarmId, long newEnd) {
        final ContentResolver cr = context.getContentResolver();
        final CalendarAlarmEvent event = CalendarAlarmEvent.getEventForAlarm(cr, alarmId);
        if (event == null || event.endAlarmId != alarmId || event.end <= 0 || newEnd <= event.end) {
            return Result.NOT_APPLICABLE;
        }
        // The profile the alarm rings with: the next matching one if its own profile stayed quiet
        // because of Wi-Fi. Its snooze lengths, its alarm screen and its notification already
        // follow that profile; whether a snooze extends the event did not.
        final CalendarProfile profile = CalendarAlarmRules.getProfileForAlarm(cr, alarmId);
        if (!extendsEvents(context, profile)) {
            return Result.NOT_APPLICABLE;
        }
        if (!hasPermission(context)) {
            LogUtils.w("CalendarEventExtender: no permission to change the calendar");
            return Result.NO_PERMISSION;
        }

        final long changedId = writeOccurrence(context, event, -1, newEnd);
        if (changedId < 0) {
            return Result.FAILED;
        }
        final Uri changedUri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, changedId);
        String stored = "?";
        try (Cursor c = cr.query(changedUri, new String[]{CalendarContract.Events.DTEND}, null, null, null)) {
            if (c != null && c.moveToFirst() && !c.isNull(0)) {
                stored = String.valueOf(c.getLong(0));
            }
        }
        // Written to the event log, so a calendar that doesn't show the change can be looked into.
        final long shown = occurrenceEnd(cr, changedId, event.begin);
        EventLogStore.logEvent(cr, "CALENDAR_EVENT_EXTEND_DETAILS", null, null, "event " + changedId
            + ": end " + event.end + " -> " + newEnd + ", calendar now has " + stored
            + ", calendar apps show " + shown);
        event.end = newEnd;
        event.save(cr);
        rememberExtended(context, event.eventKey, newEnd);
        requestSync(context, profile.calendarId);
        LogUtils.i("CalendarEventExtender: event " + event.eventId + " now ends at " + newEnd);
        return Result.EXTENDED;
    }

    /**
     * Writes new times to the event's occurrence in the calendar: only this occurrence of a
     * repeating event (it becomes an exception with its own event id, and the row and its log
     * entries follow it). Shared by extending the end and moving the start.
     *
     * @param newStart the new start, or -1 to keep it
     * @return the id of the changed event, or -1 if the calendar didn't take the change
     */
    static long writeOccurrence(Context context, CalendarAlarmEvent event, long newStart, long newEnd) {
        final ContentResolver cr = context.getContentResolver();
        final Uri eventUri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, event.eventId);
        final boolean recurring;
        long dtstart;
        try (Cursor c = cr.query(eventUri, new String[]{CalendarContract.Events.RRULE,
            CalendarContract.Events.RDATE, CalendarContract.Events.DTSTART}, null, null, null)) {
            if (c == null || !c.moveToFirst()) {
                LogUtils.w("CalendarEventExtender: event " + event.eventId + " not found");
                return -1;
            }
            recurring = !TextUtils.isEmpty(c.getString(0)) || !TextUtils.isEmpty(c.getString(1));
            dtstart = c.isNull(2) ? event.begin : c.getLong(2);
        }

        long changedId = event.eventId;
        if (recurring) {
            // Only this occurrence changes: it becomes an exception with its own event id.
            final ContentValues values = new ContentValues();
            values.put(CalendarContract.Events.ORIGINAL_INSTANCE_TIME, event.begin);
            values.put(CalendarContract.Events.DTSTART, event.begin);
            // No end here: Android's calendar refuses an end on a new occurrence ("Exceptions
            // can't overwrite dtend"), so every repeating event failed. It gets the repeating
            // event's length, and its end is set right after.
            final Uri exception = cr.insert(Uri.withAppendedPath(CalendarContract.Events.CONTENT_EXCEPTION_URI,
                String.valueOf(event.eventId)), values);
            final long newId = exception == null ? -1 : ContentUris.parseId(exception);
            if (newId < 0) {
                LogUtils.w("CalendarEventExtender: could not change occurrence of event " + event.eventId);
                return -1;
            }
            // Keep the snoozed alarm linked to the changed occurrence, so the next check
            // doesn't add a second alarm for it.
            final String oldKey = event.eventKey;
            event.eventId = newId;
            event.eventKey = CalendarAlarmEvent.buildKey(newId, event.begin);
            changedId = newId;
            dtstart = event.begin;
            event.save(cr);
            // Its log entries so far move along, so its history stays one piece.
            CalendarAlarmLog.renameEventKey(cr, event.profileId, oldKey, event.eventKey);
            // So does the profile it rings with instead of its own, if any.
            CalendarAlarmFallback.renameEventKey(context, oldKey, event.eventKey);
        }
        // Set the end on the event itself, also on a new occurrence: the calendar may have given
        // it the length of the repeating event. An event can't have both an end and a length, so
        // the length is cleared; otherwise the calendar refuses the change for events that store
        // a length instead of an end.
        // The unchanged start goes along: Android's calendar only rebuilds the event's
        // occurrences (the times that calendar apps, and this app, read) when the start is part
        // of the change. With only the end, the event got the new end, but every calendar app
        // kept showing the old one until the next Google sync rebuilt them.
        final Uri changedUri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, changedId);
        final ContentValues values = new ContentValues();
        values.put(CalendarContract.Events.DTSTART, newStart >= 0 ? newStart : dtstart);
        values.put(CalendarContract.Events.DTEND, newEnd);
        values.putNull(CalendarContract.Events.DURATION);
        if (cr.update(changedUri, values, null, null) <= 0) {
            LogUtils.w("CalendarEventExtender: could not change event " + changedId);
            return -1;
        }
        // Check that the calendar took the new times.
        try (Cursor c = cr.query(changedUri, new String[]{CalendarContract.Events.DTSTART,
            CalendarContract.Events.DTEND}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                if ((!c.isNull(1) && c.getLong(1) != newEnd)
                    || (newStart >= 0 && !c.isNull(0) && c.getLong(0) != newStart)) {
                    LogUtils.w("CalendarEventExtender: event " + changedId + " kept other times");
                    return -1;
                }
            }
        }
        return changedId;
    }

    /**
     * @return the end of the event's occurrence that starts at {@code begin}, as calendar apps
     * read it (from the calendar's instances), or -1 if there is none
     */
    static long occurrenceEnd(ContentResolver cr, long eventId, long begin) {
        final Uri.Builder builder = CalendarContract.Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(builder, begin - 1);
        ContentUris.appendId(builder, begin + 1);
        try (Cursor c = cr.query(builder.build(), new String[]{CalendarContract.Instances.END},
            CalendarContract.Instances.EVENT_ID + "=? AND " + CalendarContract.Instances.BEGIN + "=?",
            new String[]{String.valueOf(eventId), String.valueOf(begin)}, null)) {
            if (c != null && c.moveToFirst()) {
                return c.getLong(0);
            }
        } catch (RuntimeException e) {
            LogUtils.w("CalendarEventExtender: could not read the occurrence of event " + eventId + ": " + e);
        }
        return -1;
    }

    private static final String EXTENDED_PREFS = "calendar_event_extended";

    private static android.content.SharedPreferences extendedPrefs(Context context) {
        return com.best.deskclock.DeskClockApplication.getDeviceSharedPreferences(context, EXTENDED_PREFS);
    }

    /** Remembers the new end of an event its snoozed alarm at the end just extended. */
    static void rememberExtended(Context context, String eventKey, long newEnd) {
        try {
            final android.content.SharedPreferences prefs = extendedPrefs(context);
            final android.content.SharedPreferences.Editor editor = prefs.edit();
            // Old entries go: an event is only extended while its alarm at the end is snoozed.
            final long old = System.currentTimeMillis() - java.util.concurrent.TimeUnit.DAYS.toMillis(2);
            for (java.util.Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
                if (entry.getValue() instanceof Long && (Long) entry.getValue() < old) {
                    editor.remove(entry.getKey());
                }
            }
            editor.putLong(eventKey, newEnd).apply();
        } catch (RuntimeException e) {
            LogUtils.w("CalendarEventExtender: could not remember the new end of " + eventKey + ": " + e);
        }
    }

    /** @return the new end the app gave the event, or -1 */
    static long extendedEnd(Context context, String eventKey) {
        try {
            return extendedPrefs(context).getLong(eventKey, -1);
        } catch (RuntimeException e) {
            return -1;
        }
    }

    /**
     * Whether a calendar check keeps the end the app gave the event instead of what the calendar
     * says: the app extended it, its alarm at the end is still snoozed or ringing, and the
     * calendar doesn't show the new end yet (it can lag behind until its next sync).
     */
    static boolean keepsExtendedEnd(Context context, CalendarAlarmEvent event, long now) {
        if (event.endAlarmId < 0) {
            return false;
        }
        final long extended = extendedEnd(context, event.eventKey);
        if (extended <= now - java.util.concurrent.TimeUnit.HOURS.toMillis(12) || extended < event.end) {
            return false;
        }
        for (AlarmInstance instance : AlarmInstance.getInstancesByAlarmId(context.getContentResolver(), event.endAlarmId)) {
            if (instance.mAlarmState == AlarmInstance.SNOOZE_STATE
                || instance.mAlarmState == AlarmInstance.FIRED_STATE) {
                return true;
            }
        }
        return false;
    }
}
