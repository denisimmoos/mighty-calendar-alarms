// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.provider.CalendarContract;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;

import java.util.HashMap;
import java.util.Map;

@RunWith(RobolectricTestRunner.class)
public class CalendarLogEventOpenerTest {

    /** A calendar with a few events: id -> {deleted, dtEnd}, and occurrences "id@begin" -> end. */
    public static class FakeCalendar extends ContentProvider {
        static final Map<Long, long[]> EVENTS = new HashMap<>();
        static final Map<String, Long> INSTANCES = new HashMap<>();

        @Override
        public boolean onCreate() {
            return true;
        }

        @Override
        public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sortOrder) {
            final String path = uri.getPath();
            if (path != null && path.startsWith("/instances")) {
                final MatrixCursor c = new MatrixCursor(new String[]{CalendarContract.Instances.END});
                final Long end = INSTANCES.get(args[0] + "@" + args[1]);
                if (end != null) {
                    c.addRow(new Object[]{end});
                }
                return c;
            }
            final MatrixCursor c = new MatrixCursor(
                new String[]{CalendarContract.Events.DELETED, CalendarContract.Events.DTEND});
            final long[] event = EVENTS.get(Long.parseLong(uri.getLastPathSegment()));
            if (event != null) {
                c.addRow(new Object[]{event[0], event[1] == 0 ? null : event[1]});
            }
            return c;
        }

        @Override
        public String getType(Uri uri) {
            return null;
        }

        @Override
        public Uri insert(Uri uri, ContentValues values) {
            return null;
        }

        @Override
        public int delete(Uri uri, String selection, String[] args) {
            return 0;
        }

        @Override
        public int update(Uri uri, ContentValues values, String selection, String[] args) {
            return 0;
        }
    }

    private static CalendarAlarmLog.Entry entry(String key) {
        final CalendarAlarmLog.Entry entry = new CalendarAlarmLog.Entry();
        entry.eventKey = key;
        return entry;
    }

    @Test
    public void parsesTheEventAndOccurrence() {
        final CalendarLogEventOpener.Target target = CalendarLogEventOpener.parse("42@1764400000000");
        assertNotNull(target);
        assertEquals(42, target.eventId);
        assertEquals(1764400000000L, target.begin);
    }

    @Test
    public void onlyAlarmEntriesCanBeOpened() {
        assertTrue(CalendarLogEventOpener.canOpen(entry("7@1000")));
        // Calendar checks have no event; broken keys are ignored.
        assertFalse(CalendarLogEventOpener.canOpen(entry(null)));
        assertNull(CalendarLogEventOpener.parse(""));
        assertNull(CalendarLogEventOpener.parse("@1000"));
        assertNull(CalendarLogEventOpener.parse("7@"));
        assertNull(CalendarLogEventOpener.parse("x@1000"));
        assertNull(CalendarLogEventOpener.parse("0@1000"));
    }

    @Test
    public void findsTheOccurrenceOrSaysTheEventIsGone() {
        Robolectric.setupContentProvider(FakeCalendar.class, CalendarContract.AUTHORITY);
        FakeCalendar.EVENTS.clear();
        FakeCalendar.INSTANCES.clear();
        // A repeating event (no DTEND) with an occurrence, a single event, a deleted one.
        FakeCalendar.EVENTS.put(1L, new long[]{0, 0});
        FakeCalendar.INSTANCES.put("1@5000", 8000L);
        FakeCalendar.EVENTS.put(2L, new long[]{0, 9000});
        FakeCalendar.EVENTS.put(3L, new long[]{1, 9000});
        final android.content.ContentResolver cr =
            ApplicationProvider.getApplicationContext().getContentResolver();

        assertEquals(8000, CalendarLogEventOpener.findEnd(cr, CalendarLogEventOpener.parse("1@5000")));
        assertEquals(9000, CalendarLogEventOpener.findEnd(cr, CalendarLogEventOpener.parse("2@6000")));
        // An occurrence that no longer exists still opens the repeating event, at its start.
        assertEquals(0, CalendarLogEventOpener.findEnd(cr, CalendarLogEventOpener.parse("1@7000")));
        assertEquals(CalendarLogEventOpener.NOT_FOUND,
            CalendarLogEventOpener.findEnd(cr, CalendarLogEventOpener.parse("3@6000")));
        assertEquals(CalendarLogEventOpener.NOT_FOUND,
            CalendarLogEventOpener.findEnd(cr, CalendarLogEventOpener.parse("4@6000")));
    }
}
