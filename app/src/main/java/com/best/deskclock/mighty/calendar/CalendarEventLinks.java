// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.content.ActivityNotFoundException;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.CalendarContract;

import com.best.deskclock.R;
import com.best.deskclock.uicomponents.toast.CustomToast;

/** Opens calendar events in the device's calendar app. */
final class CalendarEventLinks {

    private CalendarEventLinks() {
    }

    /**
     * Opens an occurrence of a calendar event for editing in the calendar app, or shows it where
     * the app can only show events.
     *
     * @param end the occurrence's end, 0 if unknown
     */
    static void edit(Context context, long eventId, long begin, long end) {
        final Uri uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId);
        final Intent edit = new Intent(Intent.ACTION_EDIT, uri)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (end > 0) {
            edit.putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end);
        }
        try {
            context.startActivity(edit);
        } catch (ActivityNotFoundException e) {
            // Some calendar apps can only show an event; editing starts from there.
            final Intent view = new Intent(Intent.ACTION_VIEW, uri)
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                context.startActivity(view);
            } catch (ActivityNotFoundException e2) {
                CustomToast.showLong(context, context.getString(R.string.calendar_alarm_no_calendar_app));
            }
        }
    }
}
