// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CalendarContract;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.rule.GrantPermissionRule;

import com.best.deskclock.alarms.AlarmStateManager;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.provider.EventLogStore;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;
import java.util.concurrent.TimeUnit;

/**
 * Snoozing the alarm at the end of an event, against the phone's real calendar (not a fake
 * one): the event must end when the snoozed alarm rings again, for every way to snooze, and
 * must stay as it is when the alarm stopped after its maximum ring time.
 */
@RunWith(AndroidJUnit4.class)
public class CalendarEventExtenderDeviceTest {

    private static final long MINUTE = TimeUnit.MINUTES.toMillis(1);
    /** Like a Google account: the calendar provider treats such events as synced events. */
    private static final String ACCOUNT_TYPE = "com.google";
    private static final String ACCOUNT_NAME = "mca-test@example.com";

    @Rule
    public final GrantPermissionRule mPermissions = GrantPermissionRule.grant(
        Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR);

    private Context mContext;
    private ContentResolver mCr;
    private long mCalendarId;
    private CalendarProfile mProfile;

    @Before
    public void setUp() throws Exception {
        mContext = InstrumentationRegistry.getInstrumentation().getTargetContext().getApplicationContext();
        mCr = mContext.getContentResolver();
        for (CalendarProfile profile : CalendarProfile.getProfiles(mCr)) {
            CalendarAlarmSync.deleteProfile(mContext, profile.id, false);
        }
        waitForExtender();
        for (com.best.deskclock.provider.Alarm alarm : com.best.deskclock.provider.Alarm.getAlarms(mCr, null)) {
            AlarmStateManager.deleteAllInstances(mContext, alarm.id);
            com.best.deskclock.provider.Alarm.deleteAlarm(mCr, alarm.id);
        }
        for (AlarmInstance instance : AlarmInstance.getInstances(mCr, null)) {
            AlarmInstance.deleteInstance(mCr, instance.mId);
        }
        mCr.delete(asSyncAdapter(CalendarContract.Calendars.CONTENT_URI),
            CalendarContract.Calendars.ACCOUNT_NAME + "=?", new String[]{ACCOUNT_NAME});

        final ContentValues calendar = new ContentValues();
        calendar.put(CalendarContract.Calendars.ACCOUNT_NAME, ACCOUNT_NAME);
        calendar.put(CalendarContract.Calendars.ACCOUNT_TYPE, ACCOUNT_TYPE);
        calendar.put(CalendarContract.Calendars.NAME, ACCOUNT_NAME);
        calendar.put(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, "Test");
        calendar.put(CalendarContract.Calendars.CALENDAR_COLOR, 0xff3366cc);
        calendar.put(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL, CalendarContract.Calendars.CAL_ACCESS_OWNER);
        calendar.put(CalendarContract.Calendars.OWNER_ACCOUNT, ACCOUNT_NAME);
        calendar.put(CalendarContract.Calendars.VISIBLE, 1);
        calendar.put(CalendarContract.Calendars.SYNC_EVENTS, 1);
        calendar.put(CalendarContract.Calendars.CALENDAR_TIME_ZONE, TimeZone.getDefault().getID());
        final Uri inserted = mCr.insert(asSyncAdapter(CalendarContract.Calendars.CONTENT_URI), calendar);
        assertNotNull(inserted);
        mCalendarId = ContentUris.parseId(inserted);

        mProfile = new CalendarProfile();
        mProfile.name = "Test";
        mProfile.calendarId = mCalendarId;
        mProfile.calendarName = "Test";
        mProfile.accountName = ACCOUNT_NAME;
        mProfile.titleRegex = "^Alarm:";
        mProfile.ringtone = Uri.parse("content://media/internal/audio/media/1");
        mProfile.autoSilenceDuration = 60;
        mProfile.snoozeDuration = 5;
        mProfile.maxSnoozeCount = 0;
        mProfile.ringAtEnd = true;
        mProfile.extendOnSnooze = true;
        mProfile.addProfile(mCr);
    }

