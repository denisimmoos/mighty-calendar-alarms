// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.content.ActivityNotFoundException;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.CalendarContract;

import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.best.deskclock.R;
import com.best.deskclock.uicomponents.toast.CustomToast;

/** Opens calendar events in the device's calendar app. */
final class CalendarEventLinks {

    private CalendarEventLinks() {
    }

    private static final long DAY = 86_400_000L;

    /**
     * @return the occurrence's start as the calendar keeps it, from the app's event key: the
     *     event's start, or for an all-day event midnight UTC of its day. The app's own begin of
     *     an all-day event is its alarm time, which no calendar app finds (#75). Keys from before
     *     #75 had the alarm time; their day is worked out from it.
     */
    static long calendarBegin(@Nullable String eventKey, long begin, boolean allDay) {
        long start = begin;
        final int at = eventKey == null ? -1 : eventKey.indexOf('@');
        if (at > 0) {
            try {
                start = Long.parseLong(eventKey.substring(at + 1));
            } catch (NumberFormatException e) {
                start = begin;
            }
        }
        return allDay && Math.floorMod(start, DAY) != 0 && !isLocalMidnight(start)
            ? DeviceCalendars.allDayOf(start) : start;
    }

    /** @return whether {@code time} is midnight here: where some calendars keep all-day events */
    private static boolean isLocalMidnight(long time) {
        return TodayAlarms.startOfDay(time) == time;
    }

    /**
     * Opens an occurrence of a calendar event for editing in the calendar app, or shows it where
     * the app can only show events.
     *
     * @param begin the occurrence's start as the calendar keeps it, see {@link #calendarBegin}
     * @param end   the occurrence's end, 0 if unknown
     */
    static void edit(Context context, long eventId, long begin, long end, boolean allDay) {
        final Uri uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId);
        try {
            context.startActivity(withTimes(new Intent(Intent.ACTION_EDIT, uri), begin, end, allDay));
        } catch (ActivityNotFoundException e) {
            // Some calendar apps can only show an event; editing starts from there.
            view(context, eventId, begin, end, allDay);
        }
    }

    /** Shows an occurrence of a calendar event in the calendar app, see {@link #edit}. */
    static void view(Context context, long eventId, long begin, long end, boolean allDay) {
        final Uri uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId);
        try {
            context.startActivity(withTimes(new Intent(Intent.ACTION_VIEW, uri), begin, end, allDay));
        } catch (ActivityNotFoundException e) {
            CustomToast.showLong(context, context.getString(R.string.calendar_alarm_no_calendar_app));
        }
    }

    @VisibleForTesting
    static Intent withTimes(Intent intent, long begin, long end, boolean allDay) {
        intent.putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (allDay) {
            intent.putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, true)
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end > begin ? end : begin + DAY);
        } else if (end > 0) {
            intent.putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end);
        }
        return intent;
    }
}
