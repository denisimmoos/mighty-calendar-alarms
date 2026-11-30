// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static com.best.deskclock.mighty.calendar.AlarmSeriesTest.at;
import static com.best.deskclock.mighty.calendar.AlarmSeriesTest.context;
import static com.best.deskclock.mighty.calendar.AlarmSeriesTest.day;
import static com.best.deskclock.mighty.calendar.AlarmSeriesTest.days;
import static com.best.deskclock.mighty.calendar.AlarmSeriesTest.now;
import static com.best.deskclock.mighty.calendar.AlarmSeriesTest.series;
import static com.best.deskclock.mighty.calendar.AlarmSeriesTest.timed;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.ContentValues;
import android.provider.CalendarContract;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;

/** Combinations that do not fit every month or year: short months, leap years, clock changes, no alarm. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "en-rGB")
public class AlarmSeriesCombinationsTest {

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

    private static List<String> notes(AlarmSeries s, long now) {
        return s.notes(context(), now);
    }

    private static List<String> notes(AlarmSeries s) {
        return notes(s, now());
    }

    private static List<String> monthNames(AlarmSeries s) {
        final List<String> names = new ArrayList<>();
        for (AlarmSeries.Choice choice : s.choices(context(), AlarmSeries.Section.MONTH_NAME)) {
            names.add(choice.label().substring(0, 3));
        }
        return names;
    }

    @Test
    public void the31stSkipsShortMonths() {
        final AlarmSeries s = timed(series(AlarmSeries.HOW, 1, AlarmSeries.UNIT, AlarmSeries.MONTH,
            AlarmSeries.MONTH_DAY, 31));
        assertEquals(List.of("2026-12-31 09:00", "2027-01-31 09:00", "2027-03-31 09:00", "2027-05-31 09:00"),
            days(s.nextDates(now(), 4)));
        assertEquals(List.of("Months without a 31st are skipped: February, April, June, September and November. "
            + "Choose “last day” to ring in every month."), notes(s));
        // "Last day" rings in every month and needs no note.
        final AlarmSeries last = timed(series(AlarmSeries.HOW, 1, AlarmSeries.UNIT, AlarmSeries.MONTH,
            AlarmSeries.MONTH_DAY, AlarmSeries.LAST));
        assertEquals(List.of("2026-12-31 09:00", "2027-01-31 09:00", "2027-02-28 09:00", "2027-03-31 09:00"),
            days(last.nextDates(now(), 4)));
        assertTrue(notes(last).isEmpty());
        // A day every month has needs no note either, even with the 31st's note gone.
        assertTrue(notes(timed(series(AlarmSeries.HOW, 1, AlarmSeries.UNIT, AlarmSeries.MONTH,
            AlarmSeries.MONTH_DAY, 28))).isEmpty());
    }

    /** Denis: leap year included? Monthly on the 29th rings in February only in leap years. */
    @Test
    public void the29thInFebruaryOnlyInLeapYears() {
        final AlarmSeries s = timed(series(AlarmSeries.HOW, 1, AlarmSeries.UNIT, AlarmSeries.MONTH,
            AlarmSeries.MONTH_DAY, 29));
        assertEquals(List.of("2027-01-29 09:00", "2027-03-29 09:00"),
            days(s.nextDates(at(2027, Calendar.JANUARY, 1, 0, 0), 2)));
        assertEquals(List.of("2028-01-29 09:00", "2028-02-29 09:00", "2028-03-29 09:00"),
            days(s.nextDates(at(2028, Calendar.JANUARY, 1, 0, 0), 3)));
        assertTrue(notes(s).get(0).startsWith("Months without a 29th are skipped: February, except in leap years."));
        final AlarmSeries day30 = timed(series(AlarmSeries.HOW, 1, AlarmSeries.UNIT, AlarmSeries.MONTH,
            AlarmSeries.MONTH_DAY, 30));
        assertEquals(List.of("2028-01-30 09:00", "2028-03-30 09:00"),
            days(day30.nextDates(at(2028, Calendar.JANUARY, 1, 0, 0), 2)));
        assertTrue(notes(day30).get(0).startsWith("Months without a 30th are skipped: February."));
    }

    @Test
    public void yearly29FebruaryRingsInLeapYears() {
        final AlarmSeries s = timed(series(AlarmSeries.HOW, 1, AlarmSeries.UNIT, AlarmSeries.YEAR,
            AlarmSeries.MONTH_DAY, 29, AlarmSeries.MONTH_NAME, Calendar.FEBRUARY));
        assertEquals("FREQ=YEARLY;BYMONTH=2;BYMONTHDAY=29", s.rrule());
        assertEquals(List.of("2028-02-29 09:00", "2032-02-29 09:00", "2036-02-29 09:00"), days(s.nextDates(now(), 3)));
        assertEquals(List.of("29 February exists only in leap years: the alarm rings every 4 years."), notes(s));
        // The event starts on the first 29 February, so the calendar repeats from a leap year.
        final ContentValues event = s.eventValues(1, "Alarm: x", null, null, now()).get(0);
        assertEquals("2028-02-29 09:00", day(event.getAsLong(CalendarContract.Events.DTSTART)));

        // Every 2nd year from 2028: 2030 has no 29 February, 2032 does.
        final AlarmSeries every2 = timed(series(AlarmSeries.HOW, 2, AlarmSeries.UNIT, AlarmSeries.YEAR,
            AlarmSeries.MONTH_DAY, 29, AlarmSeries.MONTH_NAME, Calendar.FEBRUARY));
        assertEquals(List.of("2028-02-29 09:00", "2032-02-29 09:00"), days(every2.nextDates(now(), 2)));
        // Every 3rd year from 2028: the next leap year 12 years later.
        final AlarmSeries every3 = timed(series(AlarmSeries.HOW, 3, AlarmSeries.UNIT, AlarmSeries.YEAR,
            AlarmSeries.MONTH_DAY, 29, AlarmSeries.MONTH_NAME, Calendar.FEBRUARY));
        assertEquals(List.of("2028-02-29 09:00", "2040-02-29 09:00"), days(every3.nextDates(now(), 2)));
    }

    @Test
    public void once29FebruaryIsInTheNextLeapYear() {
        final AlarmSeries s = series(AlarmSeries.HOW, AlarmSeries.ON, AlarmSeries.MONTH_DAY, 29,
            AlarmSeries.MONTH_DAY, 1, AlarmSeries.MONTH_NAME, Calendar.FEBRUARY, AlarmSeries.TIME, 600,
            AlarmSeries.DURATION, 30, AlarmSeries.END, AlarmSeries.ONCE);
        // Each date once: 1 February next year, 29 February in 2028.
        assertEquals(List.of("2027-02-01 10:00", "2028-02-29 10:00"), days(s.nextDates(now(), 10)));
        assertEquals(2, s.eventValues(1, "Alarm: x", null, null, now()).size());
        assertEquals(List.of("29 February exists only in leap years: the alarm is in the next leap year."), notes(s));
        // Other dates "once" stay in the coming year.
        final AlarmSeries october = AlarmSeriesTest.octoberDates(AlarmSeries.ONCE);
        assertEquals(3, october.nextDates(now(), 10).size());
    }

    /** Days a month cannot have are not offered: 31 April, 30 February. */
    @Test
    public void monthsWithoutTheDayAreNotOffered() {
        final AlarmSeries day31 = series(AlarmSeries.HOW, AlarmSeries.ON, AlarmSeries.MONTH_DAY, 31);
        assertEquals(List.of("Jan", "Mar", "May", "Jul", "Aug", "Oct", "Dec"), monthNames(day31));
        final AlarmSeries day30 = series(AlarmSeries.HOW, 1, AlarmSeries.UNIT, AlarmSeries.YEAR,
            AlarmSeries.MONTH_DAY, 30);
        assertFalse(monthNames(day30).contains("Feb"));
        assertEquals(11, monthNames(day30).size());
        // 29 is in February (leap years); with another day all months fit.
        assertEquals(12, monthNames(series(AlarmSeries.HOW, AlarmSeries.ON, AlarmSeries.MONTH_DAY, 29)).size());
        assertEquals(12, monthNames(series(AlarmSeries.HOW, AlarmSeries.ON, AlarmSeries.MONTH_DAY, 31,
            AlarmSeries.MONTH_DAY, 7)).size());
    }

    @Test
    public void everyNthMonthWithShortMonths() {
        // Every 2nd month on the 31st from December: February, April and June have none.
        final AlarmSeries s = timed(series(AlarmSeries.HOW, 2, AlarmSeries.UNIT, AlarmSeries.MONTH,
            AlarmSeries.MONTH_DAY, 31));
        assertEquals(List.of("2026-12-31 09:00", "2027-08-31 09:00", "2027-10-31 09:00"), days(s.nextDates(now(), 3)));
        assertEquals("FREQ=MONTHLY;INTERVAL=2;BYMONTHDAY=31", s.rrule());
        assertEquals(1, notes(s).size());
        // Every 2nd month on the second-to-last day rings in every second month.
        final AlarmSeries secondLast = timed(series(AlarmSeries.HOW, 2, AlarmSeries.UNIT, AlarmSeries.MONTH,
            AlarmSeries.MONTH_DAY, AlarmSeries.SECOND_LAST));
        assertEquals(List.of("2026-12-30 09:00", "2027-02-27 09:00", "2027-04-29 09:00"),
            days(secondLast.nextDates(now(), 3)));
        assertTrue(notes(secondLast).isEmpty());
        // Every 3rd month on the second-to-last workday.
        final AlarmSeries workday = timed(series(AlarmSeries.HOW, 3, AlarmSeries.UNIT, AlarmSeries.MONTH,
            AlarmSeries.ORDINAL, AlarmSeries.SECOND_LAST, AlarmSeries.UNIT, AlarmSeries.WORKDAY));
        assertEquals("FREQ=MONTHLY;INTERVAL=3;BYDAY=MO,TU,WE,TH,FR;BYSETPOS=-2", workday.rrule());
        assertEquals(List.of("2026-12-30 09:00", "2027-03-30 09:00", "2027-06-29 09:00"),
            days(workday.nextDates(now(), 3)));
    }

    /** Ordinals 1 to 4 and last exist in every month: no note. */
    @Test
    public void fourthAndLastWeekdayAlwaysExist() {
        final AlarmSeries s = timed(series(AlarmSeries.HOW, 1, AlarmSeries.ORDINAL, 4, AlarmSeries.ORDINAL,
            AlarmSeries.LAST, AlarmSeries.UNIT, Calendar.FRIDAY));
        assertTrue(notes(s).isEmpty());
        // In a month with four Fridays the 4th is the last: one alarm, not two.
        // February 2027: 5, 12, 19, 26.
        final List<Long> dates = s.nextDates(at(2027, Calendar.FEBRUARY, 1, 0, 0), 3);
        assertEquals(List.of("2027-02-26 09:00", "2027-03-26 09:00"), days(dates).subList(0, 2));
    }

    @Test
    public void endBeforeTheFirstDateHasNoAlarm() {
        final AlarmSeries s = series(AlarmSeries.HOW, 1, AlarmSeries.ORDINAL, AlarmSeries.LAST,
            AlarmSeries.UNIT, Calendar.WEDNESDAY, AlarmSeries.TIME, 540, AlarmSeries.DURATION, 60);
        s.addUntil(at(2026, Calendar.DECEMBER, 5, 0, 0));
        assertTrue(s.isComplete());
        assertTrue(s.nextDates(now(), 5).isEmpty());
        assertFalse(s.ringsAtAll(now()));
        assertEquals(List.of("This series has no alarm: the end date comes before the first date, "
            + "or all dates are skipped."), notes(s));
        // Until today after today's time: nothing either.
        final AlarmSeries today = series(AlarmSeries.HOW, 1, AlarmSeries.UNIT, AlarmSeries.DAY,
            AlarmSeries.TIME, 540, AlarmSeries.DURATION, 60);
        today.addUntil(at(2026, Calendar.NOVEMBER, 30, 0, 0));
        assertFalse(today.ringsAtAll(now()));
    }

    @Test
    public void startAfterTheEndHasNoAlarm() {
        final AlarmSeries s = series(AlarmSeries.HOW, 1, AlarmSeries.UNIT, AlarmSeries.DAY,
            AlarmSeries.TIME, 540, AlarmSeries.DURATION, 60);
        s.addUntil(at(2026, Calendar.DECEMBER, 10, 0, 0));
        assertTrue(s.hasUntil());
        assertEquals(10, s.nextDates(now(), 20).size());
        s.setStart(at(2026, Calendar.DECEMBER, 8, 0, 0));
        assertEquals(List.of("2026-12-08 09:00", "2026-12-09 09:00", "2026-12-10 09:00"), days(s.nextDates(now(), 20)));
        // The pickers do not allow it; a series read from the calendar could still have it.
        s.setStart(at(2026, Calendar.DECEMBER, 11, 0, 0));
        assertFalse(s.ringsAtAll(now()));
        assertEquals(1, notes(s).size());
    }

    @Test
    public void allDatesSkippedHasNoAlarm() {
        final AlarmSeries s = series(AlarmSeries.HOW, AlarmSeries.ON, AlarmSeries.MONTH_DAY, 7,
            AlarmSeries.MONTH_NAME, Calendar.OCTOBER, AlarmSeries.TIME, 600, AlarmSeries.DURATION, 60,
            AlarmSeries.END, AlarmSeries.ONCE);
        s.toggleSkip(s.nextDates(now(), 1).get(0));
        assertFalse(s.ringsAtAll(now()));
        assertTrue(s.eventValues(1, "Alarm: x", null, null, now()).isEmpty());
    }

    @Test
    public void skippedDatesCountTowardTheTimes() {
        final AlarmSeries s = series(AlarmSeries.HOW, 1, AlarmSeries.UNIT, AlarmSeries.DAY,
            AlarmSeries.TIME, 540, AlarmSeries.DURATION, 60, AlarmSeries.END, 5);
        assertTrue(notes(s).isEmpty());
        s.toggleSkip(s.nextDates(now(), 1).get(0));
        // As in the calendar: COUNT counts the skipped date, so 4 alarms ring.
        assertEquals(4, s.nextDates(now(), 10).size());
        assertEquals(List.of("Skipped dates count toward the 5 times, so fewer alarms ring."), notes(s));
    }

    @Test
    public void skipsOfAnOldPatternAreDropped() {
        final AlarmSeries s = timed(series(AlarmSeries.HOW, 1, AlarmSeries.UNIT, AlarmSeries.DAY));
        s.toggleSkip(s.nextDates(now(), 1).get(0));
        s.pruneSkipped(now());
        assertEquals(1, s.skipped().size());
        // Another time: the skipped 09:00 date is gone.
        s.undo();
        s.undo();
        s.undo();
        s.pruneSkipped(now());
        assertEquals("kept while the series is being changed", 1, s.skipped().size());
        s.add(AlarmSeries.TIME, 600);
        s.add(AlarmSeries.DURATION, 60);
        s.add(AlarmSeries.END, AlarmSeries.FOREVER);
        s.pruneSkipped(now());
        assertTrue(s.skipped().isEmpty());
    }

    /** 02:30 does not exist on 28 March 2027 in Zurich: that day only, the alarm moves to 03:30. */
    @Test
    public void clockChange() {
        final long march = at(2027, Calendar.MARCH, 26, 12, 0);
        final AlarmSeries night = series(AlarmSeries.HOW, 1, AlarmSeries.UNIT, AlarmSeries.DAY,
            AlarmSeries.TIME, 150, AlarmSeries.DURATION, 30, AlarmSeries.END, AlarmSeries.FOREVER);
        assertEquals(List.of("2027-03-27 02:30", "2027-03-28 03:30", "2027-03-29 02:30", "2027-03-30 02:30"),
            days(night.nextDates(march, 4)));
        assertTrue(night.hitsClockChange(now()));
        assertEquals(List.of("On the day clocks go forward, 02:30 does not exist: that day the calendar moves "
            + "the alarm, usually an hour later."), notes(night));
        // 09:00 stays 09:00 on both sides of the change, and in autumn.
        final AlarmSeries morning = timed(series(AlarmSeries.HOW, 1, AlarmSeries.UNIT, AlarmSeries.DAY));
        assertEquals(List.of("2027-03-27 09:00", "2027-03-28 09:00", "2027-03-29 09:00"),
            days(morning.nextDates(march, 3)));
        final List<Long> autumn = morning.nextDates(at(2027, Calendar.OCTOBER, 30, 12, 0), 2);
        assertEquals(List.of("2027-10-31 09:00", "2027-11-01 09:00"), days(autumn));
        assertFalse(morning.hitsClockChange(now()));
        assertTrue(notes(morning).isEmpty());
        // A weekly 02:30 that is never on a Sunday never hits the change.
        assertFalse(series(AlarmSeries.HOW, 1, AlarmSeries.UNIT, Calendar.MONDAY, AlarmSeries.TIME, 150,
            AlarmSeries.DURATION, 30, AlarmSeries.END, AlarmSeries.FOREVER).hitsClockChange(now()));
    }

    /** All-day events have no length and no clock change. */
    @Test
    public void allDayHasNoLength() {
        final AlarmSeries s = series(AlarmSeries.HOW, 1, AlarmSeries.UNIT, AlarmSeries.DAY,
            AlarmSeries.TIME, AlarmSeries.ALL_DAY);
        assertFalse(s.nextSections().contains(AlarmSeries.Section.DURATION));
        s.add(AlarmSeries.ALARM_AT, 150);
        s.add(AlarmSeries.END, AlarmSeries.FOREVER);
        assertFalse(s.hasDuration());
        assertFalse(s.hitsClockChange(now()));
        final AlarmSeries once = series(AlarmSeries.HOW, AlarmSeries.ON, AlarmSeries.MONTH_DAY, 28,
            AlarmSeries.MONTH_NAME, Calendar.MARCH, AlarmSeries.TIME, AlarmSeries.ALL_DAY, AlarmSeries.ALARM_AT, 480,
            AlarmSeries.END, AlarmSeries.ONCE);
        final ContentValues event = once.eventValues(1, "Alarm: x", null, null, now()).get(0);
        // A whole day in UTC, also on the day of the clock change.
        assertEquals(86_400_000L, event.getAsLong(CalendarContract.Events.DTEND)
            - event.getAsLong(CalendarContract.Events.DTSTART));
    }

    /** Odd numbers and long rules still work: every 99th day, 999 times. */
    @Test
    public void largeNumbers() {
        final AlarmSeries s = series(AlarmSeries.HOW, AlarmSeries.MAX_INTERVAL, AlarmSeries.UNIT, AlarmSeries.DAY,
            AlarmSeries.TIME, 540, AlarmSeries.DURATION, 60, AlarmSeries.END, AlarmSeries.MAX_COUNT);
        assertEquals("FREQ=DAILY;INTERVAL=99;COUNT=999", s.rrule());
        final List<Long> dates = s.nextDates(now(), 3);
        assertEquals(99L * 86_400_000L, dates.get(1) - dates.get(0), 3_600_000L);
    }
}
