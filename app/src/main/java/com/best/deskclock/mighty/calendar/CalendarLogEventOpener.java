// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.CalendarContract;

import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.uicomponents.toast.CustomToast;
import com.best.deskclock.utils.LogUtils;

/**
 * Opens the calendar event of an alarm log entry in the calendar app, at the occurrence the alarm
 * belonged to, whatever happened to the alarm. Entries store the event as "eventId@begin".
 */
public final class CalendarLogEventOpener {

    private CalendarLogEventOpener() {
    }

    /** The event and occurrence of a log entry. */
    @VisibleForTesting
    static final class Target {
        final long eventId;
        final long begin;

        Target(long eventId, long begin) {
            this.eventId = eventId;
            this.begin = begin;
        }
    }

    /** @return whether tapping the entry can open a calendar event (alarm entries, not checks) */
    public static boolean canOpen(CalendarAlarmLog.Entry entry) {
        return parse(entry.eventKey) != null;
    }

    @VisibleForTesting
    @Nullable
    static Target parse(@Nullable String eventKey) {
        if (eventKey == null) {
            return null;
        }
        final int at = eventKey.indexOf('@');
        if (at <= 0 || at == eventKey.length() - 1) {
            return null;
        }
        try {
            final long eventId = Long.parseLong(eventKey.substring(0, at));
            final long begin = Long.parseLong(eventKey.substring(at + 1));
            return eventId > 0 ? new Target(eventId, begin) : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Looks up the event in the background and opens it, or says that it no longer exists.
     */
    public static void open(Context context, CalendarAlarmLog.Entry entry) {
        final Target target = parse(entry.eventKey);
        if (target == null) {
            return;
        }
        final Context appContext = context.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        AppExecutors.getDiskIO().execute(() -> {
            final ContentResolver cr = appContext.getContentResolver();
            // An all-day event: its key may still have the alarm time instead of its day (#75).
            final boolean allDay = isAllDay(cr, target.eventId);
            final Target occurrence = allDay ? new Target(target.eventId,
                CalendarEventLinks.calendarBegin(entry.eventKey, target.begin, true)) : target;
            final long end = findEnd(cr, occurrence);
            main.post(() -> {
                if (end == NOT_FOUND) {
                    CustomToast.showLong(context, context.getString(R.string.alarm_log_event_gone));
                    return;
                }
                CalendarEventLinks.view(context, occurrence.eventId, occurrence.begin, end, allDay);
            });
        });
    }

    /** @return whether the event is an all-day event; {@code false} if that can't be read */
    @VisibleForTesting
    static boolean isAllDay(ContentResolver cr, long eventId) {
        try (Cursor c = cr.query(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId),
            new String[]{CalendarContract.Events.ALL_DAY}, null, null, null)) {
            return c != null && c.moveToFirst() && c.getInt(0) != 0;
        } catch (Exception e) {
            return false;
        }
    }

    @VisibleForTesting
    static final long NOT_FOUND = Long.MIN_VALUE;

    /**
     * @return the end of the occurrence, 0 if the event exists but its end is unknown, or
     * {@link #NOT_FOUND} if the event was deleted
     */
    @VisibleForTesting
    static long findEnd(ContentResolver cr, Target target) {
        try (Cursor c = cr.query(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, target.eventId),
            new String[]{CalendarContract.Events.DELETED, CalendarContract.Events.DTEND}, null, null, null)) {
            if (c == null || !c.moveToFirst() || c.getInt(0) != 0) {
                return NOT_FOUND;
            }
            final long dtEnd = c.isNull(1) ? 0 : c.getLong(1);
            final long end = instanceEnd(cr, target);
            if (end > 0) {
                return end;
            }
            // A single event: its own end. A repeating one has no DTEND; open it at its start.
            return dtEnd > target.begin ? dtEnd : 0;
        } catch (SecurityException e) {
            LogUtils.e("CalendarLogEventOpener: no calendar permission", e);
            return 0;
        } catch (Exception e) {
            LogUtils.e("CalendarLogEventOpener: could not look up the event", e);
            return 0;
        }
    }

    /** @return the end of the occurrence that starts at the entry's begin, or 0 */
    private static long instanceEnd(ContentResolver cr, Target target) {
        final Uri.Builder uri = CalendarContract.Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(uri, target.begin);
        ContentUris.appendId(uri, target.begin);
        try (Cursor c = cr.query(uri.build(), new String[]{CalendarContract.Instances.END},
            CalendarContract.Instances.EVENT_ID + "=? AND " + CalendarContract.Instances.BEGIN + "=?",
            new String[]{String.valueOf(target.eventId), String.valueOf(target.begin)}, null)) {
            return c != null && c.moveToFirst() ? c.getLong(0) : 0;
        } catch (Exception e) {
            return 0;
        }
    }
}
