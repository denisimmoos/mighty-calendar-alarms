// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.provider.CalendarContract;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.provider.CalendarAlarmEvent;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Calendar;
import java.util.TimeZone;

/** All-day events: their day, how they are shown and opened in the calendar app (#75). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "en-rGB")
public class AllDayEventsTest {

    private static final long DAY = 86_400_000L;
    private TimeZone mZone;

    @Before
    public void setUp() {
        mZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Zurich"));
    }

    @After
    public void tearDown() {
        TimeZone.setDefault(mZone);
    }

    private static long utc(int day) {
        final Calendar c = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        c.clear();
        c.set(2026, Calendar.DECEMBER, day);
        return c.getTimeInMillis();
    }

    private static long local(int day, int hour, int minute) {
        final Calendar c = Calendar.getInstance();
        c.clear();
        c.set(2026, Calendar.DECEMBER, day, hour, minute);
        return c.getTimeInMillis();
    }

    @Test
    public void ringsOnItsDayAlsoWhenTheCalendarKeepsItAtLocalMidnight() {
        assertEquals(local(14, 7, 0), DeviceCalendars.allDayAlarmTime(utc(14), 7 * 60));
        // Local midnight of the 14th is the 13th in UTC: still the 14th.
        assertEquals(local(14, 7, 0), DeviceCalendars.allDayAlarmTime(local(14, 0, 0), 7 * 60));
    }

    @Test
    public void opensTheCalendarsOwnStart() {
        // The key has the day: that is what the calendar knows.
        assertEquals(utc(14), CalendarEventLinks.calendarBegin(
            CalendarAlarmEvent.buildKey(5, utc(14)), local(14, 7, 0), true));
        // A key from before #75 has the alarm time.
        assertEquals(utc(14), CalendarEventLinks.calendarBegin(
            CalendarAlarmEvent.buildKey(5, local(14, 7, 0)), local(14, 7, 0), true));
        // Kept at local midnight by its calendar: as it is.
        assertEquals(local(14, 0, 0), CalendarEventLinks.calendarBegin(
            CalendarAlarmEvent.buildKey(5, local(14, 0, 0)), local(14, 7, 0), true));
        // An event with a time: its start.
        assertEquals(local(14, 9, 30), CalendarEventLinks.calendarBegin(
            CalendarAlarmEvent.buildKey(5, local(14, 9, 30)), local(14, 9, 30), false));
    }

    @Test
    public void tellsTheCalendarAppItIsAllDay() {
        final Intent intent = CalendarEventLinks.withTimes(new Intent(), utc(14), 0, true);
        assertTrue(intent.getBooleanExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, false));
        assertEquals(utc(14), intent.getLongExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, 0));
        assertEquals(utc(14) + DAY, intent.getLongExtra(CalendarContract.EXTRA_EVENT_END_TIME, 0));

        final Intent timed = CalendarEventLinks.withTimes(new Intent(), local(14, 9, 0), local(14, 10, 0), false);
        assertFalse(timed.hasExtra(CalendarContract.EXTRA_EVENT_ALL_DAY));
        assertEquals(local(14, 10, 0), timed.getLongExtra(CalendarContract.EXTRA_EVENT_END_TIME, 0));
    }

    @Test
    public void rowsSayAllDayUnderTheTime() {
        final Context context = ApplicationProvider.getApplicationContext();
        final TodayAlarms.Item allDay = new TodayAlarms.Item(local(14, 7, 0), "Alarm: Holiday", "", "Work",
            TodayAlarms.STATE_RINGS, 5, 0, 1, local(14, 7, 0), 0, "", CalendarAlarmEvent.buildKey(5, utc(14)), true);
        assertEquals("All day", TodayAlarms.span(context, allDay));

        final TodayAlarms.Item timed = new TodayAlarms.Item(local(14, 9, 0), "Stand-up", "", "Work",
            TodayAlarms.STATE_RINGS, 6, 0, 1, local(14, 9, 0), local(14, 9, 30));
        assertEquals("09:00–09:30", TodayAlarms.span(context, timed));
    }

    @Test
    public void aPastAllDayAlarmStillOpensItsEvent() {
        final TodayAlarms.Item rang = new TodayAlarms.Item(local(14, 7, 0), "Alarm: Holiday", "", "Work",
            TodayAlarms.STATE_RANG, 5, 0, 1, local(14, 7, 0), 0, "", CalendarAlarmEvent.buildKey(5, utc(14)), true);
        assertFalse(TodayAlarmTaps.isEventGone(rang));
        assertTrue(TodayAlarms.isAllDayKey(utc(14)));
        assertFalse(TodayAlarms.isAllDayKey(local(14, 9, 0)));
    }
}
