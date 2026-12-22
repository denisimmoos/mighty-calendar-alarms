// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.Application;
import android.content.ContentProvider;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.provider.CalendarContract;

import androidx.annotation.NonNull;
import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.provider.Alarm;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.mighty.tasker.CalendarTasker;
import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.concurrent.TimeUnit;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class CalendarAlarmSyncTest {

    private static final long CALENDAR_ID = 7;
    private static final long OTHER_CALENDAR_ID = 8;
    private static final long EVENT_LENGTH_MS = TimeUnit.HOURS.toMillis(1);

    /** Events served by the fake calendar provider. */
    private static final List<FakeEvent> EVENTS = new ArrayList<>();

    private Application mContext;
    private ContentResolver mCr;
    private CalendarProfile mProfile;

    private record FakeEvent(long id, long calendarId, long begin, String title, int allDay, int status) {
        FakeEvent(long id, long calendarId, long begin, String title) {
            this(id, calendarId, begin, title, 0, CalendarContract.Attendees.ATTENDEE_STATUS_NONE);
        }

    }

    /**
     * Stands in for the system calendar provider. It only answers instance queries.
     */
    public static final class FakeCalendarProvider extends ContentProvider {
        @Override
        public boolean onCreate() {
            return true;
        }

        @Override
        public Cursor query(@NonNull Uri uri, String[] projection, String selection, String[] args, String sort) {
            if (uri.getPathSegments().get(0).equals("calendars")) {
                final MatrixCursor calendars = new MatrixCursor(projection);
                for (java.util.Map.Entry<Long, String> entry : CALENDARS.entrySet()) {
                    calendars.addRow(java.util.Arrays.copyOf(new Object[]{entry.getKey(), entry.getValue(),
                        CALENDAR_TYPES.getOrDefault(entry.getKey(), "com.google"), CALENDAR_NAMES.getOrDefault(entry.getKey(), "Calendar " + entry.getKey()), 0},
                        projection.length));
                }
                return calendars;
            }
            if (uri.getPathSegments().get(0).equals("events") && uri.getPathSegments().size() == 2
                && CalendarContract.Events.OWNER_ACCOUNT.equals(projection[0])) {
                // The calendar's owner, and whether the event is a changed occurrence.
                final MatrixCursor owner = new MatrixCursor(projection);
                owner.addRow(java.util.Arrays.copyOf(new Object[]{OWNER, null}, projection.length));
                return owner;
            }
            if (uri.getPathSegments().get(0).equals("attendees") && selection != null
                && selection.contains(CalendarContract.Attendees.ATTENDEE_TYPE)) {
                // The rooms booked for the event: name and address.
                ROOM_QUERIES++;
                final MatrixCursor rooms = new MatrixCursor(projection);
                final List<String[]> booked = ROOMS.get(Long.parseLong(args[0]));
                if (booked != null) {
                    for (String[] room : booked) {
                        rooms.addRow(new Object[]{room[0], room[1]});
                    }
                }
                return rooms;
            }
            if (uri.getPathSegments().get(0).equals("attendees")) {
                // The owner is always an attendee; guests come on top.
                final MatrixCursor attendees = new MatrixCursor(projection);
                attendees.addRow(new Object[]{OWNER});
                final List<String> guests = GUESTS.get(Long.parseLong(args[0]));
                if (guests != null) {
                    for (String guest : guests) {
                        attendees.addRow(new Object[]{guest});
                    }
                }
                return attendees;
            }
            if (uri.getPathSegments().get(0).equals("events") && uri.getPathSegments().size() == 2
                && CalendarContract.Events.RRULE.equals(projection[0])) {
                // Whether the event repeats.
                final MatrixCursor rule = new MatrixCursor(projection);
                final long id = Long.parseLong(uri.getLastPathSegment());
                Long dtstart = null;
                for (FakeEvent event : EVENTS) {
                    if (event.id() == id) {
                        dtstart = event.begin();
                    }
                }
                final Object[] values = {RECURRING.contains(id) ? "FREQ=WEEKLY" : null, null, dtstart};
                rule.addRow(java.util.Arrays.copyOf(values, projection.length));
                return rule;
            }
            if (uri.getPathSegments().get(0).equals("events") && uri.getPathSegments().size() == 2
                && CalendarContract.Events.ORIGINAL_ID.equals(projection[0])) {
                // Whether the event is a changed occurrence of a repeating event.
                final MatrixCursor original = new MatrixCursor(projection);
                final long id = Long.parseLong(uri.getLastPathSegment());
                original.addRow(new Object[]{CHANGED_OCCURRENCES.contains(id) ? 1L : null});
                return original;
            }
            if (uri.getPathSegments().get(0).equals("events") && uri.getPathSegments().size() == 2
                && CalendarContract.Events.IS_ORGANIZER.equals(projection[0])) {
                // Whether the owner organizes the event.
                final MatrixCursor organizer = new MatrixCursor(projection);
                final long id = Long.parseLong(uri.getLastPathSegment());
                organizer.addRow(new Object[]{NOT_ORGANIZED.contains(id) ? "0" : "1", null, OWNER});
                return organizer;
            }
            if (uri.getPathSegments().get(0).equals("events") && uri.getPathSegments().size() == 2
                && CalendarContract.Events.DTSTART.equals(projection[0])) {
                // The stored start and end of one event.
                final MatrixCursor times = new MatrixCursor(projection);
                final long id = Long.parseLong(uri.getLastPathSegment());
                times.addRow(new Object[]{DTSTARTS.get(id), DTENDS.get(id)});
                return times;
            }
            if (uri.getPathSegments().get(0).equals("events") && uri.getPathSegments().size() == 2
                && CalendarContract.Events.DTEND.equals(projection[0])) {
                // The stored end of one event.
                final MatrixCursor end = new MatrixCursor(projection);
                final Object[] row = new Object[projection.length];
                row[0] = DTENDS.get(Long.parseLong(uri.getLastPathSegment()));
                end.addRow(row);
                return end;
            }
            if (uri.getPathSegments().get(0).equals("events") && uri.getPathSegments().size() == 2) {
                // One event: its description and location.
                final MatrixCursor details = new MatrixCursor(projection);
                final String[] row = EVENT_DETAILS.get(Long.parseLong(uri.getLastPathSegment()));
                if (row != null) {
                    details.addRow(new Object[]{row[0], row[1]});
                }
                return details;
            }
            if (uri.getPathSegments().get(0).equals("events")) {
                final MatrixCursor deleted = new MatrixCursor(projection);
                for (Long id : DELETED_IDS) {
                    deleted.addRow(new Object[]{id});
                }
                return deleted;
            }
            INSTANCE_QUERIES++;
            if ((selection == null || !selection.startsWith(CalendarContract.Instances.EVENT_ID + "="))
                && args != null && BROKEN_CALENDARS.contains(Long.parseLong(args[0]))) {
                // An Error, not an Exception: DeviceCalendars catches exceptions itself.
                throw new Error("broken calendar " + args[0]);
            }
            if (CHANGES_DURING_QUERY > 0) {
                CHANGES_DURING_QUERY--;
                getContext().getContentResolver().notifyChange(CalendarContract.CONTENT_URI, null);
            }
            final List<String> segments = uri.getPathSegments();
            final long from = Long.parseLong(segments.get(segments.size() - 2));
            final long to = Long.parseLong(segments.get(segments.size() - 1));
            // Either the instances of a calendar, or of one event.
            final boolean byEvent = selection != null && selection.startsWith(CalendarContract.Instances.EVENT_ID + "=");
            final long calendarId = Long.parseLong(args[0]);
            final MatrixCursor cursor = new MatrixCursor(projection);
            for (FakeEvent event : EVENTS) {
                // Like the real provider: every instance that overlaps the window.
                if ((byEvent ? event.id() == calendarId : event.calendarId() == calendarId)
                    && endOf(event) > from && event.begin() <= to) {
                    final Object[] row = new Object[projection.length];
                    for (int i = 0; i < projection.length; i++) {
                        switch (projection[i]) {
                            case CalendarContract.Instances.EVENT_ID -> row[i] = event.id();
                            case CalendarContract.Instances.BEGIN -> row[i] = event.begin();
                            // Every fake event lasts one hour.
                            case CalendarContract.Instances.END -> row[i] = endOf(event);
                            case CalendarContract.Instances.TITLE -> row[i] = event.title();
                            case CalendarContract.Instances.ALL_DAY -> row[i] = event.allDay();
                            case CalendarContract.Instances.SELF_ATTENDEE_STATUS -> row[i] = event.status();
                            // Description and location as in EVENT_DETAILS: {description, location}.
                            case CalendarContract.Instances.DESCRIPTION -> row[i] =
                                EVENT_DETAILS.containsKey(event.id()) ? EVENT_DETAILS.get(event.id())[0] : null;
                            case CalendarContract.Instances.EVENT_LOCATION -> row[i] =
                                EVENT_DETAILS.containsKey(event.id()) ? EVENT_DETAILS.get(event.id())[1] : null;
                            default -> row[i] = null;
                        }
                    }
                    cursor.addRow(row);
                }
            }
            return cursor;
        }

        @Override
        public String getType(@NonNull Uri uri) {
            return null;
        }

        @Override
        public Uri insert(@NonNull Uri uri, ContentValues values) {
            // A changed occurrence of a repeating event becomes a new event.
            CHANGES.add(uri + " " + values);
            if (values.containsKey(CalendarContract.Events.DTEND)) {
                // Like Android's calendar (found on a test phone, 2026-11-29).
                throw new IllegalArgumentException("Exceptions can't overwrite dtend");
            }
            // Like some calendars, the new occurrence gets the length of the repeating event, and
            // stores it as a length.
            if (values.containsKey(CalendarContract.Events.DTSTART)) {
                DTENDS.put(EXCEPTION_ID, values.getAsLong(CalendarContract.Events.DTSTART) + EVENT_LENGTH_MS);
                WITH_DURATION.add(EXCEPTION_ID);
            }
            return Uri.parse("content://" + CalendarContract.AUTHORITY + "/events/" + EXCEPTION_ID);
        }

        @Override
        public int delete(@NonNull Uri uri, String selection, String[] args) {
            CHANGES.add("delete " + uri);
            return 1;
        }

        @Override
        public int update(@NonNull Uri uri, ContentValues values, String selection, String[] args) {
            final long id = Long.parseLong(uri.getLastPathSegment());
            // Like the real calendar: an event can't have both an end and a length.
            if (values.containsKey(CalendarContract.Events.DTEND) && WITH_DURATION.contains(id)
                && !(values.containsKey(CalendarContract.Events.DURATION)
                    && values.get(CalendarContract.Events.DURATION) == null)) {
                throw new IllegalArgumentException("Cannot have both DTEND and DURATION in an event");
            }
            if (REFUSED.contains(id)) {
                return 0;
            }
            CHANGES.add(uri + " " + values);
            if (values.containsKey(CalendarContract.Events.DTEND)) {
                DTENDS.put(id, values.getAsLong(CalendarContract.Events.DTEND));
                WITH_DURATION.remove(id);
            }
            if (values.containsKey(CalendarContract.Events.DTSTART)) {
                DTSTARTS.put(id, values.getAsLong(CalendarContract.Events.DTSTART));
            }
            return 1;
        }
    }

    @Before
    public void setUp() {
        clearEvents();
        mContext = ApplicationProvider.getApplicationContext();
        mCr = mContext.getContentResolver();
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.READ_CALENDAR);
        Robolectric.setupContentProvider(FakeCalendarProvider.class, CalendarContract.AUTHORITY);

        mProfile = new CalendarProfile();
        mProfile.name = "Work";
        mProfile.calendarId = CALENDAR_ID;
        mProfile.calendarName = "Work";
        mProfile.accountName = "someone@example.com";
        mProfile.titleRegex = "^Alarm:";
        mProfile.ringtone = Uri.parse("content://media/internal/audio/media/1");
        mProfile.autoSilenceDuration = CalendarProfile.RING_UNTIL_DISMISSED;
        mProfile.snoozeDuration = 5;
        mProfile.maxSnoozeCount = 2;
        mProfile.addProfile(mCr);
    }

    static final java.util.Set<Long> DELETED_IDS = new java.util.HashSet<>();

    /** How often the fake calendar was asked for event instances. */
    static int INSTANCE_QUERIES;

    /** Repeating events, and what was written to the calendar. */
    static final java.util.Set<Long> RECURRING = new java.util.HashSet<>();
    static final List<String> CHANGES = new ArrayList<>();
    static final long EXCEPTION_ID = 99;
    /** Events that are a changed occurrence of a repeating event, by event id. */
    static final java.util.Set<Long> CHANGED_OCCURRENCES = new java.util.HashSet<>();
    /** Events that store a length instead of an end, by event id. */
    static final java.util.Set<Long> WITH_DURATION = new java.util.HashSet<>();
    /** The end stored by the fake calendar for changed events, by event id. */
    static final java.util.Map<Long, Long> DTENDS = new java.util.HashMap<>();
    /** The start stored by the fake calendar for changed events, by event id. */
    static final java.util.Map<Long, Long> DTSTARTS = new java.util.HashMap<>();
    /** Events someone else organizes, by event id. */
    static final java.util.Set<Long> NOT_ORGANIZED = new java.util.HashSet<>();
    /** Events the fake calendar won't change, by event id. */
    static final java.util.Set<Long> REFUSED = new java.util.HashSet<>();
    /** End times that differ from the usual one hour, by event id. */
    static final java.util.Map<Long, Long> ENDS = new java.util.HashMap<>();
    /** Guests of an event (besides the owner), by event id. */
    static final java.util.Map<Long, List<String>> GUESTS = new java.util.HashMap<>();
    static final String OWNER = "me@example.com";

    static long endOf(FakeEvent event) {
        final Long end = ENDS.get(event.id());
        return end != null ? end : event.begin() + EVENT_LENGTH_MS;
    }

    static final java.util.Map<Long, String> CALENDARS = new java.util.TreeMap<>();
    /** Account type of a calendar, "com.google" if not set. */
    static final java.util.Map<Long, String> CALENDAR_TYPES = new java.util.HashMap<>();
    /** Display names of calendars; "Calendar ID" when not set (screenshots use real ones). */
    static final java.util.Map<Long, String> CALENDAR_NAMES = new java.util.HashMap<>();

    /** Description and location by event id. */
    static final java.util.Map<Long, String[]> EVENT_DETAILS = new java.util.HashMap<>();
    /** How often the booked rooms were read. */
    static int ROOM_QUERIES;
    /** Rooms booked for an event, as resource attendees: name and address. */
    static final java.util.Map<Long, List<String[]>> ROOMS = new java.util.HashMap<>();

    /** Calendars whose events can't be read: reading them throws every time. */
    static final java.util.Set<Long> BROKEN_CALENDARS = new java.util.HashSet<>();

    public static void clearEvents() {
        BROKEN_CALENDARS.clear();
        INSTANCE_QUERIES = 0;
        ROOM_QUERIES = 0;
        CHANGES_DURING_QUERY = 0;
        EVENTS.clear();
        GUESTS.clear();
        EVENT_DETAILS.clear();
        ROOMS.clear();
        CALENDAR_TYPES.clear();
        CALENDAR_NAMES.clear();
        DELETED_IDS.clear();
        RECURRING.clear();
        ENDS.clear();
        CHANGES.clear();
        WITH_DURATION.clear();
        DTENDS.clear();
        DTSTARTS.clear();
        NOT_ORGANIZED.clear();
        REFUSED.clear();
        CHANGED_OCCURRENCES.clear();
        CALENDARS.clear();
        CALENDARS.put(CALENDAR_ID, "someone@example.com");
        CALENDARS.put(OTHER_CALENDAR_ID, "someone@example.com");
    }

    private static long inHours(int hours) {
        final Calendar c = Calendar.getInstance();
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        c.add(Calendar.HOUR_OF_DAY, hours);
        return c.getTimeInMillis();
    }

    public static void addEvent(long id, long calendarId, long begin, String title) {
        EVENTS.add(new FakeEvent(id, calendarId, begin, title));
    }

    /** An all-day event; {@code begin} is midnight UTC of its day, as the calendar stores it. */
    static void addAllDayEvent(long id, long calendarId, long begin, String title) {
        EVENTS.add(new FakeEvent(id, calendarId, begin, title, 1, CalendarContract.Attendees.ATTENDEE_STATUS_NONE));
    }

    /** Calendar changes the fake reports while it is asked for instances, one per query. */
    static int CHANGES_DURING_QUERY;

    private List<CalendarAlarmEvent> events() {
        return CalendarAlarmEvent.getEventsForProfile(mCr, mProfile.id);
    }

    @Test
    public void matchingEventsBecomeAlarmsAtTheirStartTime() {
        final long begin = inHours(3);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, begin, "Alarm: Dentist"));
        EVENTS.add(new FakeEvent(2, CALENDAR_ID, inHours(4), "Team meeting"));
        EVENTS.add(new FakeEvent(3, OTHER_CALENDAR_ID, inHours(5), "Alarm: other calendar"));
        EVENTS.add(new FakeEvent(4, CALENDAR_ID, inHours(24 * 8), "Alarm: too far ahead"));

        CalendarAlarmSync.syncAll(mContext);

        final List<CalendarAlarmEvent> rows = events();
        assertEquals(1, rows.size());
        final Alarm alarm = Alarm.getAlarm(mCr, rows.get(0).alarmId);
        assertNotNull(alarm);
        assertTrue(alarm.enabled);
        assertEquals("Alarm: Dentist", alarm.label);
        assertEquals(CalendarProfile.RING_UNTIL_DISMISSED, alarm.autoSilenceDuration);
        assertEquals(5, alarm.snoozeDuration);
        assertEquals(mProfile.ringtone, alarm.alert);

        final List<AlarmInstance> instances = AlarmInstance.getInstancesByAlarmId(mCr, alarm.id);
        assertEquals(1, instances.size());
        assertEquals(begin, instances.get(0).getAlarmTime().getTimeInMillis());

        // Calendar alarms stay out of the normal alarm list.
        assertTrue(Alarm.getUserAlarms(mCr).isEmpty());
    }

    private List<CalendarAlarmLog.Entry> checkFailures() {
        final List<CalendarAlarmLog.Entry> failures = new ArrayList<>();
        for (CalendarAlarmLog.Entry entry : CalendarAlarmLog.getEntries(mContext, CalendarProfile.INVALID_ID)) {
            if (CalendarAlarmLog.CHECK_FAILED.equals(entry.type)) {
                failures.add(entry);
            }
        }
        return failures;
    }

    /** #101: a profile whose check throws every time leaves a trace, once a day. */
    @Test
    public void aFailingProfileCheckIsLoggedOnceADayAndTheOtherProfilesAreStillChecked() {
        final CalendarProfile broken = new CalendarProfile();
        broken.name = "Gym";
        broken.calendarId = OTHER_CALENDAR_ID;
        broken.calendarName = "Calendar " + OTHER_CALENDAR_ID;
        broken.accountName = "someone@example.com";
        broken.titleRegex = "^Alarm:";
        broken.addProfile(mCr);
        BROKEN_CALENDARS.add(OTHER_CALENDAR_ID);
        addEvent(1, CALENDAR_ID, inHours(3), "Alarm: Dentist");
        addEvent(2, OTHER_CALENDAR_ID, inHours(4), "Alarm: Gym");

        assertFalse(CalendarAlarmSync.syncAll(mContext));

        // The other profile still got its alarm.
        assertEquals(1, events().size());
        final List<CalendarAlarmLog.Entry> failures = checkFailures();
        assertEquals(1, failures.size());
        final CalendarAlarmLog.Entry failure = failures.get(0);
        assertEquals(broken.id, failure.profileId);
        assertEquals("Gym", CalendarAlarmLog.title(mContext, failure));
        assertEquals("Check failed", CalendarAlarmLog.describeOutcome(mContext, failure));
        assertTrue(CalendarAlarmLog.isProblem(failure));
        // It shows in the profile's own history too.
        assertEquals(1, CalendarAlarmLog.getEntries(mContext, broken.id).size());

        // Failing again the same day adds nothing.
        assertFalse(CalendarAlarmSync.syncAll(mContext));
        assertEquals(1, checkFailures().size());

        // A day later it is written again.
        final ContentValues older = new ContentValues();
        older.put(com.best.deskclock.provider.EventLogStore.TIMESTAMP,
            failure.time - TimeUnit.HOURS.toMillis(25));
        mCr.update(com.best.deskclock.provider.EventLogStore.CONTENT_URI, older,
            com.best.deskclock.provider.EventLogStore._ID + "=?", new String[]{String.valueOf(failure.id)});
        assertFalse(CalendarAlarmSync.syncAll(mContext));
        assertEquals(2, checkFailures().size());

        // Once the calendar can be read, the check succeeds and the alarm is set.
        BROKEN_CALENDARS.clear();
        assertTrue(CalendarAlarmSync.syncAll(mContext));
        assertEquals(1, CalendarAlarmEvent.getEventsForProfile(mCr, broken.id).size());
        assertEquals(2, checkFailures().size());
    }

    /** #101: the background check is retried when a profile's check failed. */
    @Test
    public void theWorkerRetriesAFailedCheck() {
        mProfile.calendarId = OTHER_CALENDAR_ID;
        mProfile.calendarName = "Calendar " + OTHER_CALENDAR_ID;
        mProfile.updateCalendar(mCr);
        BROKEN_CALENDARS.add(OTHER_CALENDAR_ID);

        assertEquals(androidx.work.ListenableWorker.Result.retry(),
            worker(CalendarAlarmWorker.TAG_NOW).doWork());

        BROKEN_CALENDARS.clear();
        assertEquals(androidx.work.ListenableWorker.Result.success(),
            worker(CalendarAlarmWorker.TAG_NOW).doWork());
    }

    /** #101: the 15-minute check and the change watch are never put on the retry backoff. */
    @Test
    public void thePeriodicAndChangeChecksDoNotRetry() {
        mProfile.calendarId = OTHER_CALENDAR_ID;
        mProfile.calendarName = "Calendar " + OTHER_CALENDAR_ID;
        mProfile.updateCalendar(mCr);
        BROKEN_CALENDARS.add(OTHER_CALENDAR_ID);

        // The periodic request carries no tag of its own.
        assertEquals(androidx.work.ListenableWorker.Result.success(), worker().doWork());
        assertEquals(androidx.work.ListenableWorker.Result.success(), CalendarAlarmWorker.resultOf(
            false, java.util.Collections.singleton(CalendarAlarmWorker.TAG_CHANGE_TRIGGER)));
        assertEquals(androidx.work.ListenableWorker.Result.retry(), CalendarAlarmWorker.resultOf(
            false, java.util.Collections.singleton(CalendarAlarmWorker.TAG_NOW)));
    }

    private CalendarAlarmWorker worker(String... tags) {
        final androidx.work.WorkerParameters params = new androidx.work.WorkerParameters(
            java.util.UUID.randomUUID(), androidx.work.Data.EMPTY, java.util.Arrays.asList(tags),
            new androidx.work.WorkerParameters.RuntimeExtras(), 0, 0, null, null, null, null, null, null);
        return new CalendarAlarmWorker(mContext, params);
    }

    /** #101: a check that fails as a whole is logged without a profile, once a day. */
    @Test
    public void aFailedWholeCheckIsLoggedWithoutAProfile() {
        CalendarAlarmLog.recordCheckFailed(mContext, null);
        CalendarAlarmLog.recordCheckFailed(mContext, null);

        final List<CalendarAlarmLog.Entry> failures = checkFailures();
        assertEquals(1, failures.size());
        final CalendarAlarmLog.Entry failure = failures.get(0);
        assertEquals(CalendarProfile.INVALID_ID, failure.profileId);
        assertEquals("Calendar check", CalendarAlarmLog.title(mContext, failure));
        assertEquals(-1, CalendarAlarmLog.describeLine(mContext, failure,
            CalendarAlarmLog.currentProfileNames(mCr), true).indexOf("profile"));
    }

    @Test
    public void syncIsStableAndFollowsMovedEvents() {
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "Alarm: Dentist"));
        CalendarAlarmSync.syncAll(mContext);
        final long firstAlarmId = events().get(0).alarmId;

        // A second sync changes nothing.
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(1, events().size());
        assertEquals(firstAlarmId, events().get(0).alarmId);

        // Moving the event replaces the alarm.
        EVENTS.clear();
        final long newBegin = inHours(6);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, newBegin, "Alarm: Dentist"));
        CalendarAlarmSync.syncAll(mContext);

        // The old alarm is gone; SQLite may give its id to the new alarm.
        final List<CalendarAlarmEvent> rows = events();
        assertEquals(1, rows.size());
        assertEquals(newBegin, rows.get(0).begin);
        assertEquals(1, Alarm.getAlarms(mCr, null).size());
        final List<AlarmInstance> moved = AlarmInstance.getInstancesByAlarmId(mCr, rows.get(0).alarmId);
        assertEquals(1, moved.size());
        assertEquals(newBegin, moved.get(0).getAlarmTime().getTimeInMillis());

        // Deleting the event removes its alarm.
        EVENTS.clear();
        CalendarAlarmSync.syncAll(mContext);
        assertTrue(events().isEmpty());
        assertTrue(Alarm.getAlarms(mCr, null).isEmpty());
    }

    /** A task list given to one alarm survives later checks and can be set back to the profile's. */
    @Test
    public void ownTaskListOfAnAlarmStays() {
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "Alarm: Dentist"));
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent row = events().get(0);
        assertEquals(CalendarAlarmEvent.TASK_LIST_OF_PROFILE, row.taskListId);

        CalendarAlarmSync.setEventTaskList(mContext, row.id, 2, CalendarTasker.WHEN_START);
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(2, events().get(0).taskListId);
        assertEquals(CalendarTasker.WHEN_START, events().get(0).taskListWhen);
        // The alarm itself is untouched.
        assertEquals(row.alarmId, events().get(0).alarmId);

        // "No task list" keeps no "When"; the profile's list again clears it.
        CalendarAlarmSync.setEventTaskList(mContext, row.id, CalendarAlarmEvent.TASK_LIST_NONE, CalendarTasker.WHEN_START);
        assertEquals(CalendarAlarmEvent.TASK_LIST_NONE, events().get(0).taskListId);
        assertEquals(0, events().get(0).taskListWhen);
        CalendarAlarmSync.setEventTaskList(mContext, row.id, CalendarAlarmEvent.TASK_LIST_OF_PROFILE, 0);
        assertFalse(events().get(0).hasOwnTaskList());
    }

    /** The task list of one alarm is in the backup and comes back with a restore. */
    @Test
    public void ownTaskListOfAnAlarmIsInTheBackup() throws Exception {
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "Alarm: Dentist"));
        EVENTS.add(new FakeEvent(2, CALENDAR_ID, inHours(5), "Alarm: Doctor"));
        CalendarAlarmSync.syncAll(mContext);
        CalendarAlarmSync.setEventTaskList(mContext, events().get(0).id, 2, CalendarTasker.WHEN_START);
        CalendarAlarmSync.setEventTaskList(mContext, events().get(1).id, CalendarAlarmEvent.TASK_LIST_NONE, 0);

        final org.json.JSONArray backup = CalendarProfileRestore.exportProfiles(mCr);
        CalendarProfileRestore.replaceAll(mContext, backup);
        CalendarAlarmSync.syncAll(mContext);

        final List<CalendarAlarmEvent> rows = CalendarAlarmEvent.getEventsForProfile(mCr,
            CalendarProfile.getProfiles(mCr).get(0).id);
        assertEquals(2, rows.size());
        assertEquals(2, rows.get(0).taskListId);
        assertEquals(CalendarTasker.WHEN_START, rows.get(0).taskListWhen);
        assertEquals(CalendarAlarmEvent.TASK_LIST_NONE, rows.get(1).taskListId);
    }

    /**
     * When the alarm rings, its own list pops up instead of the profile's, also with the
     * profile's task list off; "No task list" shows nothing; without its own list the profile's.
     */
    @Test
    public void ringingAlarmShowsItsOwnTaskList() throws Exception {
        final List<com.best.deskclock.mighty.tasklist.TaskLists.TaskList> lists =
            com.best.deskclock.mighty.tasklist.TaskLists.getAll(mContext);
        mProfile.taskListEnabled = true;
        mProfile.taskListId = lists.get(0).id();
        mProfile.taskListWhen = CalendarTasker.WHEN_START;
        mProfile.updateProfile(mCr);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "Alarm: Dentist"));
        EVENTS.add(new FakeEvent(2, CALENDAR_ID, inHours(4), "Alarm: Shop"));
        EVENTS.add(new FakeEvent(3, CALENDAR_ID, inHours(5), "Alarm: Plain"));
        CalendarAlarmSync.syncAll(mContext);
        final List<CalendarAlarmEvent> rows = events();
        CalendarAlarmSync.setEventTaskList(mContext, rows.get(1).id, lists.get(1).id(), CalendarTasker.WHEN_START);
        CalendarAlarmSync.setEventTaskList(mContext, rows.get(0).id, CalendarAlarmEvent.TASK_LIST_NONE, 0);

        assertNull(ring(rows.get(0).alarmId));
        assertEquals(lists.get(1).name(), ring(rows.get(1).alarmId).listName);
        assertEquals(lists.get(0).name(), ring(rows.get(2).alarmId).listName);

        // The profile shows no list any more: only the alarm with its own list has one.
        mProfile.taskListEnabled = false;
        mProfile.updateProfile(mCr);
        com.best.deskclock.mighty.tasklist.TaskListRuns.put(mContext, emptyRun(rows.get(1).alarmId));
        com.best.deskclock.mighty.tasklist.TaskListRuns.put(mContext, emptyRun(rows.get(2).alarmId));
        assertEquals(lists.get(1).name(), ring(rows.get(1).alarmId).listName);
        // Nothing pops up, and the run kept under this alarm id is gone with the new ring (#80).
        assertNull(ring(rows.get(2).alarmId));
    }

    /** A run of an earlier ring under this alarm id, for {@link #ring}. */
    private static com.best.deskclock.mighty.tasklist.TaskListRuns.Run emptyRun(long alarmId) {
        final com.best.deskclock.mighty.tasklist.TaskListRuns.Run run = new com.best.deskclock.mighty.tasklist.TaskListRuns.Run();
        run.alarmId = alarmId;
        run.listName = "";
        run.created = System.currentTimeMillis();
        return run;
    }

    /** Rings the alarm for the task list and returns the list that popped up, if any. */
    private com.best.deskclock.mighty.tasklist.TaskListRuns.Run ring(long alarmId) throws Exception {
        final AlarmInstance instance = AlarmInstance.getInstancesByAlarmId(mCr, alarmId).get(0);
        com.best.deskclock.mighty.tasklist.CalendarTaskList.onRang(mContext, instance, false);
        com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        return com.best.deskclock.mighty.tasklist.TaskListRuns.get(mContext, alarmId);
    }

    /** Moving a single event keeps its own task list, like a switched off alarm stays off. */
    @Test
    public void ownTaskListFollowsAMovedEvent() {
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "Alarm: Dentist"));
        CalendarAlarmSync.syncAll(mContext);
        CalendarAlarmSync.setEventTaskList(mContext, events().get(0).id, 3, CalendarTasker.WHEN_END);

        EVENTS.clear();
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(6), "Alarm: Dentist"));
        CalendarAlarmSync.syncAll(mContext);
        final List<CalendarAlarmEvent> rows = events();
        assertEquals(1, rows.size());
        assertEquals(inHours(6), rows.get(0).begin);
        assertEquals(3, rows.get(0).taskListId);
        assertEquals(CalendarTasker.WHEN_END, rows.get(0).taskListWhen);
    }

    /** In a repeating event the list belongs to one occurrence: a moved one doesn't pass it on. */
    @Test
    public void ownTaskListStaysWithOneOccurrence() {
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "Alarm: Gym"));
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(27), "Alarm: Gym"));
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent first = events().get(0);
        CalendarAlarmSync.setEventTaskList(mContext, first.id, 3, CalendarTasker.WHEN_START);
        CalendarAlarmSync.syncAll(mContext);
        final List<CalendarAlarmEvent> rows = events();
        assertEquals(3, rows.get(0).taskListId);
        assertEquals(CalendarAlarmEvent.TASK_LIST_OF_PROFILE, rows.get(1).taskListId);

        // The first occurrence moves: with two occurrences nobody can tell which is which.
        EVENTS.clear();
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(4), "Alarm: Gym"));
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(27), "Alarm: Gym"));
        CalendarAlarmSync.syncAll(mContext);
        for (CalendarAlarmEvent event : events()) {
            assertFalse(event.hasOwnTaskList());
        }
    }

    @Test
    public void singleEventCanBeSwitchedOffAndOn() {
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "Alarm: Dentist"));
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent row = events().get(0);

        CalendarAlarmSync.setEventEnabled(mContext, row.id, false);
        assertTrue(Alarm.getAlarms(mCr, null).isEmpty());

        // The switch survives later syncs.
        CalendarAlarmSync.syncAll(mContext);
        assertFalse(events().get(0).userEnabled);
        assertTrue(Alarm.getAlarms(mCr, null).isEmpty());

        CalendarAlarmSync.setEventEnabled(mContext, row.id, true);
        assertNotNull(Alarm.getAlarm(mCr, events().get(0).alarmId));
    }

    @Test
    public void dismissedAlarmIsNotRecreated() {
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "Alarm: Dentist"));
        CalendarAlarmSync.syncAll(mContext);
        final long alarmId = events().get(0).alarmId;

        // Dismissing a one-time calendar alarm deletes it.
        Alarm.deleteAlarm(mCr, alarmId);
        assertEquals(CalendarAlarmEvent.ALARM_CONSUMED, events().get(0).alarmId);

        CalendarAlarmSync.syncAll(mContext);
        assertTrue(Alarm.getAlarms(mCr, null).isEmpty());
        assertEquals(CalendarAlarmEvent.ALARM_CONSUMED, events().get(0).alarmId);
    }

    @Test
    public void disablingTheProfileRemovesItsAlarms() {
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "Alarm: Dentist"));
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(1, Alarm.getAlarms(mCr, null).size());

        mProfile.enabled = false;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);
        assertTrue(Alarm.getAlarms(mCr, null).isEmpty());
        assertEquals(1, events().size());

        mProfile.enabled = true;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(1, Alarm.getAlarms(mCr, null).size());
    }

    @Test
    public void deletingTheProfileRemovesItsAlarms() {
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "Alarm: Dentist"));
        CalendarAlarmSync.syncAll(mContext);

        CalendarAlarmSync.deleteProfile(mContext, mProfile.id);
        assertTrue(Alarm.getAlarms(mCr, null).isEmpty());
        assertTrue(CalendarAlarmEvent.getAllEvents(mCr).isEmpty());
        assertNull(CalendarProfile.getProfile(mCr, mProfile.id));
    }

    @Test
    public void snoozeLimitFollowsTheProfile() {
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "Alarm: Dentist"));
        CalendarAlarmSync.syncAll(mContext);
        final AlarmInstance instance = AlarmInstance.getInstancesByAlarmId(mCr, events().get(0).alarmId).get(0);

        instance.mSnoozeCount = 1;
        assertFalse(CalendarAlarmRules.isSnoozeLimitReached(mCr, instance));
        instance.mSnoozeCount = 2;
        assertTrue(CalendarAlarmRules.isSnoozeLimitReached(mCr, instance));

        mProfile.maxSnoozeCount = 0;
        mProfile.updateProfile(mCr);
        instance.mSnoozeCount = 50;
        assertFalse(CalendarAlarmRules.isSnoozeLimitReached(mCr, instance));
    }

    @Test
    public void lookaheadWindowFollowsTheProfile() {
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(24 * 20), "Alarm: in 20 days"));
        CalendarAlarmSync.syncAll(mContext);
        assertTrue(events().isEmpty());

        mProfile.lookaheadDays = 30;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(1, events().size());
        assertNotNull(Alarm.getAlarm(mCr, events().get(0).alarmId));

        // Values outside 7..30 are clamped.
        mProfile.lookaheadDays = 365;
        mProfile.updateProfile(mCr);
        assertEquals(30, CalendarProfile.getProfile(mCr, mProfile.id).lookaheadDays);
    }

    @Test
    public void flashlightIsOffByDefaultAndFollowsTheProfile() {
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "Alarm: flash"));
        CalendarAlarmSync.syncAll(mContext);
        final long alarmId = events().get(0).alarmId;
        org.junit.Assert.assertFalse(Alarm.getAlarm(mCr, alarmId).flash);
        org.junit.Assert.assertFalse(com.best.deskclock.provider.AlarmInstance
            .getInstancesByAlarmId(mCr, alarmId).get(0).mFlash);

        mProfile.flash = true;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);
        assertTrue(Alarm.getAlarm(mCr, alarmId).flash);
        assertTrue(com.best.deskclock.provider.AlarmInstance
            .getInstancesByAlarmId(mCr, alarmId).get(0).mFlash);
    }

    @Test
    public void vibrateOnlyMakesTheAlarmSilentAndVibrating() {
        mProfile.vibrate = false;
        mProfile.vibrateOnly = true;
        mProfile.updateProfile(mCr);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "Alarm: quiet"));
        CalendarAlarmSync.syncAll(mContext);
        final long alarmId = events().get(0).alarmId;
        final com.best.deskclock.provider.AlarmInstance instance = com.best.deskclock.provider.AlarmInstance
            .getInstancesByAlarmId(mCr, alarmId).get(0);
        assertEquals(com.best.deskclock.utils.RingtoneUtils.RINGTONE_SILENT, instance.mRingtone);
        assertTrue(instance.mVibrate);

        // Turning it off brings the sound back.
        mProfile.vibrateOnly = false;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);
        org.junit.Assert.assertNotEquals(com.best.deskclock.utils.RingtoneUtils.RINGTONE_SILENT,
            Alarm.getAlarm(mCr, alarmId).alert);
    }

    @Test
    public void eventMovedByDeleteAndAddLeavesOneAlert() {
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "Alarm: Dentist"));
        CalendarAlarmSync.syncAll(mContext);

        // The calendar app deleted event 1 (still waiting to sync) and added event 2 at the new time.
        DELETED_IDS.add(1L);
        EVENTS.add(new FakeEvent(2, CALENDAR_ID, inHours(5), "Alarm: Dentist"));
        CalendarAlarmSync.syncAll(mContext);

        final List<CalendarAlarmEvent> rows = events();
        assertEquals(1, rows.size());
        assertEquals(inHours(5), rows.get(0).begin);
        assertEquals(1, Alarm.getAlarms(mCr, null).size());
    }

    @Test
    public void switchingTheProfileOffStopsRingingAndScheduledAlarms() {
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "Alarm: later"));
        EVENTS.add(new FakeEvent(2, CALENDAR_ID, inHours(4), "Alarm: much later"));
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(2, Alarm.getAlarms(mCr, null).size());

        // The first alarm is ringing right now.
        final long ringingAlarmId = events().get(0).alarmId;
        AlarmInstance ringing = AlarmInstance.getInstancesByAlarmId(mCr, ringingAlarmId).get(0);
        com.best.deskclock.alarms.AlarmStateManager.setFiredState(mContext, ringing);

        mProfile.enabled = false;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncProfile(mContext, mProfile.id);

        assertTrue(Alarm.getAlarms(mCr, null).isEmpty());
        assertTrue(AlarmInstance.getInstances(mCr, null).isEmpty());

        // Switching it back on brings the future alarms back.
        mProfile.enabled = true;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncProfile(mContext, mProfile.id);
        assertEquals(2, Alarm.getAlarms(mCr, null).size());
    }

    @Test
    public void flashOnlyBlinksWithoutSoundOrVibration() {
        mProfile.flashOnly = true;
        mProfile.flash = false;
        mProfile.updateProfile(mCr);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "Alarm: flash only"));
        CalendarAlarmSync.syncAll(mContext);
        final AlarmInstance instance = AlarmInstance.getInstancesByAlarmId(mCr, events().get(0).alarmId).get(0);
        assertEquals(com.best.deskclock.utils.RingtoneUtils.RINGTONE_SILENT, instance.mRingtone);
        org.junit.Assert.assertFalse(instance.mVibrate);
        assertTrue(instance.mFlash);
    }

    @Test
    public void invalidRegexMatchesNothing() {
        mProfile.titleRegex = "Alarm:(";
        mProfile.updateProfile(mCr);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "Alarm:( Dentist"));
        CalendarAlarmSync.syncAll(mContext);
        assertTrue(events().isEmpty());
    }

    @Test
    public void eventStartingSoonIsNotSkipped() {
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(2)
            - (System.currentTimeMillis() % 60000), "Alarm: soon"));
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(1, Alarm.getAlarms(mCr, null).size());
    }

    @Test
    public void eventMatchedByTwoProfilesGetsOneAlarm() {
        final CalendarProfile second = new CalendarProfile();
        second.name = "Second";
        second.calendarId = CALENDAR_ID;
        second.accountName = "someone@example.com";
        second.titleRegex = "Dentist";
        second.addProfile(mCr);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "Alarm: Dentist"));

        CalendarAlarmSync.syncAll(mContext);
        CalendarAlarmSync.syncAll(mContext);

        assertEquals(1, Alarm.getAlarms(mCr, null).size());
        assertEquals(1, AlarmInstance.getInstances(mCr, null).size());
    }

    /** Review finding 1: switching an alarm off must not hand its event to the next profile. */
    @Test
    public void switchedOffAlarmIsNotTakenOverByAnotherProfile() {
        final CalendarProfile second = new CalendarProfile();
        second.name = "Dentist";
        second.calendarId = CALENDAR_ID;
        second.accountName = "someone@example.com";
        second.titleRegex = "Dentist";
        second.addProfile(mCr);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "Alarm: Dentist"));
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(1, Alarm.getAlarms(mCr, null).size());

        CalendarAlarmSync.setEventEnabled(mContext, events().get(0).id, false);
        CalendarAlarmSync.syncAll(mContext);
        CalendarAlarmSync.syncAll(mContext);

        assertTrue(Alarm.getAlarms(mCr, null).isEmpty());
        assertTrue(CalendarAlarmEvent.getEventsForProfile(mCr, second.id).isEmpty());

        // Switched on again, the first profile rings for it as before.
        CalendarAlarmSync.setEventEnabled(mContext, events().get(0).id, true);
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(1, Alarm.getAlarms(mCr, null).size());
    }

    /** The "Next alarm" widget menu finds the next alarm's event and profile. */
    @Test
    public void widgetMenuFindsTheNextAlarmsEventAndProfile() {
        assertNull(NextAlarmMenuActivity.loadTarget(mContext));
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(5), "Alarm: Later"));
        EVENTS.add(new FakeEvent(2, CALENDAR_ID, inHours(2), "Alarm: Sooner"));
        CalendarAlarmSync.syncAll(mContext);

        NextAlarmMenuActivity.Target target = NextAlarmMenuActivity.loadTarget(mContext);
        assertNotNull(target);
        assertEquals("Alarm: Sooner", target.event.title);
        assertEquals(mProfile.id, target.profile.id);

        // Disabled from the menu, the widget moves on to the next event.
        CalendarAlarmSync.setEventEnabled(mContext, target.event.id, false);
        target = NextAlarmMenuActivity.loadTarget(mContext);
        assertNotNull(target);
        assertEquals("Alarm: Later", target.event.title);
    }

    /** "Disable profile" in the widget menu silences all of the profile's events, and back on. */
    @Test
    public void widgetMenuSwitchesTheProfileOffAndOn() {
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(2), "Alarm: One"));
        EVENTS.add(new FakeEvent(2, CALENDAR_ID, inHours(4), "Alarm: Two"));
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(2, Alarm.getAlarms(mCr, null).size());

        NextAlarmMenuActivity.setProfileEnabled(mContext, mProfile.id, false);
        assertFalse(CalendarProfile.getProfile(mCr, mProfile.id).enabled);
        assertTrue(Alarm.getAlarms(mCr, null).isEmpty());
        assertNull(NextAlarmMenuActivity.loadTarget(mContext));

        NextAlarmMenuActivity.setProfileEnabled(mContext, mProfile.id, true);
        assertEquals(2, Alarm.getAlarms(mCr, null).size());
        // Other settings stay as they were.
        assertEquals("^Alarm:", CalendarProfile.getProfile(mCr, mProfile.id).titleRegex);
    }

    /** Deleting a repeating event from the widget menu cancels only that occurrence. */
    @Test
    public void widgetMenuDeletesOnlyOneOccurrenceOfARepeatingEvent() {
        final long first = inHours(2);
        final long second = first + TimeUnit.DAYS.toMillis(1);
        RECURRING.add(1L);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, first, "Alarm: Weekly"));
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, second, "Alarm: Weekly"));
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent event = NextAlarmMenuActivity.loadTarget(mContext).event;
        assertEquals(first, event.begin);

        assertTrue(NextAlarmMenuActivity.isRecurring(mCr, event.eventId));
        assertTrue(NextAlarmMenuActivity.deleteFromCalendar(mContext, event, true));

        assertEquals(1, CHANGES.size());
        final String change = CHANGES.get(0);
        // An exception for this one occurrence, never a delete of the series.
        assertTrue(change, change.startsWith(CalendarContract.Events.CONTENT_EXCEPTION_URI + "/1 "));
        assertTrue(change, change.contains(CalendarContract.Events.ORIGINAL_INSTANCE_TIME + "=" + first));
        assertTrue(change, change.contains(CalendarContract.Events.STATUS + "=" + CalendarContract.Events.STATUS_CANCELED));
    }

    /** A single event is deleted as a whole. */
    @Test
    public void widgetMenuDeletesASingleEvent() {
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(2), "Alarm: Once"));
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent event = NextAlarmMenuActivity.loadTarget(mContext).event;

        assertFalse(NextAlarmMenuActivity.isRecurring(mCr, event.eventId));
        assertTrue(NextAlarmMenuActivity.deleteFromCalendar(mContext, event, false));
        assertEquals(List.of("delete " + CalendarContract.Events.CONTENT_URI + "/1"), CHANGES);
    }

    /** Disabling one occurrence of a repeating event keeps the alarms of the other occurrences. */
    @Test
    public void widgetMenuDisablesOnlyOneOccurrenceOfARepeatingEvent() {
        final long first = inHours(2);
        final long second = first + TimeUnit.DAYS.toMillis(1);
        RECURRING.add(1L);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, first, "Alarm: Weekly"));
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, second, "Alarm: Weekly"));
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(2, Alarm.getAlarms(mCr, null).size());

        CalendarAlarmSync.setEventEnabled(mContext, NextAlarmMenuActivity.loadTarget(mContext).event.id, false);
        CalendarAlarmSync.syncAll(mContext);

        assertEquals(1, Alarm.getAlarms(mCr, null).size());
        final NextAlarmMenuActivity.Target next = NextAlarmMenuActivity.loadTarget(mContext);
        assertEquals(second, next.event.begin);
        assertTrue(CHANGES.isEmpty());
    }

    /** Review finding 4: a regex that gives up on a title keeps the event's alarm. */
    @Test
    public void titleTheRegexGivesUpOnKeepsItsAlarm() {
        mProfile.titleRegex = "(.*a){15}x";
        mProfile.updateProfile(mCr);
        final long begin = inHours(3);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, begin, "aaaaaaaaaaaaaaax"));
        CalendarAlarmSync.syncAll(mContext);
        final long alarmId = events().get(0).alarmId;
        assertNotNull(Alarm.getAlarm(mCr, alarmId));

        final String runaway = "a".repeat(80);
        EVENTS.clear();
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, begin, runaway));
        CalendarAlarmSync.syncAll(mContext);

        assertEquals(1, events().size());
        assertNotNull(Alarm.getAlarm(mCr, alarmId));
        // A plain mismatch still removes the alarm.
        EVENTS.clear();
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, begin, "b"));
        CalendarAlarmSync.syncAll(mContext);
        assertTrue(Alarm.getAlarms(mCr, null).isEmpty());
    }

    /** Review finding 3: a Wi-Fi scan is planned shortly before an alarm with a Wi-Fi condition. */
    @Test
    public void wifiScanIsPlannedBeforeAlarmsWithAWifiCondition() {
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "Alarm: Dentist"));
        CalendarAlarmSync.syncAll(mContext);
        final long now = System.currentTimeMillis();
        assertEquals(-1, CalendarWifiPrescan.nextScanTime(mContext, now));

        mProfile.wifiCheck = true;
        mProfile.wifiNetworks = CalendarWifi.toJson(List.of(new CalendarWifi.Network("Home", "")));
        mProfile.updateProfile(mCr);
        final AlarmInstance instance = AlarmInstance.getInstances(mCr, null).get(0);
        assertEquals(instance.getAlarmTime().getTimeInMillis() - CalendarWifiPrescan.LEAD_MS,
            CalendarWifiPrescan.nextScanTime(mContext, now));
    }

    /** Review 2026-12-06: vibrate/flash-only lists need a fresh scan too; snoozes only for them. */
    @Test
    public void wifiScanIsPlannedForQuietListsAndNotForSnoozedRingConditions() {
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "Alarm: Dentist"));
        CalendarAlarmSync.syncAll(mContext);
        final long now = System.currentTimeMillis();
        mProfile.vibrateWifi = true;
        mProfile.vibrateWifiNetworks = CalendarWifi.toJson(List.of(new CalendarWifi.Network("Office", "")));
        mProfile.updateProfile(mCr);
        final AlarmInstance instance = AlarmInstance.getInstances(mCr, null).get(0);
        final long expected = instance.getAlarmTime().getTimeInMillis() - CalendarWifiPrescan.LEAD_MS;
        assertEquals(expected, CalendarWifiPrescan.nextScanTime(mContext, now));

        // Snoozed with only a ring condition: it rings again anywhere, no scan needed.
        mProfile.vibrateWifi = false;
        mProfile.wifiCheck = true;
        mProfile.wifiNetworks = CalendarWifi.toJson(List.of(new CalendarWifi.Network("Home", "")));
        mProfile.updateProfile(mCr);
        instance.mAlarmState = AlarmInstance.SNOOZE_STATE;
        instance.updateInstance(mCr);
        assertEquals(-1, CalendarWifiPrescan.nextScanTime(mContext, now));
    }

    @Test
    public void declinedEventsAreSkippedAndMaybeOnlyWhenAsked() {
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "Alarm: declined", 0,
            CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED));
        EVENTS.add(new FakeEvent(2, CALENDAR_ID, inHours(4), "Alarm: maybe", 0,
            CalendarContract.Attendees.ATTENDEE_STATUS_TENTATIVE));
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(1, events().size());
        assertEquals("Alarm: maybe", events().get(0).title);

        mProfile.skipTentative = true;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);
        assertTrue(events().isEmpty());
        assertTrue(Alarm.getAlarms(mCr, null).isEmpty());
    }

    @Test
    public void allDayEventsRingAtTheChosenTimeOnlyWhenSwitchedOn() {
        final Calendar day = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"));
        day.add(Calendar.DAY_OF_MONTH, 2);
        day.set(Calendar.HOUR_OF_DAY, 0);
        day.set(Calendar.MINUTE, 0);
        day.set(Calendar.SECOND, 0);
        day.set(Calendar.MILLISECOND, 0);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, day.getTimeInMillis(), "Alarm: holiday", 1,
            CalendarContract.Attendees.ATTENDEE_STATUS_NONE));

        CalendarAlarmSync.syncAll(mContext);
        assertTrue(events().isEmpty());

        mProfile.allDayMinutes = 8 * 60 + 30;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(1, events().size());
        final Calendar expected = Calendar.getInstance();
        expected.clear();
        expected.set(day.get(Calendar.YEAR), day.get(Calendar.MONTH), day.get(Calendar.DAY_OF_MONTH), 8, 30, 0);
        final AlarmInstance instance = AlarmInstance.getInstancesByAlarmId(mCr, events().get(0).alarmId).get(0);
        assertEquals(expected.getTimeInMillis(), instance.getAlarmTime().getTimeInMillis());
    }

    @Test
    public void calendarOfAnotherAccountRemovesAlarms() {
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "Alarm: Dentist"));
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(1, Alarm.getAlarms(mCr, null).size());

        // The account was removed and the calendar id now belongs to someone else.
        CALENDARS.put(CALENDAR_ID, "stranger@example.com");
        CalendarAlarmSync.syncAll(mContext);
        assertTrue(Alarm.getAlarms(mCr, null).isEmpty());
    }

    @Test
    public void lostPermissionKeepsScheduledAlarms() {
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "Alarm: Dentist"));
        CalendarAlarmSync.syncAll(mContext);
        EVENTS.clear();

        Shadows.shadowOf(mContext).denyPermissions(Manifest.permission.READ_CALENDAR);
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(1, Alarm.getAlarms(mCr, null).size());
    }

    @Test
    public void calendarAlarmsAreNotRepeatedWhenMissed() {
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "Alarm: Dentist"));
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(0, Alarm.getAlarm(mCr, events().get(0).alarmId).missedAlarmRepeatLimit);
    }

    @Test
    public void ignoreCaseMatchesAnyCase() {
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "ALARM: Dentist"));
        CalendarAlarmSync.syncAll(mContext);
        assertTrue(events().isEmpty());

        mProfile.ignoreCase = true;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(1, events().size());
    }

    @Test
    public void alarmTimeRoundsToTheMinuteButNeverIntoThePast() {
        final long minute = 60_000L;
        final long base = 1_000L * minute;
        assertEquals(base, CalendarAlarmSync.alarmTimeFor(base + 45_000, base - 1));
        assertEquals(base + minute, CalendarAlarmSync.alarmTimeFor(base + 45_000, base + 10_000));
        assertEquals(base, CalendarAlarmSync.alarmTimeFor(base, base - 5_000));
    }

    @Test
    public void profilesCanBeRestoredFromTheBackupFile() throws Exception {
        mProfile.calendarName = "Calendar 7";
        mProfile.ignoreCase = true;
        mProfile.allDayMinutes = 7 * 60;
        mProfile.updateProfile(mCr);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "alarm: Dentist"));
        final org.json.JSONArray backup = CalendarProfileRestore.exportProfiles(mCr);

        // Lost the profile, and the calendar got another id (for example on a new phone).
        CalendarAlarmSync.deleteProfile(mContext, mProfile.id);
        CALENDARS.clear();
        CALENDARS.put(42L, "someone@example.com");
        EVENTS.clear();
        EVENTS.add(new FakeEvent(1, 42, inHours(3), "alarm: Dentist"));
        // The fake names calendars "Calendar <id>", so keep the old name for id 42.
        backup.getJSONObject(0).put("calendar_name", "Calendar 42");

        CalendarProfileRestore.replaceAll(mContext, backup);
        final List<CalendarProfile> profiles = CalendarProfile.getProfiles(mCr);
        assertEquals(1, profiles.size());
        final CalendarProfile restored = profiles.get(0);
        assertEquals(42, restored.calendarId);
        assertEquals("^Alarm:", restored.titleRegex);
        assertTrue(restored.ignoreCase);
        assertEquals(7 * 60, restored.allDayMinutes);
        assertEquals(1, Alarm.getAlarms(mCr, null).size());

        // Restoring the same file again replaces instead of adding.
        CalendarProfileRestore.replaceAll(mContext, backup);
        assertEquals(1, CalendarProfile.getProfiles(mCr).size());
        assertEquals(1, Alarm.getAlarms(mCr, null).size());
    }

    @Test
    public void restoredProfileWithUnknownCalendarWaitsForOneToBeChosen() throws Exception {
        final org.json.JSONArray backup = CalendarProfileRestore.exportProfiles(mCr);
        CalendarProfileRestore.replaceAll(mContext, backup);
        assertEquals(-1, CalendarProfile.getProfiles(mCr).get(0).calendarId);
    }

    @Test
    public void backupWithoutProfilesKeepsTheExistingOnes() {
        CalendarProfileRestore.replaceAll(mContext, null);
        assertEquals(1, CalendarProfile.getProfiles(mCr).size());
    }

    @Test
    public void dismissedAlarmStaysDismissedAfterSwitchingTheProfileOffAndOn() {
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "Alarm: Dentist"));
        CalendarAlarmSync.syncAll(mContext);
        Alarm.deleteAlarm(mCr, events().get(0).alarmId);

        mProfile.enabled = false;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);
        mProfile.enabled = true;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);

        assertTrue(Alarm.getAlarms(mCr, null).isEmpty());
        assertEquals(CalendarAlarmEvent.ALARM_CONSUMED, events().get(0).alarmId);
    }

    @Test
    public void profileFollowsItsCalendarByNameWhenTheNumberPointsToAnother() {
        // For example a backup restored without calendar access: the number belongs to another
        // calendar of the same account on this phone.
        mProfile.calendarId = OTHER_CALENDAR_ID;
        mProfile.calendarName = "Calendar " + CALENDAR_ID;
        mProfile.updateProfile(mCr);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "Alarm: Dentist"));
        EVENTS.add(new FakeEvent(2, OTHER_CALENDAR_ID, inHours(4), "Alarm: Wrong calendar"));

        CalendarAlarmSync.syncAll(mContext);

        assertEquals(CALENDAR_ID, CalendarProfile.getProfile(mCr, mProfile.id).calendarId);
        assertEquals(1, events().size());
        assertEquals(1, events().get(0).eventId);
    }

    @Test
    public void resetRemovesAllProfilesAndEvents() {
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "Alarm: Dentist"));
        CalendarAlarmSync.syncAll(mContext);
        final long alarmId = events().get(0).alarmId;

        CalendarAlarmSync.deleteAllProfiles(mContext);
        Alarm.deleteAlarm(mCr, alarmId);

        assertTrue(CalendarProfile.getProfiles(mCr).isEmpty());
        assertTrue(CalendarAlarmEvent.getAllEvents(mCr).isEmpty());
        assertTrue(Alarm.getAlarms(mCr, null).isEmpty());
    }

    @Test
    public void lockScreenDetailsOptionIsSavedAndOnByDefault() {
        assertTrue(CalendarProfile.getProfile(mCr, mProfile.id).showDetailsLocked);
        mProfile.showDetailsLocked = false;
        mProfile.updateProfile(mCr);
        assertFalse(CalendarProfile.getProfile(mCr, mProfile.id).showDetailsLocked);
    }

    @Test
    public void restoreForgetsTheOtherPhonesCalendarCheckState() {
        final android.content.SharedPreferences prefs =
            com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences(mContext);
        prefs.edit().putLong(CalendarAlarmSync.KEY_LAST_CHECK, 1234L)
            .putBoolean("key_calendar_alarm_permission_notified", true)
            .putBoolean(CalendarAlarmStatus.KEY_CALENDAR_PERMISSION_ASKED, true).commit();
        final android.content.SharedPreferences.Editor editor = prefs.edit();
        CalendarAlarmStatus.clearDeviceState(editor);
        editor.commit();
        assertFalse(prefs.contains(CalendarAlarmSync.KEY_LAST_CHECK));
        assertFalse(prefs.contains("key_calendar_alarm_permission_notified"));
        assertFalse(prefs.contains(CalendarAlarmStatus.KEY_CALENDAR_PERMISSION_ASKED));
    }

    @Test
    public void restoreKeepsDismissedAndSwitchedOffAlarmsOff() throws Exception {
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "Alarm: Dentist"));
        EVENTS.add(new FakeEvent(2, CALENDAR_ID, inHours(4), "Alarm: Gym"));
        EVENTS.add(new FakeEvent(3, CALENDAR_ID, inHours(5), "Alarm: Train"));
        CalendarAlarmSync.syncAll(mContext);
        final List<CalendarAlarmEvent> before = events();
        Alarm.deleteAlarm(mCr, before.get(0).alarmId);
        CalendarAlarmSync.setEventEnabled(mContext, before.get(1).id, false);

        CalendarProfileRestore.replaceAll(mContext, CalendarProfileRestore.exportProfiles(mCr));

        final List<CalendarProfile> profiles = CalendarProfile.getProfiles(mCr);
        assertEquals(1, profiles.size());
        final List<CalendarAlarmEvent> after = CalendarAlarmEvent.getEventsForProfile(mCr, profiles.get(0).id);
        assertEquals(3, after.size());
        assertEquals(CalendarAlarmEvent.ALARM_CONSUMED, after.get(0).alarmId);
        assertFalse(after.get(1).userEnabled);
        assertTrue(after.get(2).alarmId >= 0);
        // Only the train still rings.
        assertEquals(1, Alarm.getAlarms(mCr, null).size());
    }

    @Test
    public void offsetIsOffByDefaultAndRingsTheChosenMinutesBefore() {
        final CalendarProfile fresh = CalendarProfile.getProfile(mCr, mProfile.id);
        assertFalse(fresh.offsetEnabled);
        assertEquals(CalendarProfile.DEFAULT_OFFSET_MINUTES, fresh.offsetMinutes);
        assertEquals(10, CalendarProfile.DEFAULT_OFFSET_MINUTES);

        final long begin = inHours(3);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, begin, "Alarm: Dentist"));
        CalendarAlarmSync.syncAll(mContext);
        final long alarmId = events().get(0).alarmId;
        assertEquals(begin, AlarmInstance.getInstancesByAlarmId(mCr, alarmId).get(0).getAlarmTime().getTimeInMillis());

        // Switching the offset on moves the alarm 10 minutes earlier.
        mProfile.offsetEnabled = true;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);
        List<AlarmInstance> instances = AlarmInstance.getInstancesByAlarmId(mCr, events().get(0).alarmId);
        assertEquals(1, instances.size());
        assertEquals(begin - TimeUnit.MINUTES.toMillis(10), instances.get(0).getAlarmTime().getTimeInMillis());

        // Other minutes are kept per profile.
        mProfile.offsetMinutes = 45;
        mProfile.updateProfile(mCr);
        assertEquals(45, CalendarProfile.getProfile(mCr, mProfile.id).offsetMinutes);
        CalendarAlarmSync.syncAll(mContext);
        instances = AlarmInstance.getInstancesByAlarmId(mCr, events().get(0).alarmId);
        assertEquals(begin - TimeUnit.MINUTES.toMillis(45), instances.get(0).getAlarmTime().getTimeInMillis());

        // Switching it off again rings at the start.
        mProfile.offsetEnabled = false;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);
        instances = AlarmInstance.getInstancesByAlarmId(mCr, events().get(0).alarmId);
        assertEquals(begin, instances.get(0).getAlarmTime().getTimeInMillis());
    }

    @Test
    public void offsetThatHasAlreadyPassedRingsAtTheNextMinute() {
        final CalendarProfile profile = new CalendarProfile();
        profile.offsetEnabled = true;
        profile.offsetMinutes = 30;
        final long minute = 60_000L;
        final long now = 1_000L * minute + 5_000;
        final long begin = 1_010L * minute;
        // The event starts in 10 minutes, so 30 minutes before is already gone.
        assertEquals(1_001L * minute, CalendarAlarmSync.ringTimeFor(profile, begin, now));
        // Far enough ahead, it rings 30 minutes before.
        assertEquals(1_070L * minute, CalendarAlarmSync.ringTimeFor(profile, 1_100L * minute, now));
        // Without an offset, at the start.
        profile.offsetEnabled = false;
        assertEquals(begin, CalendarAlarmSync.ringTimeFor(profile, begin, now));
        // Out of range minutes are clamped.
        assertEquals(CalendarProfile.MAX_OFFSET_MINUTES, CalendarProfile.clampOffsetMinutes(100_000));
        assertEquals(CalendarProfile.MIN_OFFSET_MINUTES, CalendarProfile.clampOffsetMinutes(0));
    }

    @Test
    public void escalationIsOffByDefaultAndRampsTheVolume() {
        assertFalse(CalendarProfile.getProfile(mCr, mProfile.id).escalation);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "Alarm: Dentist"));
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(0, Alarm.getAlarm(mCr, events().get(0).alarmId).crescendoDuration);

        mProfile.escalation = true;
        mProfile.updateProfile(mCr);
        assertTrue(CalendarProfile.getProfile(mCr, mProfile.id).escalation);
        CalendarAlarmSync.syncAll(mContext);
        final long alarmId = events().get(0).alarmId;
        assertEquals(CalendarAlarmSync.ESCALATION_SECONDS, Alarm.getAlarm(mCr, alarmId).crescendoDuration);
        // The scheduled instance, and so every snooze of it, gets the same ramp.
        assertEquals(CalendarAlarmSync.ESCALATION_SECONDS,
            AlarmInstance.getInstancesByAlarmId(mCr, alarmId).get(0).mCrescendoDuration);

        // A short maximum ring time gets a shorter ramp, so the alarm still reaches full strength.
        mProfile.autoSilenceDuration = 60;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(30, Alarm.getAlarm(mCr, events().get(0).alarmId).crescendoDuration);
        mProfile.autoSilenceDuration = 5 * 60;
        assertEquals(CalendarAlarmSync.ESCALATION_SECONDS, CalendarAlarmSync.escalationSecondsFor(mProfile));
        mProfile.autoSilenceDuration = 4;
        assertEquals(CalendarAlarmSync.MIN_ESCALATION_SECONDS, CalendarAlarmSync.escalationSecondsFor(mProfile));
    }

    @Test
    public void offsetAndEscalationAreRestoredFromTheBackup() throws Exception {
        mProfile.offsetEnabled = true;
        mProfile.offsetMinutes = 25;
        mProfile.escalation = true;
        mProfile.updateProfile(mCr);
        final org.json.JSONArray backup = CalendarProfileRestore.exportProfiles(mCr);

        CalendarAlarmSync.deleteProfile(mContext, mProfile.id);
        CalendarProfileRestore.replaceAll(mContext, backup);
        final CalendarProfile restored = CalendarProfile.getProfiles(mCr).get(0);
        assertTrue(restored.offsetEnabled);
        assertEquals(25, restored.offsetMinutes);
        assertTrue(restored.escalation);

        // A backup from before these settings existed restores them switched off.
        backup.getJSONObject(0).remove("offset_enabled");
        backup.getJSONObject(0).remove("offset_minutes");
        backup.getJSONObject(0).remove("escalation");
        CalendarProfileRestore.replaceAll(mContext, backup);
        final CalendarProfile old = CalendarProfile.getProfiles(mCr).get(0);
        assertFalse(old.offsetEnabled);
        assertEquals(CalendarProfile.DEFAULT_OFFSET_MINUTES, old.offsetMinutes);
        assertFalse(old.escalation);
    }

    @Test
    public void earlyAlarmAlsoRingsAtTheStartByDefault() {
        assertTrue(CalendarProfile.getProfile(mCr, mProfile.id).ringAtStart);
        final long begin = inHours(5);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, begin, "Alarm: Flight"));
        mProfile.offsetEnabled = true;
        mProfile.offsetMinutes = 2 * 60 + 15;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);

        CalendarAlarmEvent row = events().get(0);
        assertTrue(row.alarmId >= 0);
        assertTrue(row.startAlarmId >= 0);
        assertEquals(begin - TimeUnit.MINUTES.toMillis(135),
            AlarmInstance.getInstancesByAlarmId(mCr, row.alarmId).get(0).getAlarmTime().getTimeInMillis());
        assertEquals(begin,
            AlarmInstance.getInstancesByAlarmId(mCr, row.startAlarmId).get(0).getAlarmTime().getTimeInMillis());
        // Both belong to the event and stay out of the normal alarm list.
        assertEquals(row.id, CalendarAlarmEvent.getEventForAlarm(mCr, row.startAlarmId).id);
        assertTrue(Alarm.getUserAlarms(mCr).isEmpty());
        assertEquals(2, Alarm.getAlarms(mCr, null).size());

        // Dismissing the early alarm keeps the one at the start.
        Alarm.deleteAlarm(mCr, row.alarmId);
        CalendarAlarmSync.syncAll(mContext);
        row = events().get(0);
        assertEquals(CalendarAlarmEvent.ALARM_CONSUMED, row.alarmId);
        assertTrue(row.startAlarmId >= 0);
        assertFalse(row.isDismissed());
        assertEquals(1, Alarm.getAlarms(mCr, null).size());

        // Dismissing that one too leaves the event done.
        Alarm.deleteAlarm(mCr, row.startAlarmId);
        CalendarAlarmSync.syncAll(mContext);
        row = events().get(0);
        assertTrue(row.isDismissed());
        assertTrue(Alarm.getAlarms(mCr, null).isEmpty());
    }

    @Test
    public void ringAtStartCanBeSwitchedOff() {
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(5), "Alarm: Flight"));
        mProfile.offsetEnabled = true;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(2, Alarm.getAlarms(mCr, null).size());

        mProfile.ringAtStart = false;
        mProfile.updateProfile(mCr);
        assertFalse(CalendarProfile.getProfile(mCr, mProfile.id).ringAtStart);
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(1, Alarm.getAlarms(mCr, null).size());
        assertEquals(Alarm.INVALID_ID, events().get(0).startAlarmId);

        // Without an offset there is only ever one alarm.
        mProfile.ringAtStart = true;
        mProfile.offsetEnabled = false;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(1, Alarm.getAlarms(mCr, null).size());

        // Switching the profile off removes both alarms.
        mProfile.offsetEnabled = true;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(2, Alarm.getAlarms(mCr, null).size());
        mProfile.enabled = false;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);
        assertTrue(Alarm.getAlarms(mCr, null).isEmpty());
        CalendarAlarmSync.deleteProfile(mContext, mProfile.id);
        assertTrue(events().isEmpty());
    }

    /** Issue #5: up to 30 days before the event, read with a look-ahead that long. */
    @Test
    public void offsetGoesUpToThirtyDays() {
        assertEquals(30 * 24 * 60, CalendarProfile.MAX_OFFSET_MINUTES);
        assertEquals(30 * 24 * 60, CalendarProfile.clampOffsetMinutes(31 * 24 * 60));
        final long begin = inHours(10 * 24 + 5);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, begin, "Alarm: Trip"));
        mProfile.offsetEnabled = true;
        mProfile.offsetMinutes = 10 * 24 * 60;
        mProfile.lookaheadDays = 11;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(begin - TimeUnit.DAYS.toMillis(10), AlarmInstance.getInstancesByAlarmId(mCr,
            events().get(0).alarmId).get(0).getAlarmTime().getTimeInMillis());
    }

    @Test
    public void earlyDismissedStateAndRingAtStartAreRestored() throws Exception {
        mProfile.offsetEnabled = true;
        mProfile.ringAtStart = false;
        mProfile.updateProfile(mCr);
        org.json.JSONArray backup = CalendarProfileRestore.exportProfiles(mCr);
        CalendarAlarmSync.deleteProfile(mContext, mProfile.id);
        CalendarProfileRestore.replaceAll(mContext, backup);
        assertFalse(CalendarProfile.getProfiles(mCr).get(0).ringAtStart);

        // The early alarm was dismissed, the one at the start still waits.
        mProfile = CalendarProfile.getProfiles(mCr).get(0);
        mProfile.calendarId = CALENDAR_ID;
        mProfile.calendarName = "Calendar 7";
        mProfile.ringAtStart = true;
        mProfile.updateProfile(mCr);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(5), "Alarm: Flight"));
        CalendarAlarmSync.syncAll(mContext);
        Alarm.deleteAlarm(mCr, events().get(0).alarmId);
        backup = CalendarProfileRestore.exportProfiles(mCr);
        CalendarProfileRestore.replaceAll(mContext, backup);

        final CalendarAlarmEvent row = CalendarAlarmEvent.getEventsForProfile(mCr,
            CalendarProfile.getProfiles(mCr).get(0).id).get(0);
        assertEquals(CalendarAlarmEvent.ALARM_CONSUMED, row.alarmId);
        assertTrue(row.startAlarmId >= 0);
        assertEquals(1, Alarm.getAlarms(mCr, null).size());
    }

    @Test
    public void timeUntilTheEventIsShownInHoursAndMinutes() {
        final long now = 1_000_000_000L;
        assertEquals("10 min", CalendarEventText.formatTimeUntil(mContext, now + 10 * 60_000L, now));
        assertEquals("2 h 15 min", CalendarEventText.formatTimeUntil(mContext, now + 135 * 60_000L, now));
        assertEquals("12 h", CalendarEventText.formatTimeUntil(mContext, now + 12 * 3_600_000L, now));
        // A few seconds after ringing it still says 10 minutes.
        assertEquals("10 min", CalendarEventText.formatTimeUntil(mContext, now + 10 * 60_000L - 5_000, now));
        // The alarm at the start shows nothing.
        assertNull(CalendarEventText.formatTimeUntil(mContext, now + 30_000, now));
        assertNull(CalendarEventText.formatTimeUntil(mContext, now - 60_000, now));
    }

    @Test
    public void alarmAtTheStartIsKeptInTheLastMinuteBeforeTheEvent() {
        final CalendarProfile profile = new CalendarProfile();
        profile.offsetEnabled = true;
        profile.offsetMinutes = 10;
        final long minute = 60_000L;
        final long begin = 1_000L * minute;
        // Hours before: both alarms.
        assertArrayEquals(new boolean[]{true, true}, CalendarAlarmSync.planAlarms(profile, begin, begin - 300 * minute, false));
        // Between the early alarm and the start: the start alarm stays.
        assertTrue(CalendarAlarmSync.planAlarms(profile, begin, begin - 5 * minute, false)[1]);
        // 30 seconds before the start, a check must not drop the alarm at the start.
        assertArrayEquals(new boolean[]{false, true}, CalendarAlarmSync.planAlarms(profile, begin, begin - 30_000, false));
        // Switching the event on again after the early time only arms the start.
        assertArrayEquals(new boolean[]{false, true}, CalendarAlarmSync.planAlarms(profile, begin, begin - 5 * minute, true));
        // Before the early time, switching it on arms both.
        assertArrayEquals(new boolean[]{true, true}, CalendarAlarmSync.planAlarms(profile, begin, begin - 20 * minute, true));
        // Without the second ring, or without an offset, there is one alarm.
        profile.ringAtStart = false;
        assertArrayEquals(new boolean[]{true, false}, CalendarAlarmSync.planAlarms(profile, begin, begin - 30_000, false));
        profile.ringAtStart = true;
        profile.offsetEnabled = false;
        assertArrayEquals(new boolean[]{true, false}, CalendarAlarmSync.planAlarms(profile, begin, begin - 300 * minute, false));
    }

    @Test
    public void switchingAnEventOnAgainAfterTheEarlyTimeOnlyRingsAtTheStart() {
        final long begin = Calendar.getInstance().getTimeInMillis() + TimeUnit.MINUTES.toMillis(5);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, begin, "Alarm: Soon"));
        mProfile.offsetEnabled = true;
        mProfile.offsetMinutes = 10;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);
        final long rowId = events().get(0).id;
        CalendarAlarmSync.setEventEnabled(mContext, rowId, false);
        assertTrue(Alarm.getAlarms(mCr, null).isEmpty());
        CalendarAlarmSync.setEventEnabled(mContext, rowId, true);
        final CalendarAlarmEvent row = events().get(0);
        assertEquals(Alarm.INVALID_ID, row.alarmId);
        assertTrue(row.startAlarmId >= 0);
        assertEquals(1, Alarm.getAlarms(mCr, null).size());
    }

    @Test
    public void ringAtEndIsOffByDefaultAndAddsAnAlarmAtTheEnd() {
        final long begin = inHours(3);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, begin, "Alarm: Meeting"));
        assertFalse(CalendarProfile.getProfile(mCr, mProfile.id).ringAtEnd);
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(1, Alarm.getAlarms(mCr, null).size());
        assertEquals(Alarm.INVALID_ID, events().get(0).endAlarmId);
        assertEquals(begin + EVENT_LENGTH_MS, events().get(0).end);

        mProfile.ringAtEnd = true;
        mProfile.updateProfile(mCr);
        assertTrue(CalendarProfile.getProfile(mCr, mProfile.id).ringAtEnd);
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent row = events().get(0);
        assertTrue(row.alarmId >= 0);
        assertTrue(row.endAlarmId >= 0);
        assertEquals(2, Alarm.getAlarms(mCr, null).size());
        final List<AlarmInstance> atEnd = AlarmInstance.getInstancesByAlarmId(mCr, row.endAlarmId);
        assertEquals(1, atEnd.size());
        assertEquals(begin + EVENT_LENGTH_MS, atEnd.get(0).getAlarmTime().getTimeInMillis());
        // The alarm at the end belongs to the event and stays out of the normal alarm list.
        assertEquals(row.id, CalendarAlarmEvent.getEventForAlarm(mCr, row.endAlarmId).id);
        assertTrue(Alarm.getUserAlarms(mCr).isEmpty());

        // Dismissing the alarm at the start keeps the one at the end.
        Alarm.deleteAlarm(mCr, row.alarmId);
        CalendarAlarmSync.syncAll(mContext);
        assertFalse(events().get(0).isDismissed());
        assertEquals(1, Alarm.getAlarms(mCr, null).size());

        // Switching the option off removes it again.
        mProfile.ringAtEnd = false;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);
        assertTrue(Alarm.getAlarms(mCr, null).isEmpty());
        assertTrue(events().get(0).isDismissed());
    }

    @Test
    public void alarmAtTheEndStaysWhileTheEventIsRunning() {
        mProfile.ringAtEnd = true;
        mProfile.updateProfile(mCr);
        // The event has started: the calendar still lists it while it runs.
        final long begin = inHours(0) - TimeUnit.MINUTES.toMillis(10);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, begin, "Alarm: Meeting"));
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent row = events().get(0);
        assertTrue(Alarm.getAlarm(mCr, row.endAlarmId) != null);
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(1, events().size());
        assertEquals(row.endAlarmId, events().get(0).endAlarmId);

        // Switching the profile's option off removes the alarm at the end.
        mProfile.ringAtEnd = false;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);
        assertTrue(Alarm.getAlarms(mCr, null).isEmpty());
    }

    /** A running event moved twice showed three entries and kept old end alarms. */
    @Test
    public void movedRunningEventKeepsOnlyOneEntryAndOneAlarmAtTheEnd() {
        mProfile.ringAtEnd = true;
        mProfile.updateProfile(mCr);
        final long first = inHours(0) - TimeUnit.MINUTES.toMillis(10);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, first, "Alarm: Test"));
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent oldRow = events().get(0);
        assertTrue(oldRow.endAlarmId >= 0);

        // Moved by one minute, still running.
        EVENTS.clear();
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, first + TimeUnit.MINUTES.toMillis(1), "Alarm: Test"));
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(1, events().size());
        assertEquals(first + TimeUnit.MINUTES.toMillis(1), events().get(0).begin);
        // Only the new end alarm is left (the database may reuse the old number).
        assertEquals(1, Alarm.getAlarms(mCr, null).size());

        // Moved into the future.
        final long later = inHours(2);
        EVENTS.clear();
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, later, "Alarm: Test"));
        CalendarAlarmSync.syncAll(mContext);
        final List<CalendarAlarmEvent> rows = events();
        assertEquals(1, rows.size());
        assertEquals(later, rows.get(0).begin);
        // Only the moved event's alarms are left: one at the start and one at the end.
        assertEquals(2, Alarm.getAlarms(mCr, null).size());
    }

    /**
     * the alarm at the end was snoozed (the event extended to 11:40), then the
     * start was changed to 11:25 and the end to 11:35: the old entry with its snoozed alarm stayed.
     */
    @Test
    public void runningEventMovedWhileItsEndAlarmIsSnoozedKeepsOnlyTheNewEntry() {
        mProfile.ringAtEnd = true;
        mProfile.updateProfile(mCr);
        final long first = inHours(0) - TimeUnit.MINUTES.toMillis(10);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, first, "Alarm: Test"));
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent oldRow = events().get(0);
        final AlarmInstance end = AlarmInstance.getInstancesByAlarmId(mCr, oldRow.endAlarmId).get(0);
        end.mAlarmState = AlarmInstance.SNOOZE_STATE;
        end.updateInstance(mCr);

        EVENTS.clear();
        final long moved = first + TimeUnit.MINUTES.toMillis(5);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, moved, "Alarm: Test"));
        CalendarAlarmSync.syncAll(mContext);

        final List<CalendarAlarmEvent> rows = events();
        assertEquals(1, rows.size());
        assertEquals(moved, rows.get(0).begin);
        // Only the moved event's alarm at the end is left, not the snoozed one of the old time.
        assertEquals(1, Alarm.getAlarms(mCr, null).size());
        assertEquals(rows.get(0).endAlarmId, Alarm.getAlarms(mCr, null).get(0).id);
        for (AlarmInstance instance : AlarmInstance.getInstances(mCr, null)) {
            assertTrue(instance.mAlarmState != AlarmInstance.SNOOZE_STATE);
        }
    }

    @Test
    public void ringingAlarmOfAMovedEventIsLeftUntilDismissed() {
        mProfile.ringAtEnd = true;
        mProfile.updateProfile(mCr);
        final long first = inHours(0) - TimeUnit.MINUTES.toMillis(10);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, first, "Alarm: Test"));
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent oldRow = events().get(0);
        final AlarmInstance end = AlarmInstance.getInstancesByAlarmId(mCr, oldRow.endAlarmId).get(0);
        end.mAlarmState = AlarmInstance.FIRED_STATE;
        end.updateInstance(mCr);

        EVENTS.clear();
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, first + TimeUnit.MINUTES.toMillis(5), "Alarm: Test"));
        CalendarAlarmSync.syncAll(mContext);
        assertNotNull(Alarm.getAlarm(mCr, oldRow.endAlarmId));
    }

    @Test
    public void deletedRunningEventLosesItsAlarmAtTheEnd() {
        mProfile.ringAtEnd = true;
        mProfile.updateProfile(mCr);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(0) - TimeUnit.MINUTES.toMillis(10), "Alarm: Test"));
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(1, events().size());

        EVENTS.clear();
        CalendarAlarmSync.syncAll(mContext);
        assertTrue(events().isEmpty());
        assertTrue(Alarm.getAlarms(mCr, null).isEmpty());
    }

    @Test
    public void ringAtEndAndItsDismissedStateAreRestored() throws Exception {
        mProfile.ringAtEnd = true;
        mProfile.updateProfile(mCr);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(5), "Alarm: Flight"));
        CalendarAlarmSync.syncAll(mContext);
        // The alarm at the end was dismissed early, the one at the start still waits.
        Alarm.deleteAlarm(mCr, events().get(0).endAlarmId);
        final org.json.JSONArray backup = CalendarProfileRestore.exportProfiles(mCr);
        CalendarProfileRestore.replaceAll(mContext, backup);

        final CalendarProfile restored = CalendarProfile.getProfiles(mCr).get(0);
        assertTrue(restored.ringAtEnd);
        restored.calendarId = CALENDAR_ID;
        restored.calendarName = "Calendar 7";
        restored.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent row = CalendarAlarmEvent.getEventsForProfile(mCr, restored.id).get(0);
        assertTrue(row.alarmId >= 0);
        assertEquals(CalendarAlarmEvent.ALARM_CONSUMED, row.endAlarmId);
        assertEquals(1, Alarm.getAlarms(mCr, null).size());
    }

    @Test
    public void runningEventWhoseStartAlreadyRangStillRingsAtItsEnd() {
        mProfile.ringAtEnd = true;
        mProfile.updateProfile(mCr);
        final long begin = System.currentTimeMillis() - TimeUnit.MINUTES.toMillis(10);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, begin, "Alarm: Workshop"));
        CalendarAlarmSync.syncAll(mContext);

        // No alarm for the start that has passed, one for the end that is still to come.
        final CalendarAlarmEvent row = events().get(0);
        assertTrue(row.alarmId < 0);
        assertTrue(row.endAlarmId >= 0);
        assertEquals(1, Alarm.getAlarms(mCr, null).size());
        assertEquals(CalendarAlarmSync.alarmTimeFor(begin + EVENT_LENGTH_MS, System.currentTimeMillis()),
            AlarmInstance.getInstancesByAlarmId(mCr, row.endAlarmId).get(0).getAlarmTime().getTimeInMillis());

        // It is listed until it ends.
        final long now = System.currentTimeMillis();
        assertTrue(row.isUpcoming(now));
        assertTrue(row.isRunningWithEndAlarm(now));

        // A running event without the option gets no alarm.
        mProfile.ringAtEnd = false;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);
        assertTrue(Alarm.getAlarms(mCr, null).isEmpty());
    }

    @Test
    public void outlookEventsAreNeverExtended() {
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.WRITE_CALENDAR);
        CALENDARS.put(CALENDAR_ID, "someone@example.com");
        CALENDAR_TYPES.put(CALENDAR_ID, "com.microsoft.office.outlook.USER_ACCOUNT");
        mProfile.ringAtEnd = true;
        mProfile.extendOnSnooze = true;
        mProfile.updateProfile(mCr);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "Alarm: Meeting"));
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent row = events().get(0);
        assertFalse(CalendarEventExtender.extendsEvents(mContext, mProfile));
        assertEquals(CalendarEventExtender.Result.NOT_APPLICABLE,
            CalendarEventExtender.extend(mContext, row.endAlarmId, row.end + TimeUnit.MINUTES.toMillis(5)));
        assertTrue(CHANGES.isEmpty());

        assertTrue(DeviceCalendars.isOutlookAccountType("com.android.exchange"));
        assertTrue(DeviceCalendars.isOutlookAccountType("com.google.android.gm.exchange"));
        assertFalse(DeviceCalendars.isOutlookAccountType("com.google"));
        assertFalse(DeviceCalendars.isOutlookAccountType(null));
        // A Google calendar still extends.
        CALENDAR_TYPES.put(CALENDAR_ID, "com.google");
        assertTrue(CalendarEventExtender.extendsEvents(mContext, mProfile));
    }

    @Test
    public void snoozingTheEndAlarmExtendsTheEventOnlyWhenAsked() {
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.WRITE_CALENDAR);
        mProfile.ringAtEnd = true;
        mProfile.updateProfile(mCr);
        assertFalse(CalendarProfile.getProfile(mCr, mProfile.id).extendOnSnooze);
        final long begin = inHours(3);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, begin, "Alarm: Meeting"));
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent row = events().get(0);
        final long newEnd = row.end + TimeUnit.MINUTES.toMillis(5);

        // Off by default; and the alarm at the start never extends the event.
        assertEquals(CalendarEventExtender.Result.NOT_APPLICABLE,
            CalendarEventExtender.extend(mContext, row.endAlarmId, newEnd));
        mProfile.extendOnSnooze = true;
        mProfile.updateProfile(mCr);
        assertTrue(CalendarProfile.getProfile(mCr, mProfile.id).extendOnSnooze);
        assertEquals(CalendarEventExtender.Result.NOT_APPLICABLE,
            CalendarEventExtender.extend(mContext, row.alarmId, newEnd));
        assertTrue(CHANGES.isEmpty());

        // The event stores a length instead of an end (some calendar apps do that); the
        // calendar refuses an end next to a length, so the length is cleared.
        WITH_DURATION.add(1L);
        assertEquals(CalendarEventExtender.Result.EXTENDED,
            CalendarEventExtender.extend(mContext, row.endAlarmId, newEnd));
        assertEquals(1, CHANGES.size());
        assertTrue(CHANGES.get(0), CHANGES.get(0).contains("/events/1 ") && CHANGES.get(0).contains("dtend=" + newEnd));
        assertEquals(Long.valueOf(newEnd), DTENDS.get(1L));
        assertEquals(newEnd, events().get(0).end);
        // The calendar's account is synced right away, so the change reaches Google quickly.
        final android.accounts.Account account = new android.accounts.Account("someone@example.com", "com.google");
        assertTrue(org.robolectric.shadows.ShadowContentResolver.getStatus(account, CalendarContract.AUTHORITY)
            .syncRequests > 0);
    }

    @Test
    public void snoozingTheEndAlarmOfARepeatingEventOnlyChangesThatOccurrence() {
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.WRITE_CALENDAR);
        mProfile.ringAtEnd = true;
        mProfile.extendOnSnooze = true;
        mProfile.updateProfile(mCr);
        RECURRING.add(1L);
        final long begin = inHours(3);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, begin, "Alarm: Standup"));
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent row = events().get(0);
        final long newEnd = row.end + TimeUnit.MINUTES.toMillis(5);

        assertEquals(CalendarEventExtender.Result.EXTENDED,
            CalendarEventExtender.extend(mContext, row.endAlarmId, newEnd));
        assertEquals(2, CHANGES.size());
        assertTrue(CHANGES.get(0), CHANGES.get(0).contains("exception/1")
            && CHANGES.get(0).contains("originalInstanceTime=" + begin));
        // The new occurrence got the old length; its end is then set again.
        assertTrue(CHANGES.get(1), CHANGES.get(1).contains("/events/" + EXCEPTION_ID + " ")
            && CHANGES.get(1).contains("dtend=" + newEnd));
        assertEquals(Long.valueOf(newEnd), DTENDS.get(EXCEPTION_ID));
        // The snoozed alarm now belongs to the changed occurrence.
        final CalendarAlarmEvent changed = events().get(0);
        assertEquals(EXCEPTION_ID, changed.eventId);
        assertEquals(row.endAlarmId, changed.endAlarmId);
    }

    /** Snoozing the alarm at the start past the start moves only the start, and nothing rings twice. */
    @Test
    public void snoozingTheStartAlarmMovesTheStartAndKeepsOneAlarm() throws Exception {
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.WRITE_CALENDAR);
        mProfile.moveStartOnSnooze = true;
        mProfile.updateProfile(mCr);
        final long now = System.currentTimeMillis();
        // Starts in two minutes; its alarm rings and is snoozed for ten, past the start.
        final long begin = now + TimeUnit.MINUTES.toMillis(2);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, begin, "Alarm: Meeting"));
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent row = events().get(0);
        final long end = row.end;
        final AlarmInstance start = AlarmInstance.getInstancesByAlarmId(mCr, row.alarmId).get(0);
        start.mAlarmState = AlarmInstance.FIRED_STATE;
        start.updateInstance(mCr);
        com.best.deskclock.alarms.AlarmStateManager.setSnoozeState(mContext, start, false, 10);
        CalendarAlarmSync.EXECUTOR.submit(() -> { }).get(10, TimeUnit.SECONDS);

        final AlarmInstance snoozed = AlarmInstance.getInstancesByAlarmId(mCr, row.alarmId).get(0);
        assertEquals(AlarmInstance.SNOOZE_STATE, snoozed.mAlarmState);
        final long newStart = snoozed.getAlarmTime().getTimeInMillis();
        assertTrue(CHANGES.toString(), CHANGES.toString().contains("dtstart=" + newStart));
        assertEquals(Long.valueOf(newStart), DTSTARTS.get(1L));
        // Only the start moved; the end stays.
        assertEquals(Long.valueOf(end), DTENDS.get(1L));
        List<CalendarAlarmEvent> rows = events();
        assertEquals(1, rows.size());
        assertEquals(newStart, rows.get(0).begin);
        assertEquals(end, rows.get(0).end);
        assertEquals(CalendarAlarmEvent.buildKey(1, newStart), rows.get(0).eventKey);
        assertEquals(row.alarmId, rows.get(0).alarmId);

        // The calendar still lists the old start for a while: no second alarm, the snooze stays.
        CalendarAlarmSync.syncAll(mContext);
        rows = events();
        assertEquals(rows.toString(), 1, rows.size());
        assertEquals(newStart, rows.get(0).begin);
        assertEquals(1, Alarm.getAlarms(mCr, null).size());
        assertEquals(AlarmInstance.SNOOZE_STATE,
            AlarmInstance.getInstancesByAlarmId(mCr, row.alarmId).get(0).mAlarmState);

        // Then the calendar shows the new start: still the one row and the one snoozed alarm.
        EVENTS.clear();
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, newStart, "Alarm: Meeting"));
        ENDS.put(1L, end);
        CalendarAlarmSync.syncAll(mContext);
        rows = events();
        assertEquals(rows.toString(), 1, rows.size());
        assertEquals(row.alarmId, rows.get(0).alarmId);
        assertEquals(1, Alarm.getAlarms(mCr, null).size());
        assertEquals(AlarmInstance.SNOOZE_STATE,
            AlarmInstance.getInstancesByAlarmId(mCr, row.alarmId).get(0).mAlarmState);
    }

    /** Off by default, and never someone else's invitation. */
    @Test
    public void startIsOnlyMovedWhenAskedAndForOwnEvents() {
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.WRITE_CALENDAR);
        final long now = System.currentTimeMillis();
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, now + 120_000, "Alarm: Meeting"));
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent row = events().get(0);
        final long later = now + TimeUnit.MINUTES.toMillis(10);
        assertEquals(CalendarEventStartMover.Result.NOT_APPLICABLE,
            CalendarEventStartMover.move(mContext, row.alarmId, later));
        mProfile.moveStartOnSnooze = true;
        mProfile.updateProfile(mCr);
        NOT_ORGANIZED.add(1L);
        assertEquals(CalendarEventStartMover.Result.NOT_OWN,
            CalendarEventStartMover.move(mContext, row.alarmId, later));
        // A snooze that still ends before the start moves nothing.
        NOT_ORGANIZED.clear();
        assertEquals(CalendarEventStartMover.Result.NOT_APPLICABLE,
            CalendarEventStartMover.move(mContext, row.alarmId, row.begin - 1));
        assertTrue(CHANGES.toString(), CHANGES.isEmpty());
    }

    @Test
    public void newStartPastTheEndMovesTheEndAndKeepsTheLength() {
        final long hour = TimeUnit.HOURS.toMillis(1);
        assertNull(CalendarEventStartMover.newTimes(1000, 1000 + hour, 1000));
        org.junit.Assert.assertArrayEquals(new long[]{1000 + 600_000, 1000 + hour},
            CalendarEventStartMover.newTimes(1000, 1000 + hour, 1000 + 600_000));
        // Past the end: the event keeps its length from the new start.
        org.junit.Assert.assertArrayEquals(new long[]{1000 + 2 * hour, 1000 + 3 * hour},
            CalendarEventStartMover.newTimes(1000, 1000 + hour, 1000 + 2 * hour));
    }

    /** A snooze past midnight moves the event into the next day, not to the same day's morning. */
    @Test
    public void snoozePastMidnightMovesTheEventIntoTheNextDay() {
        final java.util.Calendar ring = java.util.Calendar.getInstance();
        ring.set(2026, java.util.Calendar.DECEMBER, 31, 23, 50, 0);
        ring.set(java.util.Calendar.MILLISECOND, 0);
        final long begin = ring.getTimeInMillis();
        final long end = begin + TimeUnit.MINUTES.toMillis(5);
        // The snooze as AlarmStateManager does it: minutes added, the date stored with the time.
        ring.add(java.util.Calendar.MINUTE, 10);
        final AlarmInstance snoozed = new AlarmInstance(ring);
        final long newRing = snoozed.getAlarmTime().getTimeInMillis();

        final long[] times = CalendarEventStartMover.newTimes(begin, end, newRing);
        final java.util.Calendar start = java.util.Calendar.getInstance();
        start.setTimeInMillis(times[0]);
        assertEquals(2027, start.get(java.util.Calendar.YEAR));
        assertEquals(java.util.Calendar.JANUARY, start.get(java.util.Calendar.MONTH));
        assertEquals(1, start.get(java.util.Calendar.DAY_OF_MONTH));
        assertEquals(0, start.get(java.util.Calendar.HOUR_OF_DAY));
        assertEquals(0, start.get(java.util.Calendar.MINUTE));
        // Past the old end: it keeps its 5 minutes, until 00:05 on the new day.
        assertEquals(times[0] + TimeUnit.MINUTES.toMillis(5), times[1]);
    }

    /**
     * Snoozed twice, the start passes the end, and the calendar still lists the first start: one
     * row, one snoozed alarm, and the alarm at the end follows the moved end.
     */
    @Test
    public void snoozedTwicePastTheEndKeepsOneRowAndMovesTheEndAlarm() throws Exception {
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.WRITE_CALENDAR);
        mProfile.moveStartOnSnooze = true;
        mProfile.ringAtEnd = true;
        mProfile.updateProfile(mCr);
        final long now = System.currentTimeMillis();
        final long begin = now + TimeUnit.MINUTES.toMillis(2);
        // A short event: 6 minutes.
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, begin, "Alarm: Meeting"));
        ENDS.put(1L, begin + TimeUnit.MINUTES.toMillis(6));
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent row = events().get(0);
        for (int i = 0; i < 2; i++) {
            final AlarmInstance start = AlarmInstance.getInstancesByAlarmId(mCr, row.alarmId).get(0);
            start.mAlarmState = AlarmInstance.FIRED_STATE;
            start.updateInstance(mCr);
            com.best.deskclock.alarms.AlarmStateManager.setSnoozeState(mContext, start, false, 10);
            CalendarAlarmSync.EXECUTOR.submit(() -> { }).get(10, TimeUnit.SECONDS);
        }
        final long newStart = AlarmInstance.getInstancesByAlarmId(mCr, row.alarmId).get(0)
            .getAlarmTime().getTimeInMillis();
        // The calendar still lists the first start.
        CalendarAlarmSync.syncAll(mContext);
        final List<CalendarAlarmEvent> rows = events();
        assertEquals(rows.toString(), 1, rows.size());
        final CalendarAlarmEvent moved = rows.get(0);
        assertEquals(newStart, moved.begin);
        // Past the end: the event kept its 6 minutes, and its end alarm moved along.
        assertEquals(newStart + TimeUnit.MINUTES.toMillis(6), moved.end);
        assertEquals(row.alarmId, moved.alarmId);
        assertEquals(AlarmInstance.SNOOZE_STATE,
            AlarmInstance.getInstancesByAlarmId(mCr, row.alarmId).get(0).mAlarmState);
        final List<AlarmInstance> endAlarm = AlarmInstance.getInstancesByAlarmId(mCr, moved.endAlarmId);
        assertEquals(1, endAlarm.size());
        assertEquals(moved.end, endAlarm.get(0).getAlarmTime().getTimeInMillis());
        // Two alarms in all: the snoozed start, and the end.
        assertEquals(2, Alarm.getAlarms(mCr, null).size());
    }

    @Test
    public void refusedChangeIsReportedAndKeepsTheEnd() {
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.WRITE_CALENDAR);
        mProfile.ringAtEnd = true;
        mProfile.extendOnSnooze = true;
        mProfile.updateProfile(mCr);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "Alarm: Meeting"));
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent row = events().get(0);
        REFUSED.add(1L);
        assertEquals(CalendarEventExtender.Result.FAILED,
            CalendarEventExtender.extend(mContext, row.endAlarmId, row.end + 60_000));
        assertEquals(row.end, events().get(0).end);
    }

    /**
     * the event got the new end, but calendar apps kept showing the old one
     * until a Google refresh. Android only rebuilds an event's occurrences when the start is part
     * of the change, so the unchanged start goes along with the new end.
     */
    @Test
    public void extendingSendsTheStartAlongSoCalendarAppsShowTheNewEnd() {
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.WRITE_CALENDAR);
        mProfile.ringAtEnd = true;
        mProfile.extendOnSnooze = true;
        mProfile.updateProfile(mCr);
        final long begin = inHours(3);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, begin, "Alarm: Meeting"));
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent row = events().get(0);
        final long newEnd = row.end + TimeUnit.MINUTES.toMillis(5);
        assertEquals(CalendarEventExtender.Result.EXTENDED,
            CalendarEventExtender.extend(mContext, row.endAlarmId, newEnd));
        final String change = CHANGES.get(CHANGES.size() - 1);
        assertTrue(change, change.contains("dtstart=" + begin) && change.contains("dtend=" + newEnd));
    }

    /**
     * after the snooze the event left the profile's list, because the calendar
     * still said it had ended. While its alarm at the end is snoozed, the list keeps the new end.
     */
    @Test
    public void extendedEventStaysListedWhileTheCalendarLagsBehind() {
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.WRITE_CALENDAR);
        mProfile.ringAtEnd = true;
        mProfile.extendOnSnooze = true;
        mProfile.updateProfile(mCr);
        final long now = System.currentTimeMillis();
        final long begin = now - TimeUnit.MINUTES.toMillis(30);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, begin, "Alarm: Meeting"));
        ENDS.put(1L, now + TimeUnit.MINUTES.toMillis(2));
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent row = events().get(0);
        final AlarmInstance end = AlarmInstance.getInstancesByAlarmId(mCr, row.endAlarmId).get(0);
        end.mAlarmState = AlarmInstance.SNOOZE_STATE;
        end.updateInstance(mCr);
        final long newEnd = now + TimeUnit.MINUTES.toMillis(10);
        assertEquals(CalendarEventExtender.Result.EXTENDED,
            CalendarEventExtender.extend(mContext, row.endAlarmId, newEnd));

        // The calendar still lists the old end.
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(1, events().size());
        assertEquals(newEnd, events().get(0).end);
        assertTrue(events().get(0).isUpcoming(System.currentTimeMillis()));
        assertNotNull(Alarm.getAlarm(mCr, row.endAlarmId));

        // The calendar says it has ended (its old end passed): still listed, alarm kept.
        ENDS.put(1L, now - TimeUnit.MINUTES.toMillis(1));
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(1, events().size());
        assertEquals(newEnd, events().get(0).end);
        assertEquals(AlarmInstance.SNOOZE_STATE,
            AlarmInstance.getInstancesByAlarmId(mCr, row.endAlarmId).get(0).mAlarmState);

        // The calendar caught up.
        ENDS.put(1L, newEnd);
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(newEnd, events().get(0).end);
    }

    /** Without an extension, a snoozed alarm at the end still follows the calendar's end. */
    @Test
    public void snoozedEndAlarmWithoutExtensionFollowsTheCalendar() {
        mProfile.ringAtEnd = true;
        mProfile.updateProfile(mCr);
        final long now = System.currentTimeMillis();
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, now - TimeUnit.MINUTES.toMillis(30), "Alarm: Meeting"));
        ENDS.put(1L, now + TimeUnit.MINUTES.toMillis(20));
        CalendarAlarmSync.syncAll(mContext);
        ENDS.put(1L, now + TimeUnit.MINUTES.toMillis(25));
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(now + TimeUnit.MINUTES.toMillis(25), events().get(0).end);
    }

    /** An alarm at the end that stops after its maximum ring time leaves the event. */
    @Test
    public void timeoutOfTheEndAlarmDoesNotExtendTheEvent() throws Exception {
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.WRITE_CALENDAR);
        mProfile.ringAtEnd = true;
        mProfile.extendOnSnooze = true;
        mProfile.autoSilenceDuration = 60;
        mProfile.updateProfile(mCr);
        final long now = System.currentTimeMillis();
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, now - TimeUnit.MINUTES.toMillis(30), "Alarm: Meeting"));
        ENDS.put(1L, now + TimeUnit.MINUTES.toMillis(2));
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent row = events().get(0);
        final AlarmInstance end = AlarmInstance.getInstancesByAlarmId(mCr, row.endAlarmId).get(0);
        end.mAlarmState = AlarmInstance.FIRED_STATE;
        end.updateInstance(mCr);
        com.best.deskclock.alarms.AlarmStateManager.setMissedState(mContext, end);
        CalendarAlarmSync.EXECUTOR.submit(() -> { }).get(10, TimeUnit.SECONDS);
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertTrue(CHANGES.toString(), CHANGES.isEmpty());
        for (CalendarAlarmLog.Entry entry : CalendarAlarmLog.getEntries(mContext, mProfile.id)) {
            assertTrue(entry.type, !entry.type.contains("EXTENDED"));
        }
    }

    private CalendarProfile secondProfile(String name, String regex) {
        final CalendarProfile other = new CalendarProfile();
        other.name = name;
        other.calendarId = CALENDAR_ID;
        other.calendarName = "Work";
        other.accountName = "someone@example.com";
        other.titleRegex = regex;
        other.vibrateOnly = true;
        other.snoozeDuration = 7;
        other.addProfile(mCr);
        return other;
    }

    /** The profile higher in the list rings; dragging another one up makes that one ring. */
    @Test
    public void profileOrderDecidesWhichProfileRings() {
        final CalendarProfile important = secondProfile("Important", "Important");
        final long start = System.currentTimeMillis() + TimeUnit.HOURS.toMillis(3);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, start, "Alarm: Important Meeting"));
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(1, events().size());
        assertTrue(CalendarAlarmEvent.getEventsForProfile(mCr, important.id).isEmpty());
        // The new profile shows the event as ringing with the first one.
        final List<CalendarProfileEventsActivity.OtherProfileEvent> shown =
            CalendarProfileEventsActivity.eventsOfOtherProfiles(mContext,
                CalendarProfile.getProfile(mCr, important.id), new java.util.HashSet<>(), System.currentTimeMillis());
        assertEquals(1, shown.size());
        assertEquals("Work", shown.get(0).profileName());

        CalendarProfile.saveOrder(mCr, java.util.Arrays.asList(important.id, mProfile.id));
        assertEquals(important.id, CalendarProfile.getProfiles(mCr).get(0).id);
        CalendarAlarmSync.syncAll(mContext);
        assertTrue(events().isEmpty());
        final List<CalendarAlarmEvent> rows = CalendarAlarmEvent.getEventsForProfile(mCr, important.id);
        assertEquals(1, rows.size());
        assertTrue(com.best.deskclock.provider.Alarm.getAlarm(mCr, rows.get(0).alarmId) != null);

        // Editing a profile later doesn't put its old place back, and a new one goes last.
        mProfile.name = "Work 2";
        mProfile.updateProfile(mCr);
        assertEquals(important.id, CalendarProfile.getProfiles(mCr).get(0).id);
        final CalendarProfile third = secondProfile("Third", "nothing");
        final List<CalendarProfile> order = CalendarProfile.getProfiles(mCr);
        assertEquals(third.id, order.get(order.size() - 1).id);
    }

    /** Its own profile's Wi-Fi keeps the alarm quiet: the next matching profile rings instead. */
    @Test
    public void nextMatchingProfileRingsWhenWifiKeepsTheFirstOneQuiet() {
        final CalendarProfile important = secondProfile("Important", "Important");
        final long start = System.currentTimeMillis() + TimeUnit.HOURS.toMillis(3);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, start, "Alarm: Important Meeting"));
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent row = events().get(0);
        final AlarmInstance instance = AlarmInstance.getInstancesByAlarmId(mCr, row.alarmId).get(0);

        final CalendarProfile instead = CalendarAlarmFallback.takeOver(mContext, instance);
        assertNotNull(instead);
        assertEquals(important.id, instead.id);
        assertEquals(7, AlarmInstance.getInstance(mCr, instance.mId).mSnoozeDuration);
        assertEquals(important.id, CalendarAlarmRules.getProfileForAlarm(mCr, row.alarmId).id);

        // A profile switched off, or one that doesn't match, never takes over.
        important.enabled = false;
        important.updateProfile(mCr);
        assertTrue(CalendarAlarmFallback.find(mContext, row) == null);
    }

    /** Review 2026-12-01: without calendar permission the title decides, as documented. */
    @Test
    public void standInRingsByTitleWithoutCalendarPermission() {
        final CalendarProfile important = secondProfile("Important", "Important");
        final long start = System.currentTimeMillis() + TimeUnit.HOURS.toMillis(3);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, start, "Alarm: Important Meeting"));
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent row = events().get(0);
        org.robolectric.Shadows.shadowOf((android.app.Application) mContext.getApplicationContext())
            .denyPermissions(android.Manifest.permission.READ_CALENDAR);
        final CalendarProfile instead = CalendarAlarmFallback.find(mContext, row);
        assertNotNull(instead);
        assertEquals(important.id, instead.id);
        // On the main thread only the title is compared, without reading the calendar.
        assertEquals(important.id, CalendarAlarmFallback.find(mContext, row, false).id);
    }

    /**
     * Review 2026-11-30: a profile that rings in place of another one follows its own options. A
     * profile that skips declined events never rang for one of them, until it rang as the stand-in.
     */
    @Test
    public void standInProfileSkipsADeclinedEventLikeItsOwn() {
        final CalendarProfile important = secondProfile("Important", "Important");
        important.skipDeclined = true;
        important.updateProfile(mCr);
        // This profile doesn't skip declined events.
        mProfile.skipDeclined = false;
        mProfile.updateProfile(mCr);
        final long start = System.currentTimeMillis() + TimeUnit.HOURS.toMillis(3);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, start, "Alarm: Important Meeting", 0,
            CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED));
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent row = events().get(0);
        assertNull(CalendarAlarmFallback.find(mContext, row));
        final AlarmInstance instance = AlarmInstance.getInstancesByAlarmId(mCr, row.alarmId).get(0);
        assertNull(CalendarAlarmFallback.takeOver(mContext, instance));

        // Accepted: the stand-in rings.
        EVENTS.clear();
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, start, "Alarm: Important Meeting", 0,
            CalendarContract.Attendees.ATTENDEE_STATUS_ACCEPTED));
        assertEquals(important.id, CalendarAlarmFallback.find(mContext, row).id);
    }

    /** A stand-in that ignores all-day events doesn't ring for one either. */
    @Test
    public void standInProfileThatIgnoresAllDayEventsDoesntRingForOne() {
        mProfile.allDayMinutes = 8 * 60;
        mProfile.updateProfile(mCr);
        final CalendarProfile important = secondProfile("Important", "Important");
        assertEquals(CalendarProfile.ALL_DAY_IGNORED, important.allDayMinutes);
        final java.util.Calendar day = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"));
        day.add(java.util.Calendar.DAY_OF_YEAR, 2);
        day.set(java.util.Calendar.HOUR_OF_DAY, 0);
        day.set(java.util.Calendar.MINUTE, 0);
        day.set(java.util.Calendar.SECOND, 0);
        day.set(java.util.Calendar.MILLISECOND, 0);
        addAllDayEvent(1, CALENDAR_ID, day.getTimeInMillis(), "Alarm: Important day");
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent row = events().get(0);
        assertNull(CalendarAlarmFallback.find(mContext, row));

        // Ringing for all-day events at the same time of day: it may stand in.
        important.allDayMinutes = 8 * 60;
        important.updateProfile(mCr);
        assertEquals(important.id, CalendarAlarmFallback.find(mContext, row).id);
    }

    /**
     * Whether a snooze extends the event follows the profile the alarm rings with, as the
     * notification and the snooze lengths already did.
     */
    @Test
    public void extendingFollowsTheProfileTheAlarmRingsWith() throws Exception {
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.WRITE_CALENDAR);
        mProfile.ringAtEnd = true;
        mProfile.extendOnSnooze = false;
        mProfile.updateProfile(mCr);
        final CalendarProfile important = secondProfile("Important", "Important");
        important.ringAtEnd = true;
        important.extendOnSnooze = true;
        important.updateProfile(mCr);
        final long now = System.currentTimeMillis();
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, now - TimeUnit.MINUTES.toMillis(30), "Alarm: Important Meeting"));
        ENDS.put(1L, now + TimeUnit.MINUTES.toMillis(2));
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent row = events().get(0);
        final AlarmInstance end = AlarmInstance.getInstancesByAlarmId(mCr, row.endAlarmId).get(0);
        // Its own profile stayed quiet because of Wi-Fi: it rings with the next one.
        assertNotNull(CalendarAlarmFallback.takeOver(mContext, end));
        final long newEnd = now + TimeUnit.MINUTES.toMillis(12);
        assertEquals(CalendarEventExtender.Result.EXTENDED, CalendarEventExtender.extend(mContext, row.endAlarmId, newEnd));
        assertEquals(1, CHANGES.size());
    }

    /**
     * A missed calendar alarm deletes its alarm, but the instance keeps the alarm id. Registering
     * it again while its time is still ahead (the clock was set back) crashed with a null alarm.
     */
    @Test
    public void missedInstanceOfADeletedAlarmIsDroppedWhenTheClockGoesBack() {
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, System.currentTimeMillis() + TimeUnit.HOURS.toMillis(3), "Alarm: Dentist"));
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent row = events().get(0);
        final AlarmInstance instance = AlarmInstance.getInstancesByAlarmId(mCr, row.alarmId).get(0);
        instance.mAlarmState = AlarmInstance.MISSED_STATE;
        instance.updateInstance(mCr);
        Alarm.deleteAlarm(mCr, row.alarmId);
        com.best.deskclock.alarms.AlarmStateManager.registerInstance(mContext, instance, false);
        assertNull(AlarmInstance.getInstance(mCr, instance.mId));
    }

    /** An event with guests is extended too: the calendar then notifies them (wanted). */
    @Test
    public void snoozeOfTheEndAlarmExtendsAnEventWithGuests() throws Exception {
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.WRITE_CALENDAR);
        mProfile.ringAtEnd = true;
        mProfile.extendOnSnooze = true;
        mProfile.updateProfile(mCr);
        final long now = System.currentTimeMillis();
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, now - TimeUnit.MINUTES.toMillis(30), "Alarm: Meeting"));
        ENDS.put(1L, now + TimeUnit.MINUTES.toMillis(2));
        GUESTS.put(1L, java.util.Collections.singletonList("colleague@example.com"));
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent row = events().get(0);
        final AlarmInstance end = AlarmInstance.getInstancesByAlarmId(mCr, row.endAlarmId).get(0);
        end.mAlarmState = AlarmInstance.FIRED_STATE;
        end.updateInstance(mCr);
        com.best.deskclock.alarms.AlarmStateManager.setSnoozeState(mContext, end, false, 10);
        CalendarAlarmSync.EXECUTOR.submit(() -> { }).get(10, TimeUnit.SECONDS);
        assertFalse(CHANGES.toString(), CHANGES.isEmpty());
    }

    /** A snooze by the user does extend it, through the same path as on the phone. */
    @Test
    public void snoozeOfTheEndAlarmExtendsTheEvent() throws Exception {
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.WRITE_CALENDAR);
        mProfile.ringAtEnd = true;
        mProfile.extendOnSnooze = true;
        mProfile.updateProfile(mCr);
        final long now = System.currentTimeMillis();
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, now - TimeUnit.MINUTES.toMillis(30), "Alarm: Meeting"));
        ENDS.put(1L, now + TimeUnit.MINUTES.toMillis(2));
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent row = events().get(0);
        final AlarmInstance end = AlarmInstance.getInstancesByAlarmId(mCr, row.endAlarmId).get(0);
        end.mAlarmState = AlarmInstance.FIRED_STATE;
        end.updateInstance(mCr);
        com.best.deskclock.alarms.AlarmStateManager.setSnoozeState(mContext, end, false, 10);
        CalendarAlarmSync.EXECUTOR.submit(() -> { }).get(10, TimeUnit.SECONDS);
        assertEquals(CHANGES.toString(), 1, CHANGES.size());
        assertTrue(CHANGES.get(0), CHANGES.get(0).contains("dtend="));
        assertTrue(events().get(0).end >= now + TimeUnit.MINUTES.toMillis(9));
        // the alarm log says so, at the snooze of the alarm at the end.
        CalendarAlarmLog.Entry extended = null;
        for (CalendarAlarmLog.Entry entry : CalendarAlarmLog.getEntries(mContext, mProfile.id)) {
            if (CalendarAlarmLog.EXTENDED.equals(entry.type)) {
                extended = entry;
            }
        }
        assertNotNull(extended);
        assertEquals(String.valueOf(events().get(0).end), extended.details);
        assertTrue(String.valueOf(extended.minutes), extended.minutes >= 7 && extended.minutes <= 9);
        final String text = CalendarAlarmLog.describeOutcome(mContext, extended);
        assertTrue(text, text.startsWith("Event extended by " + extended.minutes + " min, until ")
            && text.endsWith("(at the end)"));
    }

    /**
     * Found on a test phone 2026-11-29: a missed alarm's instance outlives its deleted alarm, and
     * SQLite gives the next new alarm the same number. The new alarm must not inherit it (when it
     * expired, it deleted the new alarm).
     */
    @Test
    public void newAlarmDoesNotInheritTheInstanceOfADeletedOne() {
        final Alarm old = new Alarm(2030, 0, 1, 8, 0);
        old.addAlarm(mCr);
        final AlarmInstance missed = old.createInstanceAfter(Calendar.getInstance());
        missed.mAlarmState = AlarmInstance.MISSED_STATE;
        missed.addInstance(mCr);
        Alarm.deleteAlarm(mCr, old.id);
        assertEquals(1, AlarmInstance.getInstancesByAlarmId(mCr, old.id).size());

        final Alarm fresh = new Alarm(2030, 0, 2, 9, 0);
        fresh.addAlarm(mCr);
        assertTrue(AlarmInstance.getInstancesByAlarmId(mCr, fresh.id).isEmpty());
    }

    @Test
    public void endPutBackByTheCalendarIsReported() {
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.WRITE_CALENDAR);
        mProfile.ringAtEnd = true;
        mProfile.extendOnSnooze = true;
        mProfile.updateProfile(mCr);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "Alarm: Meeting"));
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent row = events().get(0);
        final long newEnd = row.end + 600_000;
        assertEquals(CalendarEventExtender.Result.EXTENDED,
            CalendarEventExtender.extend(mContext, row.endAlarmId, newEnd));
        assertTrue(CalendarEventExtender.verifyLater(mContext, row.endAlarmId, newEnd));
        // A sync puts the old end back.
        DTENDS.put(1L, row.end);
        assertFalse(CalendarEventExtender.verifyLater(mContext, row.endAlarmId, newEnd));
        boolean logged = false;
        for (com.best.deskclock.provider.EventLogStore.EventLogEntry entry
                : com.best.deskclock.provider.EventLogStore.getEvents(mCr)) {
            logged |= "CALENDAR_EVENT_EXTEND_UNDONE".equals(entry.eventType);
        }
        assertTrue(logged);
    }

    @Test
    public void extendingNeedsPermissionToChangeTheCalendar() {
        mProfile.ringAtEnd = true;
        mProfile.extendOnSnooze = true;
        mProfile.updateProfile(mCr);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "Alarm: Meeting"));
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent row = events().get(0);
        assertEquals(CalendarEventExtender.Result.NO_PERMISSION,
            CalendarEventExtender.extend(mContext, row.endAlarmId, row.end + 60_000));
        assertTrue(CHANGES.isEmpty());
    }

    @Test
    public void changedEndTimeMovesTheAlarmAtTheEnd() {
        mProfile.ringAtEnd = true;
        mProfile.updateProfile(mCr);
        final long begin = inHours(3);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, begin, "Alarm: Meeting"));
        CalendarAlarmSync.syncAll(mContext);
        final long endAlarmId = events().get(0).endAlarmId;

        final long newEnd = begin + TimeUnit.HOURS.toMillis(2);
        ENDS.put(1L, newEnd);
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent row = events().get(0);
        assertEquals(newEnd, row.end);
        assertEquals(newEnd, AlarmInstance.getInstancesByAlarmId(mCr, row.endAlarmId).get(0)
            .getAlarmTime().getTimeInMillis());
        assertEquals(endAlarmId, row.endAlarmId);
    }

    @Test
    public void changedEndTimeOfARunningEventMovesTheAlarmAtTheEnd() {
        mProfile.ringAtEnd = true;
        mProfile.updateProfile(mCr);
        final long begin = inHours(0) - TimeUnit.MINUTES.toMillis(30);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, begin, "Alarm: Workshop"));
        CalendarAlarmSync.syncAll(mContext);
        assertTrue(events().get(0).endAlarmId >= 0);

        final long newEnd = inHours(3);
        ENDS.put(1L, newEnd);
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent row = events().get(0);
        assertEquals(newEnd, row.end);
        assertEquals(newEnd, AlarmInstance.getInstancesByAlarmId(mCr, row.endAlarmId).get(0)
            .getAlarmTime().getTimeInMillis());
    }

    @Test
    public void alarmDueRightNowIsKeptWhenTheEventHasJustStarted() throws Exception {
        final long begin = System.currentTimeMillis() + 1500;
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, begin, "Alarm: Now"));
        CalendarAlarmSync.syncAll(mContext);
        final long alarmId = events().get(0).alarmId;
        assertTrue(alarmId >= 0);

        // The event has started, the alarm was not delivered yet. A calendar check now must not
        // remove it.
        Thread.sleep(1600);
        CalendarAlarmSync.syncAll(mContext);
        assertNotNull(Alarm.getAlarm(mCr, alarmId));
        assertEquals(alarmId, events().get(0).alarmId);
    }

    /** Battery: a check that finds nothing new writes nothing. */
    @Test
    public void checkWithoutChangesWritesNothing() {
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "Alarm: Dentist"));
        EVENTS.add(new FakeEvent(2, CALENDAR_ID, inHours(5), "Alarm: Train"));
        CalendarAlarmSync.syncAll(mContext);
        final List<Long> alarmIds = new ArrayList<>();
        for (CalendarAlarmEvent event : events()) {
            alarmIds.add(event.alarmId);
        }
        final int notified = Shadows.shadowOf(mCr).getNotifiedUris().size();

        CalendarAlarmSync.syncAll(mContext);

        assertEquals(notified, Shadows.shadowOf(mCr).getNotifiedUris().size());
        final List<Long> after = new ArrayList<>();
        for (CalendarAlarmEvent event : events()) {
            after.add(event.alarmId);
        }
        assertEquals(alarmIds, after);
        assertEquals(2, AlarmInstance.getInstances(mCr, null).size());
    }

    /** Battery: the snapshot must never hide a change, here a moved event and a new title. */
    @Test
    public void changesAreStillFollowedWithTheSnapshot() {
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "Alarm: Dentist"));
        CalendarAlarmSync.syncAll(mContext);
        final long alarmId = events().get(0).alarmId;

        // Same instance key, other title: the alarm label follows.
        EVENTS.clear();
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "Alarm: Dentist (moved room)"));
        CalendarAlarmSync.syncAll(mContext);
        assertEquals("Alarm: Dentist (moved room)", Alarm.getAlarm(mCr, alarmId).label);
        assertEquals("Alarm: Dentist (moved room)", events().get(0).title);

        // A removed instance brings the alarm back.
        AlarmInstance.deleteInstance(mCr, AlarmInstance.getInstancesByAlarmId(mCr, alarmId).get(0).mId);
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(1, AlarmInstance.getInstancesByAlarmId(mCr, alarmId).size());

        // A profile setting change reaches the alarm.
        mProfile.snoozeDuration = 9;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(9, Alarm.getAlarm(mCr, alarmId).snoozeDuration);
    }

    /** Battery: profiles on the same calendar share one read, each with its own lookahead. */
    @Test
    public void profilesOnTheSameCalendarReadItOnce() {
        mProfile.lookaheadDays = 7;
        mProfile.updateProfile(mCr);
        final CalendarProfile second = new CalendarProfile();
        second.name = "Far ahead";
        second.calendarId = CALENDAR_ID;
        second.calendarName = "Work";
        second.accountName = "someone@example.com";
        second.titleRegex = "^Trip:";
        second.lookaheadDays = 30;
        second.addProfile(mCr);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "Alarm: Dentist"));
        EVENTS.add(new FakeEvent(2, CALENDAR_ID, inHours(24 * 10), "Alarm: too far for the first"));
        EVENTS.add(new FakeEvent(3, CALENDAR_ID, inHours(24 * 20), "Trip: Rome"));
        INSTANCE_QUERIES = 0;

        CalendarAlarmSync.syncAll(mContext);

        assertEquals(1, INSTANCE_QUERIES);
        final List<CalendarAlarmEvent> first = events();
        assertEquals(1, first.size());
        assertEquals("Alarm: Dentist", first.get(0).title);
        final List<CalendarAlarmEvent> far = CalendarAlarmEvent.getEventsForProfile(mCr, second.id);
        assertEquals(1, far.size());
        assertEquals("Trip: Rome", far.get(0).title);
    }

    /** The hourly check is not pushed back each time the app starts. */
    @Test
    public void hourlyCheckIsNotPostponedByAppStarts() {
        final android.app.AlarmManager am = mContext.getSystemService(android.app.AlarmManager.class);
        CalendarAlarmWakeReceiver.cancel(mContext);
        CalendarAlarmWakeReceiver.schedule(mContext);
        final long planned = Shadows.shadowOf(am).peekNextScheduledAlarm().triggerAtTime;
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMinutes(20));

        CalendarAlarmWakeReceiver.schedule(mContext);

        assertEquals(planned, Shadows.shadowOf(am).peekNextScheduledAlarm().triggerAtTime);

        // Once cancelled, it is planned again.
        CalendarAlarmWakeReceiver.cancel(mContext);
        CalendarAlarmWakeReceiver.schedule(mContext);
        assertNotNull(Shadows.shadowOf(am).peekNextScheduledAlarm());
    }

    @Test
    public void hourlyCheckPlannedOnlyWithinTheNextHour() {
        final long now = TimeUnit.DAYS.toMillis(1000);
        assertTrue(CalendarAlarmWakeReceiver.isPlanned(now + 1, now, TimeUnit.HOURS.toMillis(1)));
        assertTrue(CalendarAlarmWakeReceiver.isPlanned(now + TimeUnit.HOURS.toMillis(1), now, TimeUnit.HOURS.toMillis(1)));
        // Due but held back by Android while the phone sleeps: still planned, not pushed back.
        assertTrue(CalendarAlarmWakeReceiver.isPlanned(now, now, TimeUnit.HOURS.toMillis(1)));
        assertTrue(CalendarAlarmWakeReceiver.isPlanned(now - TimeUnit.MINUTES.toMillis(20), now,
            TimeUnit.HOURS.toMillis(1)));
        // Long overdue: it did not happen, so it is planned again.
        assertFalse(CalendarAlarmWakeReceiver.isPlanned(now - TimeUnit.MINUTES.toMillis(31), now,
            TimeUnit.HOURS.toMillis(1)));
        assertFalse(CalendarAlarmWakeReceiver.isPlanned(0, now, TimeUnit.HOURS.toMillis(1)));
        assertFalse(CalendarAlarmWakeReceiver.isPlanned(now + TimeUnit.HOURS.toMillis(2), now, TimeUnit.HOURS.toMillis(1)));
    }

    @Test
    public void syncIntervalStaysWithinFiveMinutesAndOneDay() {
        assertEquals(60, CalendarSyncInterval.getMinutes(mContext));
        assertEquals(5, CalendarSyncInterval.clamp(1));
        assertEquals(5, CalendarSyncInterval.clamp(-30));
        assertEquals(10, CalendarSyncInterval.clamp(12));
        assertEquals(15, CalendarSyncInterval.clamp(13));
        assertEquals(24 * 60, CalendarSyncInterval.clamp(5000));
        assertEquals("Every 1 h · 24 times a day", CalendarSyncInterval.describe(mContext, 60));
        assertEquals("1 h 30 min", CalendarSyncInterval.describeLength(mContext, 90));
        assertEquals("Every 5 min · 288 times a day", CalendarSyncInterval.describe(mContext, 5));
        assertEquals("Every 1 h 30 min · 16 times a day", CalendarSyncInterval.describe(mContext, 90));
        assertEquals("Every 24 h · once a day", CalendarSyncInterval.describe(mContext, 24 * 60));
    }

    /** The check runs at the interval chosen in the settings. */
    @Test
    public void nextCheckFollowsTheChosenInterval() {
        final android.app.AlarmManager am = mContext.getSystemService(android.app.AlarmManager.class);
        com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences(mContext).edit()
            .putInt(CalendarSyncInterval.KEY, 5).commit();
        CalendarAlarmWakeReceiver.cancel(mContext);
        final long before = System.currentTimeMillis();
        CalendarAlarmWakeReceiver.schedule(mContext);

        final long planned = Shadows.shadowOf(am).peekNextScheduledAlarm().triggerAtTime;
        assertEquals(before + TimeUnit.MINUTES.toMillis(5), planned, 1000);
    }

    private long alarmTime(long alarmId) {
        return AlarmInstance.getInstancesByAlarmId(mCr, alarmId).get(0).getAlarmTime().getTimeInMillis();
    }

    /** Issue #2: ring a few minutes before the end, alone or together with the alarm at the end. */
    @Test
    public void ringBeforeTheEndAddsAnAlarmBeforeTheEnd() {
        final long begin = inHours(3);
        final long end = begin + EVENT_LENGTH_MS;
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, begin, "Alarm: Train"));
        assertFalse(CalendarProfile.getProfile(mCr, mProfile.id).ringBeforeEnd);
        assertEquals(3, CalendarProfile.getProfile(mCr, mProfile.id).endOffsetMinutes);

        mProfile.ringBeforeEnd = true;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);
        CalendarAlarmEvent row = events().get(0);
        assertTrue(row.alarmId >= 0);
        assertEquals(Alarm.INVALID_ID, row.endAlarmId);
        assertTrue(row.beforeEndAlarmId >= 0);
        assertEquals(2, Alarm.getAlarms(mCr, null).size());
        assertEquals(end - TimeUnit.MINUTES.toMillis(3), alarmTime(row.beforeEndAlarmId));
        assertEquals(row.id, CalendarAlarmEvent.getEventForAlarm(mCr, row.beforeEndAlarmId).id);
        assertTrue(Alarm.getUserAlarms(mCr).isEmpty());
        assertEquals("Rings at start and 3 min before end",
            CalendarAlarmInfo.ringText(mContext, mProfile, row, System.currentTimeMillis()));

        // Together with the alarm at the end, and with another time.
        mProfile.ringAtEnd = true;
        mProfile.endOffsetMinutes = 5;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);
        row = events().get(0);
        assertEquals(3, Alarm.getAlarms(mCr, null).size());
        assertEquals(end - TimeUnit.MINUTES.toMillis(5), alarmTime(row.beforeEndAlarmId));
        assertEquals(end, alarmTime(row.endAlarmId));
        assertEquals("Rings at start, 5 min before end and at end",
            CalendarAlarmInfo.ringText(mContext, mProfile, row, System.currentTimeMillis()));

        // Dismissing the alarm before the end keeps the one at the end.
        Alarm.deleteAlarm(mCr, row.beforeEndAlarmId);
        CalendarAlarmSync.syncAll(mContext);
        row = events().get(0);
        assertEquals(CalendarAlarmEvent.ALARM_CONSUMED, row.beforeEndAlarmId);
        assertTrue(Alarm.getAlarm(mCr, row.endAlarmId) != null);
        assertFalse(row.isDismissed());

        // Switching the option off forgets it.
        mProfile.ringBeforeEnd = false;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(Alarm.INVALID_ID, events().get(0).beforeEndAlarmId);
        assertEquals(2, Alarm.getAlarms(mCr, null).size());
    }

    @Test
    public void ringBeforeTheEndOfAShortEventRingsAtItsStart() {
        final long begin = inHours(3);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, begin, "Alarm: Short"));
        ENDS.put(1L, begin + TimeUnit.MINUTES.toMillis(2));
        mProfile.ringBeforeEnd = true;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);
        // The alarm at the start already rings then.
        assertEquals(Alarm.INVALID_ID, events().get(0).beforeEndAlarmId);
        assertEquals(1, Alarm.getAlarms(mCr, null).size());

        // Rings early but not at the start: the alarm before the end rings at the start.
        mProfile.offsetEnabled = true;
        mProfile.offsetMinutes = 30;
        mProfile.ringAtStart = false;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent row = events().get(0);
        assertEquals(begin - TimeUnit.MINUTES.toMillis(30), alarmTime(row.alarmId));
        assertEquals(begin, alarmTime(row.beforeEndAlarmId));
    }

    @Test
    public void allDayEventsNeverRingBeforeTheEnd() {
        final Calendar day = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"));
        day.add(Calendar.DAY_OF_MONTH, 2);
        day.set(Calendar.HOUR_OF_DAY, 0);
        day.set(Calendar.MINUTE, 0);
        day.set(Calendar.SECOND, 0);
        day.set(Calendar.MILLISECOND, 0);
        addAllDayEvent(1, CALENDAR_ID, day.getTimeInMillis(), "Alarm: holiday");
        mProfile.allDayMinutes = 8 * 60;
        mProfile.ringBeforeEnd = true;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(1, events().size());
        assertEquals(Alarm.INVALID_ID, events().get(0).beforeEndAlarmId);
        assertEquals(1, Alarm.getAlarms(mCr, null).size());
    }

    /**
     * #72: tomorrow the clock goes back at 03:00 (a made-up zone, so the test does not depend on
     * the date it runs). An event's end moves from the first 02:30 to the second 02:30: same clock
     * time, one hour later. The alarm at the end must follow it to the later 02:30.
     */
    @Test
    public void endMovedByOneHourInTheRepeatedHourIsRescheduled() {
        final java.util.TimeZone before = java.util.TimeZone.getDefault();
        try {
            // "Tomorrow" in the zone's summer offset, the offset it has until the change: in
            // UTC the date differs between 22:00 and 24:00, and the test failed then.
            final Calendar tomorrow = Calendar.getInstance(java.util.TimeZone.getTimeZone("GMT+02:00"));
            tomorrow.add(Calendar.DAY_OF_YEAR, 1);
            final Calendar dstStart = (Calendar) tomorrow.clone();
            dstStart.add(Calendar.DAY_OF_YEAR, 60);
            // Summer time (+2 h) from 60 days after tomorrow until tomorrow 03:00, then +1 h.
            final java.util.TimeZone zone = new java.util.SimpleTimeZone(3_600_000, "Test/Autumn",
                dstStart.get(Calendar.MONTH), dstStart.get(Calendar.DAY_OF_MONTH), 0, 2 * 3_600_000,
                tomorrow.get(Calendar.MONTH), tomorrow.get(Calendar.DAY_OF_MONTH), 0, 3 * 3_600_000);
            java.util.TimeZone.setDefault(zone);

            final Calendar local = Calendar.getInstance(zone);
            local.add(Calendar.DAY_OF_YEAR, 1);
            local.set(Calendar.HOUR_OF_DAY, 1);
            local.set(Calendar.MINUTE, 30);
            local.set(Calendar.SECOND, 0);
            local.set(Calendar.MILLISECOND, 0);
            final long begin = local.getTimeInMillis();
            final long firstHalfPastTwo = begin + TimeUnit.HOURS.toMillis(1);
            final long secondHalfPastTwo = begin + TimeUnit.HOURS.toMillis(2);
            // The made-up zone really repeats 02:30 tomorrow.
            assertTrue(zone.inDaylightTime(new java.util.Date(firstHalfPastTwo)));
            assertFalse(zone.inDaylightTime(new java.util.Date(secondHalfPastTwo)));

            mProfile.ringAtEnd = true;
            mProfile.updateProfile(mCr);
            EVENTS.add(new FakeEvent(1, CALENDAR_ID, begin, "Alarm: Night shift"));
            ENDS.put(1L, firstHalfPastTwo);
            CalendarAlarmSync.syncAll(mContext);
            final long endAlarmId = events().get(0).endAlarmId;
            assertTrue(endAlarmId >= 0);
            assertEquals(firstHalfPastTwo, CalendarAlarmTimes.alarmTimeOf(mContext,
                AlarmInstance.getInstancesByAlarmId(mCr, endAlarmId).get(0)).getTimeInMillis());

            ENDS.put(1L, secondHalfPastTwo);
            CalendarAlarmSync.syncAll(mContext);
            final long movedId = events().get(0).endAlarmId;
            assertTrue(movedId >= 0);
            assertEquals(secondHalfPastTwo, CalendarAlarmTimes.alarmTimeOf(mContext,
                AlarmInstance.getInstancesByAlarmId(mCr, movedId).get(0)).getTimeInMillis());
        } finally {
            java.util.TimeZone.setDefault(before);
        }
    }

    /** #71: an all-day event rings once, at the all-day time, whatever the start and end choices. */
    @Test
    public void allDayEventRingsOnceAtTheAllDayTimeWithOffsetStartAndEnd() {
        final Calendar day = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"));
        day.add(Calendar.DAY_OF_MONTH, 2);
        day.set(Calendar.HOUR_OF_DAY, 0);
        day.set(Calendar.MINUTE, 0);
        day.set(Calendar.SECOND, 0);
        day.set(Calendar.MILLISECOND, 0);
        addAllDayEvent(1, CALENDAR_ID, day.getTimeInMillis(), "Alarm: holiday");
        mProfile.allDayMinutes = 10 * 60;
        mProfile.offsetEnabled = true;
        mProfile.offsetMinutes = 30;
        mProfile.ringAtStart = true;
        mProfile.ringAtEnd = true;
        mProfile.ringBeforeEnd = true;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);

        assertEquals(1, events().size());
        final CalendarAlarmEvent row = events().get(0);
        assertEquals(1, Alarm.getAlarms(mCr, null).size());
        assertEquals(Alarm.INVALID_ID, row.startAlarmId);
        assertEquals(Alarm.INVALID_ID, row.endAlarmId);
        final Calendar expected = Calendar.getInstance();
        expected.clear();
        expected.set(day.get(Calendar.YEAR), day.get(Calendar.MONTH), day.get(Calendar.DAY_OF_MONTH), 10, 0, 0);
        final AlarmInstance instance = AlarmInstance.getInstancesByAlarmId(mCr, row.alarmId).get(0);
        assertEquals(expected.getTimeInMillis(), instance.getAlarmTime().getTimeInMillis());

        // A timed event of the same profile keeps its early, start and end alarms.
        EVENTS.add(new FakeEvent(2, CALENDAR_ID, inHours(3), "Alarm: Dentist"));
        CalendarAlarmSync.syncAll(mContext);
        CalendarAlarmEvent timed = null;
        for (CalendarAlarmEvent e : events()) {
            if (e.end > 0) {
                timed = e;
            }
        }
        assertNotNull(timed);
        assertTrue(timed.alarmId >= 0);
        assertTrue(timed.startAlarmId >= 0);
        assertTrue(timed.endAlarmId >= 0);
    }

    @Test
    public void theAlarmBeforeTheEndFollowsAMovedEvent() {
        mProfile.ringBeforeEnd = true;
        mProfile.updateProfile(mCr);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "Alarm: Train"));
        CalendarAlarmSync.syncAll(mContext);
        EVENTS.clear();
        final long later = inHours(5);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, later, "Alarm: Train"));
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(1, events().size());
        assertEquals(2, Alarm.getAlarms(mCr, null).size());
        assertEquals(later + EVENT_LENGTH_MS - TimeUnit.MINUTES.toMillis(3),
            alarmTime(events().get(0).beforeEndAlarmId));
    }

    @Test
    public void extendOnSnoozeAndRingBeforeTheEndExcludeEachOther() {
        // A profile from a backup with both on keeps extending.
        final android.content.ContentValues values = mProfile.createContentValues();
        values.put(CalendarProfile.EXTEND_ON_SNOOZE, 1);
        values.put(CalendarProfile.RING_BEFORE_END, 1);
        values.put(CalendarProfile.END_OFFSET_MINUTES, 99);
        mCr.update(CalendarProfile.getContentUri(mProfile.id), values, null, null);
        final CalendarProfile read = CalendarProfile.getProfile(mCr, mProfile.id);
        assertTrue(read.extendOnSnooze);
        assertFalse(read.ringBeforeEnd);
        assertEquals(CalendarProfile.MAX_END_OFFSET_MINUTES, read.endOffsetMinutes);
        assertEquals(0, read.getEndOffsetMillis());

        read.ringBeforeEnd = true;
        assertEquals(0, read.createContentValues().getAsInteger(CalendarProfile.RING_BEFORE_END).intValue());
        read.extendOnSnooze = false;
        assertEquals(1, read.createContentValues().getAsInteger(CalendarProfile.RING_BEFORE_END).intValue());
    }

    /** Moving the start on snooze turns ringing before the end off, as extending does. */
    @Test
    public void moveStartOnSnoozeTurnsRingBeforeTheEndOff() throws Exception {
        final android.content.ContentValues values = mProfile.createContentValues();
        values.put(CalendarProfile.MOVE_START_ON_SNOOZE, 1);
        values.put(CalendarProfile.RING_BEFORE_END, 1);
        mCr.update(CalendarProfile.getContentUri(mProfile.id), values, null, null);
        final CalendarProfile read = CalendarProfile.getProfile(mCr, mProfile.id);
        assertTrue(read.moveStartOnSnooze);
        assertFalse(read.ringBeforeEnd);
        assertEquals(0, read.getEndOffsetMillis());
        read.ringBeforeEnd = true;
        assertEquals(0, read.createContentValues().getAsInteger(CalendarProfile.RING_BEFORE_END).intValue());
        // No alarm before the end is planned.
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "Alarm: Meeting"));
        CalendarAlarmSync.syncAll(mContext);
        assertTrue(events().get(0).beforeEndAlarmId < 0);
        read.moveStartOnSnooze = false;
        assertEquals(1, read.createContentValues().getAsInteger(CalendarProfile.RING_BEFORE_END).intValue());
    }

    /** "Ring when the event starts" is its own option, also without an offset. */
    @Test
    public void withoutRingAtStartOnlyTheEndRings() throws Exception {
        final long begin = inHours(3);
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, begin, "Alarm: Meeting"));
        assertTrue(new CalendarProfile().ringAtStart);
        mProfile.ringAtStart = false;
        mProfile.ringAtEnd = true;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent row = events().get(0);
        assertEquals(Alarm.INVALID_ID, row.alarmId);
        assertEquals(1, Alarm.getAlarms(mCr, null).size());
        assertEquals(begin + EVENT_LENGTH_MS, alarmTime(row.endAlarmId));
        assertEquals("Rings at end", CalendarAlarmInfo.ringText(mContext, mProfile, row, System.currentTimeMillis()));

        // Switched on again: it rings at the start too.
        mProfile.ringAtStart = true;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(begin, alarmTime(events().get(0).alarmId));
        assertEquals(2, Alarm.getAlarms(mCr, null).size());
    }

    @Test
    public void anOlderBackupWithoutAnOffsetStillRingsAtTheStart() throws Exception {
        mProfile.ringAtStart = false;
        mProfile.updateProfile(mCr);
        final org.json.JSONArray backup = CalendarProfileRestore.exportProfiles(mCr);
        final org.json.JSONObject json = backup.getJSONObject(0);
        // From before "Ring before the end": no such key, and the old meaning of the switch.
        json.remove(CalendarProfile.RING_BEFORE_END);
        json.remove(CalendarProfile.END_OFFSET_MINUTES);
        CalendarProfileRestore.replaceAll(mContext, backup);
        assertTrue(CalendarProfile.getProfiles(mCr).get(0).ringAtStart);

        // A new backup keeps the switch as it is.
        final CalendarProfile restored = CalendarProfile.getProfiles(mCr).get(0);
        restored.ringAtStart = false;
        restored.ringAtEnd = true;
        restored.updateProfile(mCr);
        CalendarProfileRestore.replaceAll(mContext, CalendarProfileRestore.exportProfiles(mCr));
        assertFalse(CalendarProfile.getProfiles(mCr).get(0).ringAtStart);
    }

    /** The look-ahead always reads 12 hours more than the chosen days. */
    @Test
    public void lookaheadReadsTwelveHoursMore() {
        mProfile.lookaheadDays = 30;
        mProfile.offsetEnabled = true;
        mProfile.offsetMinutes = 30 * 24 * 60;
        mProfile.updateProfile(mCr);
        // Rings 30 days before: its alarm time is 6 hours from now, the event 30 days and 6 hours.
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(30 * 24 + 6), "Alarm: Far"));
        EVENTS.add(new FakeEvent(2, CALENDAR_ID, inHours(30 * 24 + 13), "Alarm: Too far"));
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(1, events().size());
        assertEquals(1, events().get(0).eventId);
        assertEquals(TimeUnit.DAYS.toMillis(30) + TimeUnit.HOURS.toMillis(12),
            CalendarProfile.getProfile(mCr, mProfile.id).getLookaheadMillis());
    }

    /** Review 2026-12-05: an event that only rings at the end counts as dismissed once that one is. */
    @Test
    public void anEventThatOnlyRingsAtTheEndIsDismissedWithIt() {
        EVENTS.add(new FakeEvent(1, CALENDAR_ID, inHours(3), "Alarm: Meeting"));
        mProfile.ringAtStart = false;
        mProfile.ringAtEnd = true;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);
        assertFalse(events().get(0).isDismissed());
        Alarm.deleteAlarm(mCr, events().get(0).endAlarmId);
        CalendarAlarmSync.syncAll(mContext);
        assertTrue(events().get(0).isDismissed());
    }

    /** Midnight UTC, {@code days} from today: the start of an all-day event in the calendar. */
    private static long utcDayIn(int days) {
        final Calendar day = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"));
        day.add(Calendar.DAY_OF_MONTH, days);
        day.set(Calendar.HOUR_OF_DAY, 0);
        day.set(Calendar.MINUTE, 0);
        day.set(Calendar.SECOND, 0);
        day.set(Calendar.MILLISECOND, 0);
        return day.getTimeInMillis();
    }

    /** #75: a dismissed all-day alarm stays dismissed when the all-day time changes. */
    @Test
    public void dismissedAllDayAlarmStaysDismissedAfterTheAllDayTimeChanges() {
        addAllDayEvent(1, CALENDAR_ID, utcDayIn(2), "Alarm: holiday");
        mProfile.allDayMinutes = 7 * 60;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);
        Alarm.deleteAlarm(mCr, events().get(0).alarmId);

        mProfile.allDayMinutes = 9 * 60;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);

        assertEquals(1, events().size());
        assertEquals(CalendarAlarmEvent.ALARM_CONSUMED, events().get(0).alarmId);
        assertTrue(Alarm.getAlarms(mCr, null).isEmpty());
    }

    /** #75: an all-day alarm that is still to come moves to the new all-day time. */
    @Test
    public void allDayAlarmMovesWithTheAllDayTime() {
        addAllDayEvent(1, CALENDAR_ID, utcDayIn(2), "Alarm: holiday");
        mProfile.allDayMinutes = 7 * 60;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent before = events().get(0);

        mProfile.allDayMinutes = 9 * 60;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);

        final CalendarAlarmEvent after = events().get(0);
        assertEquals(1, events().size());
        assertEquals(before.id, after.id);
        assertEquals(before.begin + TimeUnit.HOURS.toMillis(2), after.begin);
        final AlarmInstance instance = AlarmInstance.getInstancesByAlarmId(mCr, after.alarmId).get(0);
        assertEquals(after.begin, instance.getAlarmTime().getTimeInMillis());
    }

    /** #75: a row stored with the old key (the alarm time) keeps its state after the update. */
    @Test
    public void allDayRowWithTheOldKeyKeepsItsState() {
        addAllDayEvent(1, CALENDAR_ID, utcDayIn(2), "Alarm: holiday");
        mProfile.allDayMinutes = 7 * 60;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent row = events().get(0);
        row.eventKey = CalendarAlarmEvent.buildKey(row.eventId, row.begin);
        row.save(mCr);
        Alarm.deleteAlarm(mCr, row.alarmId);

        CalendarAlarmSync.syncAll(mContext);

        assertEquals(1, events().size());
        assertEquals(CalendarAlarmEvent.buildKey(1, utcDayIn(2)), events().get(0).eventKey);
        assertEquals(CalendarAlarmEvent.ALARM_CONSUMED, events().get(0).alarmId);
        assertTrue(Alarm.getAlarms(mCr, null).isEmpty());
    }

    /** #75: two profiles with other all-day times: only the higher one rings, once. */
    @Test
    public void allDayEventRingsOnceWithTwoProfilesAtOtherAllDayTimes() {
        addAllDayEvent(1, CALENDAR_ID, utcDayIn(2), "Alarm: Important day");
        mProfile.allDayMinutes = 7 * 60;
        mProfile.updateProfile(mCr);
        final CalendarProfile important = secondProfile("Important", "Important");
        important.allDayMinutes = 8 * 60;
        important.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);

        assertEquals(1, Alarm.getAlarms(mCr, null).size());
        assertEquals(1, events().size());
        assertTrue(CalendarAlarmEvent.getEventsForProfile(mCr, important.id).isEmpty());
    }

    /** #75: an all-day alarm is handed over to a profile with another all-day time. */
    @Test
    public void allDayAlarmIsHandedOverToAProfileWithAnotherAllDayTime() {
        addAllDayEvent(1, CALENDAR_ID, utcDayIn(2), "Alarm: Important day");
        mProfile.allDayMinutes = 7 * 60;
        mProfile.updateProfile(mCr);
        final CalendarProfile important = secondProfile("Important", "Important");
        important.allDayMinutes = 8 * 60;
        important.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);

        final CalendarProfile found = CalendarAlarmFallback.find(mContext, events().get(0));
        assertNotNull(found);
        assertEquals(important.id, found.id);
    }
}