    @After
    public void tearDown() throws Exception {
        for (CalendarProfile profile : CalendarProfile.getProfiles(mCr)) {
            CalendarAlarmSync.deleteProfile(mContext, profile.id, false);
        }
        waitForExtender();
        for (com.best.deskclock.provider.Alarm alarm : com.best.deskclock.provider.Alarm.getAlarms(mCr, null)) {
            AlarmStateManager.deleteAllInstances(mContext, alarm.id);
            com.best.deskclock.provider.Alarm.deleteAlarm(mCr, alarm.id);
        }
        for (AlarmInstance instance : AlarmInstance.getInstances(mCr, null)) {
            AlarmInstance.deleteInstance(mCr, instance.mId);
        }
        mCr.delete(asSyncAdapter(CalendarContract.Calendars.CONTENT_URI),
            CalendarContract.Calendars.ACCOUNT_NAME + "=?", new String[]{ACCOUNT_NAME});
    }

    /**
     * Denis 2026-11-29: event 18:30 to 18:35, the alarm at the end rang at 18:35 and was snoozed
     * 5 minutes on the alarm screen; the event must then end at 18:40.
     */
    @Test
    public void alarmScreenSnoozeAfterTheEndExtendsTheEvent() throws Exception {
        final long end = nextMinute() + MINUTE;
        final long eventId = insertEvent("Alarm: Test", end - 5 * MINUTE, end, null);
        final AlarmInstance instance = endAlarmRinging(eventId);
        // The alarm rings at the end and is answered after it: the event has ended by then, and
        // a calendar check ran in between, as on the phone.
        waitUntil(end + 5_000);
        CalendarAlarmSync.syncAll(mContext);

        AlarmStateManager.setSnoozeState(mContext, instance, false, 5);
        waitForExtender();

        final long expected = snoozedUntil(instance);
        assertTrue(expected >= end + 4 * MINUTE);
        assertEventEnds(eventId, expected);
        assertStillListed(eventId, instance, expected);
    }

    /** A snooze bubble of the notification of the ringing alarm, here 10 minutes. */
    @Test
    public void notificationBubbleSnoozeExtendsTheEvent() throws Exception {
        final long end = nextMinute() + 2 * MINUTE;
        final long eventId = insertEvent("Alarm: Test", end - 30 * MINUTE, end, null);
        final AlarmInstance instance = endAlarmRinging(eventId);

        final Intent intent = AlarmStateManager.createStateChangeIntent(mContext,
            AlarmStateManager.ALARM_SNOOZE_TAG, instance, AlarmInstance.SNOOZE_STATE);
        intent.putExtra(AlarmStateManager.FROM_NOTIFICATION_EXTRA, true);
        intent.putExtra(AlarmStateManager.SNOOZE_MINUTES_EXTRA, 10);
        AlarmStateManager.handleIntent(mContext, intent);
        waitForExtender();

        final AlarmInstance snoozed = AlarmInstance.getInstance(mCr, instance.mId);
        assertEquals(AlarmInstance.SNOOZE_STATE, snoozed.mAlarmState);
        final long expected = snoozedUntil(snoozed);
        assertTrue(expected >= end + 7 * MINUTE);
        assertEventEnds(eventId, expected);
        assertStillListed(eventId, instance, expected);
    }

    /** Volume, power, flip or shake: the profile's first snooze length. */
    @Test
    public void buttonSnoozeExtendsTheEvent() throws Exception {
        final long end = nextMinute() + 2 * MINUTE;
        final long eventId = insertEvent("Alarm: Test", end - 30 * MINUTE, end, null);
        final AlarmInstance instance = endAlarmRinging(eventId);

        AlarmStateManager.setSnoozeState(mContext, instance, true);
        waitForExtender();

        final long expected = snoozedUntil(instance);
        assertTrue(expected >= end + 2 * MINUTE);
        assertEventEnds(eventId, expected);
        assertStillListed(eventId, instance, expected);
    }

