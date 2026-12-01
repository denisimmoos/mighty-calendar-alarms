// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.provider.CalendarContract;

import androidx.annotation.NonNull;
import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.provider.CalendarProfile;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/** The word board's series: sentence, next dates, calendar rule, events, editing and the new profile. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "en-rGB")
public class AlarmSeriesTest {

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

    /** Monday 30 Nov 2026, 19:30. */
    static long now() {
        return at(2026, Calendar.NOVEMBER, 30, 19, 30);
    }

    static long at(int year, int month, int day, int hour, int minute) {
        final Calendar c = Calendar.getInstance();
        c.clear();
        c.set(year, month, day, hour, minute);
        return c.getTimeInMillis();
    }

    static String day(long millis) {
        final Calendar c = Calendar.getInstance();
        c.setTimeInMillis(millis);
        return String.format(Locale.ROOT, "%04d-%02d-%02d %02d:%02d", c.get(Calendar.YEAR),
            c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH), c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE));
    }

    static List<String> days(List<Long> dates) {
        final List<String> texts = new ArrayList<>();
        for (long date : dates) {
            texts.add(day(date));
        }
        return texts;
    }

    static Application context() {
        return ApplicationProvider.getApplicationContext();
    }

    /** A series from words: pairs of type and value. */
    static AlarmSeries series(int... words) {
        final AlarmSeries s = new AlarmSeries();
        for (int i = 0; i + 1 < words.length; i += 2) {
            s.add(words[i], words[i + 1]);
        }
        return s;
    }

    /** Adds 09:00, 1 h, forever. */
    static AlarmSeries timed(AlarmSeries s) {
        s.add(AlarmSeries.TIME, 9 * 60);
        s.add(AlarmSeries.DURATION, 60);
        s.add(AlarmSeries.END, AlarmSeries.FOREVER);
        return s;
    }

    static AlarmSeries lastWednesday() {
        return timed(series(AlarmSeries.HOW, 1, AlarmSeries.ORDINAL, AlarmSeries.LAST,
            AlarmSeries.UNIT, Calendar.WEDNESDAY));
    }

    static AlarmSeries octoberDates(int end) {
        final AlarmSeries s = series(AlarmSeries.HOW, AlarmSeries.ON, AlarmSeries.MONTH_DAY, 12,
            AlarmSeries.MONTH_DAY, 7, AlarmSeries.MONTH_DAY, 9, AlarmSeries.MONTH_NAME, Calendar.OCTOBER,
            AlarmSeries.TIME, 9 * 60 + 30, AlarmSeries.DURATION, 60);
        s.add(AlarmSeries.END, end);
        return s;
    }

    @Test
    public void lastWednesdayOfTheMonth() {
        final AlarmSeries s = lastWednesday();
        assertEquals("Every last Wednesday of the month at 09:00 for 1 h, forever", s.sentence(context()));
        assertEquals("FREQ=MONTHLY;BYDAY=-1WE", s.rrule());
        assertEquals(List.of("2026-12-30 09:00", "2027-01-27 09:00", "2027-02-24 09:00"),
            days(s.nextDates(now(), 3)));
    }

    /** Denis: "every 27th of each month" must be easy: Every, then 27. */
    @Test
    public void every27thRightAfterEvery() {
        final AlarmSeries s = series(AlarmSeries.HOW, 1);
        assertTrue(s.nextSections().contains(AlarmSeries.Section.DAY_NUMBERS));
        AlarmSeries.Choice day27 = null;
        for (AlarmSeries.Choice choice : s.choices(context(), AlarmSeries.Section.DAY_NUMBERS)) {
            if (choice.label().equals("27th")) {
                day27 = choice;
            }
        }
        assertNotNull(day27);
        for (AlarmSeries.Word word : day27.words()) {
            s.add(word.type(), word.value());
        }
        timed(s);
        assertEquals("Every month on the 27th at 09:00 for 1 h, forever", s.sentence(context()));
        assertEquals("FREQ=MONTHLY;BYMONTHDAY=27", s.rrule());
        assertEquals(List.of("2026-12-27 09:00", "2027-01-27 09:00"), days(s.nextDates(now(), 2)));
    }

    @Test
    public void everyNWithAnyNumber() {
        final AlarmSeries days = timed(series(AlarmSeries.HOW, 3, AlarmSeries.UNIT, AlarmSeries.DAY));
        assertEquals("Every 3rd day at 09:00 for 1 h, forever", days.sentence(context()));
        assertEquals("FREQ=DAILY;INTERVAL=3", days.rrule());
        assertEquals(List.of("2026-12-01 09:00", "2026-12-04 09:00", "2026-12-07 09:00"),
            days(days.nextDates(now(), 3)));

        final AlarmSeries weeks = timed(series(AlarmSeries.HOW, 4, AlarmSeries.UNIT, AlarmSeries.WEEK,
            AlarmSeries.UNIT, Calendar.FRIDAY, AlarmSeries.UNIT, Calendar.MONDAY));
        assertEquals("Every 4th week on Monday and Friday at 09:00 for 1 h, forever", weeks.sentence(context()));
        assertEquals("FREQ=WEEKLY;INTERVAL=4;BYDAY=MO,FR;WKST=MO", weeks.rrule());
        // The series starts this week (Monday 30 Nov already passed at 19:30): Friday 4 Dec, then 4 weeks on.
        assertEquals(List.of("2026-12-04 09:00", "2026-12-28 09:00", "2027-01-01 09:00"),
            days(weeks.nextDates(now(), 3)));

        final AlarmSeries months = timed(series(AlarmSeries.HOW, 2, AlarmSeries.UNIT, AlarmSeries.MONTH,
            AlarmSeries.MONTH_DAY, 15));
        assertEquals("Every 2nd month on the 15th at 09:00 for 1 h, forever", months.sentence(context()));
        assertEquals("FREQ=MONTHLY;INTERVAL=2;BYMONTHDAY=15", months.rrule());
        assertEquals(List.of("2026-12-15 09:00", "2027-02-15 09:00"), days(months.nextDates(now(), 2)));

        final AlarmSeries twelve = timed(series(AlarmSeries.HOW, 12, AlarmSeries.UNIT, AlarmSeries.DAY));
        assertEquals("Every 12th day at 09:00 for 1 h, forever", twelve.sentence(context()));
    }

    @Test
    public void severalWeekdays() {
        final AlarmSeries s = timed(series(AlarmSeries.HOW, 1, AlarmSeries.UNIT, Calendar.FRIDAY,
            AlarmSeries.UNIT, Calendar.MONDAY, AlarmSeries.UNIT, Calendar.WEDNESDAY));
        assertEquals("Every Monday, Wednesday and Friday at 09:00 for 1 h, forever", s.sentence(context()));
        assertEquals("FREQ=WEEKLY;BYDAY=MO,WE,FR", s.rrule());
        assertEquals(List.of("2026-12-02 09:00", "2026-12-04 09:00", "2026-12-07 09:00"), days(s.nextDates(now(), 3)));
    }

    @Test
    public void lastAndSecondToLastDay() {
        final AlarmSeries s = timed(series(AlarmSeries.HOW, 1, AlarmSeries.UNIT, AlarmSeries.MONTH,
            AlarmSeries.MONTH_DAY, AlarmSeries.LAST, AlarmSeries.MONTH_DAY, AlarmSeries.SECOND_LAST));
        assertEquals("Every month on the second-to-last day and last day at 09:00 for 1 h, forever",
            s.sentence(context()));
        assertEquals("FREQ=MONTHLY;BYMONTHDAY=-2,-1", s.rrule());
        assertEquals(List.of("2026-12-30 09:00", "2026-12-31 09:00", "2027-01-30 09:00"), days(s.nextDates(now(), 3)));

        final AlarmSeries workday = timed(series(AlarmSeries.HOW, 1, AlarmSeries.ORDINAL, AlarmSeries.SECOND_LAST,
            AlarmSeries.UNIT, AlarmSeries.WORKDAY));
        assertEquals("FREQ=MONTHLY;BYDAY=MO,TU,WE,TH,FR;BYSETPOS=-2", workday.rrule());
        // December 2026: the last workday is Thursday 31, the one before Wednesday 30.
        assertEquals("2026-12-30 09:00", day(workday.nextDates(now(), 1).get(0)));
    }

    @Test
    public void firstAndThirdTuesday() {
        final AlarmSeries s = timed(series(AlarmSeries.HOW, 1, AlarmSeries.ORDINAL, 3, AlarmSeries.ORDINAL, 1,
            AlarmSeries.UNIT, Calendar.TUESDAY));
        assertEquals("Every first and third Tuesday of the month at 09:00 for 1 h, forever", s.sentence(context()));
        assertEquals("FREQ=MONTHLY;BYDAY=1TU,3TU", s.rrule());
        assertEquals(List.of("2026-12-01 09:00", "2026-12-15 09:00", "2027-01-05 09:00", "2027-01-19 09:00"),
            days(s.nextDates(now(), 4)));

        final AlarmSeries everySecond = timed(series(AlarmSeries.HOW, 2, AlarmSeries.UNIT, AlarmSeries.MONTH,
            AlarmSeries.ORDINAL, AlarmSeries.LAST, AlarmSeries.UNIT, Calendar.FRIDAY));
        assertEquals("Every 2nd month on the last Friday at 09:00 for 1 h, forever", everySecond.sentence(context()));
        assertEquals("FREQ=MONTHLY;INTERVAL=2;BYDAY=-1FR", everySecond.rrule());
        assertEquals(List.of("2026-12-25 09:00", "2027-02-26 09:00"), days(everySecond.nextDates(now(), 2)));
    }

    @Test
    public void workdaysAreMondayToFriday() {
        final AlarmSeries s = timed(series(AlarmSeries.HOW, 1, AlarmSeries.UNIT, AlarmSeries.WORKDAY));
        assertEquals("FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR", s.rrule());
        boolean offered = false;
        for (AlarmSeries.Choice choice : series(AlarmSeries.HOW, 1).choices(context(), AlarmSeries.Section.UNIT)) {
            offered |= choice.label().equals("workday (Mon–Fri)");
        }
        assertTrue(offered);
    }

    @Test
    public void yearlyByDate() {
        final AlarmSeries s = timed(series(AlarmSeries.HOW, 1, AlarmSeries.UNIT, AlarmSeries.YEAR,
            AlarmSeries.MONTH_DAY, 27, AlarmSeries.MONTH_NAME, Calendar.MARCH));
        assertEquals("Every year on the 27th of March at 09:00 for 1 h, forever", s.sentence(context()));
        assertEquals("FREQ=YEARLY;BYMONTH=3;BYMONTHDAY=27", s.rrule());
        assertEquals(List.of("2027-03-27 09:00", "2028-03-27 09:00"), days(s.nextDates(now(), 2)));
    }

    @Test
    public void setDatesOnceAreSeparateEvents() {
        final AlarmSeries s = octoberDates(AlarmSeries.ONCE);
        assertEquals("On the 7th, 9th and 12th of October at 09:30 for 1 h, once", s.sentence(context()));
        assertTrue(s.isSingleDates());
        assertEquals("", s.rrule());
        final List<ContentValues> events = s.eventValues(5, "Alarm: Dentist", "Bring card", "Main street 1", now());
        assertEquals(3, events.size());
        final ContentValues first = events.get(0);
        assertEquals("2027-10-07 09:30", day(first.getAsLong(CalendarContract.Events.DTSTART)));
        assertEquals(first.getAsLong(CalendarContract.Events.DTSTART) + 3_600_000L,
            (long) first.getAsLong(CalendarContract.Events.DTEND));
        assertNull(first.get(CalendarContract.Events.RRULE));
        assertEquals("Alarm: Dentist", first.getAsString(CalendarContract.Events.TITLE));
        assertEquals("Bring card", first.getAsString(CalendarContract.Events.DESCRIPTION));
        assertEquals("Main street 1", first.getAsString(CalendarContract.Events.EVENT_LOCATION));
        assertEquals(5L, (long) first.getAsLong(CalendarContract.Events.CALENDAR_ID));
        assertEquals("Europe/Zurich", first.getAsString(CalendarContract.Events.EVENT_TIMEZONE));
    }

    @Test
    public void setDatesEveryYear() {
        final AlarmSeries s = octoberDates(AlarmSeries.YEARLY);
        assertEquals("FREQ=YEARLY;BYMONTH=10;BYMONTHDAY=7,9,12", s.rrule());
        final List<ContentValues> events = s.eventValues(5, "Alarm: Dentist", null, null, now());
        assertEquals(1, events.size());
        assertEquals("PT60M", events.get(0).getAsString(CalendarContract.Events.DURATION));
        assertNull(events.get(0).get(CalendarContract.Events.DTEND));
    }

    @Test
    public void allDayEvents() {
        final AlarmSeries s = series(AlarmSeries.HOW, 1, AlarmSeries.UNIT, Calendar.MONDAY);
        assertTrue(s.nextSections().contains(AlarmSeries.Section.TIME));
        s.add(AlarmSeries.TIME, AlarmSeries.ALL_DAY);
        assertEquals(List.of(AlarmSeries.Section.ALARM_AT), s.nextSections());
        s.add(AlarmSeries.ALARM_AT, 7 * 60);
        assertEquals(List.of(AlarmSeries.Section.END), s.nextSections());
        s.add(AlarmSeries.END, 5);
        assertEquals("Every Monday as an all-day event (alarm at 07:00), 5 times", s.sentence(context()));
        assertEquals("FREQ=WEEKLY;BYDAY=MO;COUNT=5", s.rrule());
        // Today is a Monday: all day today still counts.
        assertEquals("2026-11-30 00:00", day(s.nextDates(now(), 1).get(0)));
        final ContentValues event = s.eventValues(5, "Alarm: Gym", null, null, now()).get(0);
        assertEquals(1, (int) event.getAsInteger(CalendarContract.Events.ALL_DAY));
        assertEquals("UTC", event.getAsString(CalendarContract.Events.EVENT_TIMEZONE));
        assertEquals("P1D", event.getAsString(CalendarContract.Events.DURATION));
        final Calendar utc = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        utc.clear();
        utc.set(2026, Calendar.NOVEMBER, 30);
        assertEquals(utc.getTimeInMillis(), (long) event.getAsLong(CalendarContract.Events.DTSTART));
    }

    /** Denis: "How long?" needs any length. */
    @Test
    public void customLengthAndCount() {
        final AlarmSeries s = series(AlarmSeries.HOW, 1, AlarmSeries.UNIT, AlarmSeries.DAY, AlarmSeries.TIME, 8 * 60,
            AlarmSeries.DURATION, 90, AlarmSeries.END, 12);
        assertEquals("Every day at 08:00 for 1 h 30 min, 12 times", s.sentence(context()));
        assertEquals("FREQ=DAILY;COUNT=12", s.rrule());
        assertEquals(12, s.nextDates(now(), 100).size());
        assertEquals("PT90M", s.eventValues(1, "Alarm: x", null, null, now()).get(0)
            .getAsString(CalendarContract.Events.DURATION));
    }

    @Test
    public void untilEndsTheRuleOnThatDay() {
        final AlarmSeries s = series(AlarmSeries.HOW, 1, AlarmSeries.UNIT, AlarmSeries.WORKDAY,
            AlarmSeries.TIME, 6 * 60, AlarmSeries.DURATION, 15);
        s.addUntil(at(2026, Calendar.DECEMBER, 4, 0, 0));
        assertEquals("FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR;UNTIL=20261204T225959Z", s.rrule());
        // Tuesday to Friday.
        assertEquals(4, s.nextDates(now(), 20).size());
    }

    @Test
    public void startDateAndSkippedDates() {
        final AlarmSeries s = lastWednesday();
        s.setStart(at(2027, Calendar.MARCH, 1, 0, 0));
        final long march = s.nextDates(now(), 1).get(0);
        assertEquals("2027-03-31 09:00", day(march));
        s.toggleSkip(march);
        assertEquals("2027-04-28 09:00", day(s.nextDates(now(), 1).get(0)));
        assertEquals(march, (long) s.nextDates(now(), 1, true).get(0));
        final ContentValues event = s.eventValues(1, "Alarm: x", null, null, now()).get(0);
        // The series begins on its first date, which is skipped.
        assertEquals(march, (long) event.getAsLong(CalendarContract.Events.DTSTART));
        assertEquals("20270331T070000Z", event.getAsString(CalendarContract.Events.EXDATE));
        s.toggleSkip(march);
        assertFalse(s.isSkipped(march));
    }

    @Test
    public void boardOffersOnlyWhatFits() {
        final AlarmSeries s = new AlarmSeries();
        assertEquals(List.of(AlarmSeries.Section.HOW), s.nextSections());
        s.add(AlarmSeries.HOW, 1);
        assertTrue(s.nextSections().containsAll(List.of(AlarmSeries.Section.UNIT,
            AlarmSeries.Section.DAY_NUMBERS, AlarmSeries.Section.ORDINAL)));
        s.add(AlarmSeries.UNIT, Calendar.MONDAY);
        assertTrue(s.nextSections().containsAll(List.of(AlarmSeries.Section.MORE_WEEKDAYS, AlarmSeries.Section.TIME)));
        for (AlarmSeries.Choice choice : s.choices(context(), AlarmSeries.Section.MORE_WEEKDAYS)) {
            assertFalse(choice.words().get(0).value() == Calendar.MONDAY);
        }
        s.undo();
        s.undo();
        assertTrue(s.isEmpty());
        s.add(AlarmSeries.HOW, 2);
        assertFalse(s.nextSections().contains(AlarmSeries.Section.DAY_NUMBERS));
        s.add(AlarmSeries.UNIT, AlarmSeries.MONTH);
        assertTrue(s.nextSections().containsAll(List.of(AlarmSeries.Section.MONTH_DAYS, AlarmSeries.Section.ORDINAL)));
        s.add(AlarmSeries.ORDINAL, 1);
        assertTrue(s.nextSections().containsAll(List.of(AlarmSeries.Section.MORE_ORDINALS,
            AlarmSeries.Section.ORDINAL_UNIT)));
        s.clear();
        s.add(AlarmSeries.HOW, AlarmSeries.ON);
        s.add(AlarmSeries.MONTH_DAY, 7);
        assertTrue(s.nextSections().containsAll(List.of(AlarmSeries.Section.MORE_MONTH_DAYS,
            AlarmSeries.Section.MONTH_NAME)));
    }

    @Test
    @Config(qualifiers = "de")
    public void germanSentences() {
        assertEquals("Jeden letzten Mittwoch im Monat um 09:00 für 1 Std., unbegrenzt",
            lastWednesday().sentence(context()));
        assertEquals("Am 7., 9. und 12. Oktober um 09:30 für 1 Std., einmalig",
            octoberDates(AlarmSeries.ONCE).sentence(context()));
        assertEquals("Jeden Monat am 27. um 09:00 für 1 Std., unbegrenzt", timed(series(AlarmSeries.HOW, 1,
            AlarmSeries.UNIT, AlarmSeries.MONTH, AlarmSeries.MONTH_DAY, 27)).sentence(context()));
        assertEquals("Jede 4. Woche am Montag um 09:00 für 1 Std., unbegrenzt", timed(series(AlarmSeries.HOW, 4,
            AlarmSeries.UNIT, AlarmSeries.WEEK, AlarmSeries.UNIT, Calendar.MONDAY)).sentence(context()));
        assertEquals("Jedes Jahr am 27. März um 09:00 für 1 Std., unbegrenzt", timed(series(AlarmSeries.HOW, 1,
            AlarmSeries.UNIT, AlarmSeries.YEAR, AlarmSeries.MONTH_DAY, 27, AlarmSeries.MONTH_NAME,
            Calendar.MARCH)).sentence(context()));
        assertEquals("Jeden ersten und dritten Dienstag im Monat um 09:00 für 1 Std., unbegrenzt",
            timed(series(AlarmSeries.HOW, 1, AlarmSeries.ORDINAL, 1, AlarmSeries.ORDINAL, 3,
                AlarmSeries.UNIT, Calendar.TUESDAY)).sentence(context()));
        assertEquals("Jeden Monat am vorletzten Tag um 09:00 für 1 Std. 30 Min., 12-mal",
            series(AlarmSeries.HOW, 1, AlarmSeries.UNIT, AlarmSeries.MONTH, AlarmSeries.MONTH_DAY,
                AlarmSeries.SECOND_LAST, AlarmSeries.TIME, 540, AlarmSeries.DURATION, 90, AlarmSeries.END, 12)
                .sentence(context()));
    }

    // Reading back

    /** Every kind of series the board makes can be opened again and gives the same rule and dates. */
    @Test
    public void rulesReadBack() {
        final List<AlarmSeries> all = List.of(
            lastWednesday(),
            timed(series(AlarmSeries.HOW, 3, AlarmSeries.UNIT, AlarmSeries.DAY)),
            timed(series(AlarmSeries.HOW, 1, AlarmSeries.UNIT, AlarmSeries.WORKDAY)),
            timed(series(AlarmSeries.HOW, 1, AlarmSeries.UNIT, Calendar.MONDAY, AlarmSeries.UNIT, Calendar.FRIDAY)),
            timed(series(AlarmSeries.HOW, 4, AlarmSeries.UNIT, AlarmSeries.WEEK, AlarmSeries.UNIT, Calendar.FRIDAY)),
            timed(series(AlarmSeries.HOW, 1, AlarmSeries.UNIT, AlarmSeries.MONTH, AlarmSeries.MONTH_DAY, 27,
                AlarmSeries.MONTH_DAY, AlarmSeries.LAST)),
            timed(series(AlarmSeries.HOW, 2, AlarmSeries.UNIT, AlarmSeries.MONTH, AlarmSeries.ORDINAL, 1,
                AlarmSeries.ORDINAL, 3, AlarmSeries.UNIT, Calendar.TUESDAY)),
            timed(series(AlarmSeries.HOW, 1, AlarmSeries.ORDINAL, AlarmSeries.SECOND_LAST,
                AlarmSeries.UNIT, AlarmSeries.WORKDAY)),
            timed(series(AlarmSeries.HOW, 1, AlarmSeries.UNIT, AlarmSeries.YEAR, AlarmSeries.MONTH_DAY, 27,
                AlarmSeries.MONTH_NAME, Calendar.MARCH)),
            octoberDates(AlarmSeries.YEARLY),
            series(AlarmSeries.HOW, 1, AlarmSeries.UNIT, AlarmSeries.DAY, AlarmSeries.TIME, 480,
                AlarmSeries.DURATION, 90, AlarmSeries.END, 12));
        for (AlarmSeries s : all) {
            final ContentValues event = s.eventValues(1, "Alarm: x", null, null, now()).get(0);
            final AlarmSeries back = AlarmSeries.fromEvent(event.getAsString(CalendarContract.Events.RRULE),
                event.getAsLong(CalendarContract.Events.DTSTART), event.getAsString(CalendarContract.Events.DURATION),
                false, null);
            assertNotNull(s.rrule(), back);
            assertEquals(s.rrule(), back.rrule());
            assertEquals(s.rrule(), days(s.nextDates(now(), 5)), days(back.nextDates(now(), 5)));
            assertEquals(s.durationMinutes(), back.durationMinutes());
            assertEquals(s.timeMinutes(), back.timeMinutes());
        }
    }

    @Test
    public void untilAllDayAndSkipsReadBack() {
        final AlarmSeries s = series(AlarmSeries.HOW, 1, AlarmSeries.UNIT, Calendar.MONDAY,
            AlarmSeries.TIME, AlarmSeries.ALL_DAY, AlarmSeries.ALARM_AT, 480);
        s.addUntil(at(2027, Calendar.JANUARY, 31, 0, 0));
        s.toggleSkip(at(2026, Calendar.DECEMBER, 7, 0, 0));
        final ContentValues event = s.eventValues(1, "Alarm: x", null, null, now()).get(0);
        assertEquals("FREQ=WEEKLY;BYDAY=MO;UNTIL=20270131", event.getAsString(CalendarContract.Events.RRULE));
        final AlarmSeries back = AlarmSeries.fromEvent(event.getAsString(CalendarContract.Events.RRULE),
            event.getAsLong(CalendarContract.Events.DTSTART), "P1D", true,
            event.getAsString(CalendarContract.Events.EXDATE));
        assertNotNull(back);
        assertTrue(back.isAllDay());
        assertEquals(s.rrule(), back.rrule());
        assertEquals(s.skipped(), back.skipped());
        assertEquals(days(s.nextDates(now(), 10)), days(back.nextDates(now(), 10)));
    }

    @Test
    public void rulesTheBoardCannotShow() {
        assertNull(AlarmSeries.fromEvent("FREQ=MONTHLY;BYDAY=MO,TU", now(), "PT1H", false, null));
        assertNull(AlarmSeries.fromEvent("FREQ=DAILY;BYHOUR=9", now(), "PT1H", false, null));
        assertNull(AlarmSeries.fromEvent("FREQ=MONTHLY;BYDAY=1MO,3TU", now(), "PT1H", false, null));
        assertNull(AlarmSeries.fromEvent("FREQ=HOURLY", now(), "PT1H", false, null));
        assertNull(AlarmSeries.fromEvent("", now(), "PT1H", false, null));
        // A plain weekly series repeats on the weekday it starts.
        final AlarmSeries weekly = AlarmSeries.fromEvent("FREQ=WEEKLY", at(2026, Calendar.DECEMBER, 3, 10, 0),
            "P3600S", false, null);
        assertNotNull(weekly);
        assertEquals("Every Thursday at 10:00 for 1 h, forever", weekly.sentence(context()));
    }

    @Test
    public void durations() {
        assertEquals(60, AlarmSeries.parseDurationMinutes("PT1H"));
        assertEquals(90, AlarmSeries.parseDurationMinutes("PT1H30M"));
        assertEquals(60, AlarmSeries.parseDurationMinutes("P3600S"));
        assertEquals(1440, AlarmSeries.parseDurationMinutes("P1D"));
        assertEquals(0, AlarmSeries.parseDurationMinutes("junk"));
    }

    @Test
    public void wordsSurviveRotation() {
        final AlarmSeries s = lastWednesday();
        s.setStart(at(2027, Calendar.JANUARY, 1, 0, 0));
        s.toggleSkip(at(2027, Calendar.JANUARY, 27, 9, 0));
        final AlarmSeries copy = new AlarmSeries();
        copy.restore(s.toArray(), s.until(), s.start(), s.skippedArray());
        assertEquals(s.words(), copy.words());
        assertEquals(s.skipped(), copy.skipped());
        assertEquals(days(s.nextDates(now(), 3)), days(copy.nextDates(now(), 3)));
    }

    @Test
    public void profileRegexAndName() {
        assertEquals("^Alarm: Team review$", AlarmSeries.profileRegex("  Alarm: Team review "));
        assertTrue("Alarm: 1+1 (test)?".matches(AlarmSeries.profileRegex("Alarm: 1+1 (test)?")));
        assertFalse("Alarm: 11 test".matches(AlarmSeries.profileRegex("Alarm: 1+1 (test)?")));
        assertEquals("Team review", AlarmSeries.profileName("Alarm: Team review"));
        assertEquals("Dentist", AlarmSeries.profileName("Dentist"));
    }

    // Creating and saving

    static final List<ContentValues> INSERTED = new ArrayList<>();
    /** More repeating events for the series list. */
    static final List<Object[]> EXTRA_SERIES = new ArrayList<>();
    static final List<String> UPDATED = new ArrayList<>();
    static final List<ContentValues> UPDATES = new ArrayList<>();

    /** Takes the new and changed events and holds one repeating event. */
    public static final class Provider extends ContentProvider {
        @Override
        public boolean onCreate() {
            return true;
        }

        @Override
        public Cursor query(@NonNull Uri uri, String[] projection, String selection, String[] args, String sort) {
            final MatrixCursor cursor = new MatrixCursor(projection == null ? new String[]{"_id"} : projection);
            if (uri.getPathSegments().get(0).equals("events") && projection != null && projection.length == 11) {
                cursor.addRow(new Object[]{42L, 1L, "Alarm: Team review", "FREQ=MONTHLY;BYDAY=-1WE",
                    at(2026, Calendar.JANUARY, 28, 9, 0), "PT60M", 0, "Room booked", "Room 5", null, null});
                for (Object[] row : EXTRA_SERIES) {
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
            INSERTED.add(values);
            return Uri.withAppendedPath(uri, String.valueOf(100 + INSERTED.size()));
        }

        @Override
        public int delete(@NonNull Uri uri, String selection, String[] args) {
            return 0;
        }

        @Override
        public int update(@NonNull Uri uri, ContentValues values, String selection, String[] args) {
            UPDATED.add(uri.getLastPathSegment());
            UPDATES.add(values);
            return 1;
        }
    }

    static void setUpProvider() {
        INSERTED.clear();
        EXTRA_SERIES.clear();
        UPDATED.clear();
        UPDATES.clear();
        org.robolectric.Shadows.shadowOf(context()).grantPermissions(android.Manifest.permission.READ_CALENDAR,
            android.Manifest.permission.WRITE_CALENDAR);
        Robolectric.setupContentProvider(Provider.class, CalendarContract.AUTHORITY);
    }

    private static final DeviceCalendars.CalendarInfo FAMILY =
        new DeviceCalendars.CalendarInfo(5, "name@example.com", "com.google", "Family", 0, true);

    @Test
    public void createAddsEventsAndMatchingProfile() {
        setUpProvider();
        final AlarmSeries s = octoberDates(AlarmSeries.ONCE);
        final long id = AlarmSeriesActivity.createNow(context(), s.eventValues(5, "Alarm: Dentist", null, null, now()),
            FAMILY, "Alarm: Dentist", AlarmSeries.profileRegex("Alarm: Dentist"), null,
            new AlarmSeriesActivity.ProfileSettings(10, -1));
        assertEquals(3, INSERTED.size());
        final CalendarProfile profile = CalendarProfile.getProfile(context().getContentResolver(), id);
        assertNotNull(profile);
        assertEquals("Dentist", profile.name);
        assertEquals("^Alarm: Dentist$", profile.titleRegex);
        assertEquals(5, profile.calendarId);
        assertEquals("Family", profile.calendarName);
        assertTrue(profile.offsetEnabled);
        assertEquals(10, profile.offsetMinutes);
        assertTrue(profile.compileFilter().matches("Alarm: Dentist", null, null));
        assertFalse(profile.compileFilter().matches("Alarm: Dentist 2", null, null));
    }

    @Test
    public void createAllDayProfileRingsAtTheChosenTime() {
        setUpProvider();
        final AlarmSeries s = series(AlarmSeries.HOW, 1, AlarmSeries.UNIT, Calendar.MONDAY,
            AlarmSeries.TIME, AlarmSeries.ALL_DAY, AlarmSeries.ALARM_AT, 420, AlarmSeries.END, AlarmSeries.FOREVER);
        final long id = AlarmSeriesActivity.createNow(context(), s.eventValues(5, "Alarm: Gym", null, null, now()),
            FAMILY, "Alarm: Gym", "^Alarm: Gym$", null, new AlarmSeriesActivity.ProfileSettings(0, 420));
        final CalendarProfile profile = CalendarProfile.getProfile(context().getContentResolver(), id);
        assertEquals(420, profile.allDayMinutes);
        assertFalse(profile.offsetEnabled);
    }

    @Test
    public void createWithExistingProfileOnlyAddsEvents() {
        setUpProvider();
        final CalendarProfile work = new CalendarProfile();
        work.name = "Work";
        work.calendarId = 5;
        work.titleRegex = "^Alarm:";
        work.addProfile(context().getContentResolver());
        final int before = CalendarProfile.getProfiles(context().getContentResolver()).size();
        final long id = AlarmSeriesActivity.createNow(context(),
            lastWednesday().eventValues(5, "Alarm: Team review", null, null, now()),
            FAMILY, "Alarm: Team review", "^Alarm: Team review$", work, new AlarmSeriesActivity.ProfileSettings(0, -1));
        assertEquals(work.id, id);
        assertEquals(1, INSERTED.size());
        assertEquals(before, CalendarProfile.getProfiles(context().getContentResolver()).size());
    }

    /** A series that already began keeps its past: it ends yesterday, the change is a new event. */
    @Test
    public void saveKeepsThePast() {
        setUpProvider();
        final ContentValues changed = timed(series(AlarmSeries.HOW, 1, AlarmSeries.ORDINAL, 1,
            AlarmSeries.UNIT, Calendar.WEDNESDAY)).eventValues(1, "Alarm: Team review", null, null, now()).get(0);
        final long oldStart = at(2026, Calendar.JANUARY, 28, 9, 0);
        assertTrue(AlarmSeriesActivity.saveNow(context(), 42, oldStart, "FREQ=MONTHLY;BYDAY=-1WE;COUNT=20", false,
            changed, now()));
        assertEquals(List.of("42"), UPDATED);
        // Ends just before now, so today's past dates stay in the old series.
        assertEquals("FREQ=MONTHLY;BYDAY=-1WE;UNTIL=20261130T182959Z",
            UPDATES.get(0).getAsString(CalendarContract.Events.RRULE));
        assertEquals(oldStart, (long) UPDATES.get(0).getAsLong(CalendarContract.Events.DTSTART));
        assertEquals(1, INSERTED.size());
        assertEquals("FREQ=MONTHLY;BYDAY=1WE", INSERTED.get(0).getAsString(CalendarContract.Events.RRULE));
    }

    @Test
    public void saveChangesAFutureSeriesInPlace() {
        setUpProvider();
        final ContentValues changed = lastWednesday().eventValues(1, "Alarm: Team review", null, null, now()).get(0);
        assertTrue(AlarmSeriesActivity.saveNow(context(), 42, at(2027, Calendar.JANUARY, 1, 9, 0),
            "FREQ=WEEKLY", false, changed, now()));
        assertEquals(List.of("42"), UPDATED);
        assertEquals("FREQ=MONTHLY;BYDAY=-1WE", UPDATES.get(0).getAsString(CalendarContract.Events.RRULE));
        assertTrue(INSERTED.isEmpty());
    }

    /** Review 2026-12-01: editing a series into single dates kept only the first date. */
    @Test
    public void saveIntoSingleDatesKeepsEveryDate() {
        setUpProvider();
        final List<ContentValues> dates = octoberDates(AlarmSeries.ONCE).eventValues(1, "Alarm: Dentist", null, null, now());
        assertEquals(3, dates.size());
        assertTrue(AlarmSeriesActivity.saveNow(context(), 42, at(2027, Calendar.JANUARY, 1, 9, 0),
            "FREQ=WEEKLY", false, dates, now()));
        assertEquals(List.of("42"), UPDATED);
        assertTrue(UPDATES.get(0).containsKey(CalendarContract.Events.RRULE));
        assertNull(UPDATES.get(0).get(CalendarContract.Events.RRULE));
        assertNull(UPDATES.get(0).get(CalendarContract.Events.DURATION));
        assertEquals(2, INSERTED.size());
    }

    @Test
    public void endedRuleForAllDay() {
        assertEquals("FREQ=WEEKLY;BYDAY=MO;UNTIL=20261129",
            AlarmSeriesActivity.endedRule("FREQ=WEEKLY;BYDAY=MO;UNTIL=20271231", now(), true));
    }

    // The screen

    static AlarmSeriesActivity startScreen(ActivityController<AlarmSeriesActivity> c) {
        c.get().setTheme(R.style.Theme_DeskClock);
        c.setup();
        ShadowLooper.idleMainLooper();
        return c.get();
    }

    /** Denis 2026-11-30: the date picker did not work. It opens on a day, so OK works right away. */
    @Test
    public void untilDatePickerWorks() {
        setUpProvider();
        try (ActivityController<AlarmSeriesActivity> c = Robolectric.buildActivity(AlarmSeriesActivity.class)) {
            final AlarmSeriesActivity activity = startScreen(c);
            final AlarmSeries s = activity.getSeries();
            s.add(AlarmSeries.HOW, 1);
            s.add(AlarmSeries.UNIT, AlarmSeries.WORKDAY);
            s.add(AlarmSeries.TIME, 6 * 60);
            s.add(AlarmSeries.DURATION, 15);
            activity.update();
            final com.google.android.material.datepicker.MaterialDatePicker<Long> picker = activity.pickUntil();
            ShadowLooper.idleMainLooper();
            final android.view.View ok = picker.requireDialog().findViewById(
                com.google.android.material.R.id.confirm_button);
            assertTrue("OK can be tapped", ok.isEnabled());
            ok.performClick();
            ShadowLooper.idleMainLooper();
            assertTrue(s.isComplete());
            assertTrue(s.rrule(), s.rrule().contains(";UNTIL="));
            assertEquals(android.view.View.VISIBLE, activity.getBinding().seriesOptions.getVisibility());
            assertEquals(android.view.View.VISIBLE, activity.getBinding().seriesEvent.getVisibility());
        }
    }

    @Test
    public void numberAndLengthPickers() {
        setUpProvider();
        try (ActivityController<AlarmSeriesActivity> c = Robolectric.buildActivity(AlarmSeriesActivity.class)) {
            final AlarmSeriesActivity activity = startScreen(c);
            final AlarmSeries s = activity.getSeries();
            final androidx.appcompat.app.AlertDialog dialog = activity.pickNumber(R.string.series_pick_interval, 2, 99,
                4, n -> s.add(AlarmSeries.HOW, n));
            ShadowLooper.idleMainLooper();
            dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick();
            ShadowLooper.idleMainLooper();
            assertEquals(4, s.how());
            s.add(AlarmSeries.UNIT, AlarmSeries.WEEK);
            s.add(AlarmSeries.UNIT, Calendar.MONDAY);
            s.add(AlarmSeries.TIME, 600);
            activity.onLengthPicked(2, 15);
            assertTrue(s.sentence(context()), s.sentence(context()).contains("for 2 h 15 min"));
            activity.onLengthPicked(0, 0);
            assertEquals(135, s.durationMinutes());
        }
    }

    @Test
    public void skipADayFromThePicker() {
        setUpProvider();
        try (ActivityController<AlarmSeriesActivity> c = Robolectric.buildActivity(AlarmSeriesActivity.class)) {
            final AlarmSeriesActivity activity = startScreen(c);
            final AlarmSeries s = activity.getSeries();
            for (AlarmSeries.Word word : lastWednesday().words()) {
                s.add(word.type(), word.value());
            }
            activity.update();
            final long first = s.nextDates(System.currentTimeMillis(), 1).get(0);
            final Calendar day = Calendar.getInstance();
            day.setTimeInMillis(first);
            day.set(Calendar.HOUR_OF_DAY, 0);
            day.set(Calendar.MINUTE, 0);
            activity.skipDay(day.getTimeInMillis());
            assertTrue(s.isSkipped(first));
            // A day without an alarm skips nothing.
            activity.skipDay(day.getTimeInMillis() + 86_400_000L);
            assertEquals(1, s.skipped().size());
        }
    }

    @Test
    public void openAnExistingSeries() {
        setUpProvider();
        try (ActivityController<AlarmSeriesActivity> c = Robolectric.buildActivity(AlarmSeriesActivity.class)) {
            final AlarmSeriesActivity activity = startScreen(c);
            final List<AlarmSeriesActivity.SeriesEvent> events = AlarmSeriesActivity.loadSeriesEvents(context(),
                List.of(new DeviceCalendars.CalendarInfo(1, "a", "com.google", "Family", 0, true)));
            assertEquals(1, events.size());
            assertTrue(activity.openSeries(events.get(0)));
            ShadowLooper.idleMainLooper();
            assertEquals("Every month on the last Wednesday at 09:00 for 1 h, forever",
                activity.getSeries().sentence(context()));
            assertEquals("Alarm: Team review", activity.getBinding().seriesTitleInput.getText().toString());
            assertEquals("Room 5", activity.getBinding().seriesLocationInput.getText().toString());
            assertEquals("Save changes", activity.getBinding().seriesCreate.getText().toString());
            assertEquals(android.view.View.GONE, activity.getBinding().seriesMatch.getVisibility());
            // A read-only calendar's series is not offered.
            assertTrue(AlarmSeriesActivity.loadSeriesEvents(context(),
                List.of(new DeviceCalendars.CalendarInfo(1, "a", "com.google", "Family", 0, false))).isEmpty());
        }
    }
}