    /** A repeating event: only today's occurrence gets longer. */
    @Test
    public void snoozeExtendsOnlyThatOccurrenceOfARepeatingEvent() throws Exception {
        final long end = nextMinute() + 2 * MINUTE;
        final long begin = end - 5 * MINUTE;
        final long eventId = insertEvent("Alarm: Daily", begin, 0, "FREQ=DAILY;COUNT=5");
        final AlarmInstance instance = endAlarmRinging(eventId);

        AlarmStateManager.setSnoozeState(mContext, instance, false, 10);
        waitForExtender();

        final long expected = snoozedUntil(instance);
        final List<long[]> instances = instances(begin - MINUTE, begin + TimeUnit.HOURS.toMillis(60));
        assertEquals(describe(instances), 3, instances.size());
        assertEquals(describe(instances), expected, instances.get(0)[2]);
        assertEquals(describe(instances), begin + TimeUnit.DAYS.toMillis(1) + 5 * MINUTE, instances.get(1)[2]);
        assertEquals(describe(instances), begin + TimeUnit.DAYS.toMillis(2) + 5 * MINUTE, instances.get(2)[2]);
        // The snoozed alarm belongs to the changed occurrence: a check adds no second alarm.
        CalendarAlarmSync.syncAll(mContext);
        final List<CalendarAlarmEvent> rows = CalendarAlarmEvent.getEventsForProfile(mCr, mProfile.id);
        int forToday = 0;
        for (CalendarAlarmEvent row : rows) {
            if (row.begin == begin) {
                forToday++;
                assertEquals(instance.mAlarmId.longValue(), row.endAlarmId);
                assertEquals(expected, row.end);
            }
        }
        assertEquals(1, forToday);
    }

    /** Denis 2026-11-29: an alarm that stopped after its maximum ring time leaves the event. */
    @Test
    public void timeoutDoesNotExtendTheEvent() throws Exception {
        final long end = nextMinute() + 2 * MINUTE;
        final long eventId = insertEvent("Alarm: Test", end - 30 * MINUTE, end, null);
        final AlarmInstance instance = endAlarmRinging(eventId);

        AlarmStateManager.setMissedState(mContext, instance);
        waitForExtender();

        assertEventEnds(eventId, end);
    }

    // ---------------------------------------------------------------------------------------

    private static Uri asSyncAdapter(Uri uri) {
        return uri.buildUpon()
            .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
            .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_NAME, ACCOUNT_NAME)
            .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_TYPE, ACCOUNT_TYPE)
            .build();
    }

    private ContentValues eventValues(String title, long begin) {
        final ContentValues values = new ContentValues();
        values.put(CalendarContract.Events.CALENDAR_ID, mCalendarId);
        values.put(CalendarContract.Events.TITLE, title);
        values.put(CalendarContract.Events.DTSTART, begin);
        values.put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().getID());
        // As the Google sync writes them.
        values.put(CalendarContract.Events._SYNC_ID, "mca" + System.nanoTime());
        return values;
    }

    private long insertEvent(String title, long begin, long end, String rrule) {
        final ContentValues values = eventValues(title, begin);
        if (rrule != null) {
            // Repeating events store a length, as Google does.
            values.put(CalendarContract.Events.RRULE, rrule);
            values.put(CalendarContract.Events.DURATION, "P300S");
        } else {
            values.put(CalendarContract.Events.DTEND, end);
        }
        return insert(values);
    }

    private long insert(ContentValues values) {
        final Uri uri = mCr.insert(asSyncAdapter(CalendarContract.Events.CONTENT_URI), values);
        assertNotNull(uri);
        return ContentUris.parseId(uri);
    }

    /** Runs a calendar check and lets the event's alarm at the end ring. */
    private AlarmInstance endAlarmRinging(long eventId) {
        CalendarAlarmSync.syncAll(mContext);
        CalendarAlarmEvent row = null;
        // The first occurrence (rows come by start), the one that rings now.
        for (CalendarAlarmEvent event : CalendarAlarmEvent.getEventsForProfile(mCr, mProfile.id)) {
            if (event.eventId == eventId) {
                row = event;
                break;
            }
        }
        assertNotNull("no row for event " + eventId, row);
        assertTrue("no alarm at the end: " + row, row.endAlarmId >= 0);
        final List<AlarmInstance> list = AlarmInstance.getInstancesByAlarmId(mCr, row.endAlarmId);
        assertEquals("instances of alarm " + row.endAlarmId + ": " + list, 1, list.size());
        final AlarmInstance instance = list.get(0);
        instance.mAlarmState = AlarmInstance.FIRED_STATE;
        instance.updateInstance(mCr);
        return instance;
    }

    private static long nextMinute() {
        final long now = System.currentTimeMillis();
        return now - Math.floorMod(now, MINUTE) + MINUTE;
    }

    private static void waitUntil(long millis) throws InterruptedException {
        while (System.currentTimeMillis() < millis) {
            Thread.sleep(Math.min(1_000, Math.max(1, millis - System.currentTimeMillis())));
        }
    }

    private static void waitForExtender() throws Exception {
        CalendarAlarmSync.EXECUTOR.submit(() -> { }).get(30, TimeUnit.SECONDS);
    }

    /** When the snoozed instance rings again, which is when the event should end. */
    private long snoozedUntil(AlarmInstance instance) {
        final AlarmInstance stored = AlarmInstance.getInstance(mCr, instance.mId);
        assertNotNull(stored);
        assertEquals(AlarmInstance.SNOOZE_STATE, stored.mAlarmState);
        return CalendarAlarmTimes.alarmTimeOf(mContext, stored).getTimeInMillis();
    }

    private void assertEventEnds(long eventId, long expected) {
        final String log = log();
        try (Cursor c = mCr.query(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId),
            new String[]{CalendarContract.Events.DTEND, CalendarContract.Events.DURATION}, null, null, null)) {
            assertNotNull(c);
            assertTrue(c.moveToFirst());
            assertEquals("event end; duration " + c.getString(1) + "; log: " + log, expected, c.getLong(0));
        }
        final List<long[]> instances = instances(expected - TimeUnit.HOURS.toMillis(2), expected + MINUTE);
        boolean found = false;
        for (long[] i : instances) {
            if (i[0] == eventId) {
                found = true;
                assertEquals("instance end; " + describe(instances) + "; log: " + log, expected, i[2]);
            }
        }
        assertTrue("no instance; " + describe(instances), found);
    }

    /**
     * The next calendar check keeps the event and its snoozed alarm: the profile still lists it,
     * with its new end.
     */
    private void assertStillListed(long eventId, AlarmInstance instance, long expected) {
        CalendarAlarmSync.syncAll(mContext);
        CalendarAlarmEvent row = null;
        for (CalendarAlarmEvent event : CalendarAlarmEvent.getEventsForProfile(mCr, mProfile.id)) {
            if (event.eventId == eventId) {
                row = event;
            }
        }
        assertNotNull("row gone after a check; log: " + log(), row);
        assertEquals(expected, row.end);
        assertEquals(instance.mAlarmId.longValue(), row.endAlarmId);
        final AlarmInstance stored = AlarmInstance.getInstance(mCr, instance.mId);
        assertNotNull("snoozed alarm gone after a check", stored);
        assertEquals(AlarmInstance.SNOOZE_STATE, stored.mAlarmState);
        assertTrue(row.isUpcoming(System.currentTimeMillis()));
    }

    /** Event id, begin, end of each occurrence in the range, from the calendar's instances. */
    private List<long[]> instances(long from, long to) {
        final Uri.Builder builder = CalendarContract.Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(builder, from);
        ContentUris.appendId(builder, to);
        final List<long[]> result = new ArrayList<>();
        try (Cursor c = mCr.query(builder.build(), new String[]{CalendarContract.Instances.EVENT_ID,
                CalendarContract.Instances.BEGIN, CalendarContract.Instances.END},
            CalendarContract.Instances.CALENDAR_ID + "=?", new String[]{String.valueOf(mCalendarId)},
            CalendarContract.Instances.BEGIN + " ASC")) {
            while (c != null && c.moveToNext()) {
                result.add(new long[]{c.getLong(0), c.getLong(1), c.getLong(2)});
            }
        }
        return result;
    }

    private static String describe(List<long[]> instances) {
        final StringBuilder sb = new StringBuilder("instances:");
        for (long[] i : instances) {
            sb.append(" [").append(i[0]).append(' ').append(i[1]).append('-').append(i[2]).append(']');
        }
        return sb.toString();
    }

    private String log() {
        final StringBuilder sb = new StringBuilder();
        for (EventLogStore.EventLogEntry entry : EventLogStore.getEvents(mCr)) {
            if (entry.eventType != null && entry.eventType.startsWith("CALENDAR_")) {
                sb.append(entry).append(" | ");
            }
        }
        return sb.toString();
    }
}
