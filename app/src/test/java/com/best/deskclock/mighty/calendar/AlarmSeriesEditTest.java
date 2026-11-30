// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static com.best.deskclock.mighty.calendar.AlarmSeriesTest.at;
import static com.best.deskclock.mighty.calendar.AlarmSeriesTest.context;
import static com.best.deskclock.mighty.calendar.AlarmSeriesTest.day;
import static com.best.deskclock.mighty.calendar.AlarmSeriesTest.days;
import static com.best.deskclock.mighty.calendar.AlarmSeriesTest.series;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.ContentValues;
import android.provider.CalendarContract;
import android.widget.ListAdapter;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;

/** Editing series that already exist (review 2026-11-30), and the series list. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "en-rGB")
public class AlarmSeriesEditTest {

    private TimeZone mZone;

    @Before
    public void setUp() {
        mZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Zurich"));
        AlarmSeriesTest.setUpProvider();
    }

    @After
    public void tearDown() {
        TimeZone.setDefault(mZone);
    }

    /** Monday of this week plus {@code weeks}, at 09:00. */
    private static long monday(int weeks) {
        final Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, 9);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        while (c.get(Calendar.DAY_OF_WEEK) != Calendar.MONDAY) {
            c.add(Calendar.DAY_OF_YEAR, -1);
        }
        c.add(Calendar.WEEK_OF_YEAR, weeks);
        return c.getTimeInMillis();
    }

    private static AlarmSeriesActivity.SeriesEvent event(String rule, long start) {
        return new AlarmSeriesActivity.SeriesEvent(42, 1, "Alarm: Team review", rule, start, "PT60M", false,
            "", "", null);
    }

    private static void open(AlarmSeriesActivity.SeriesEvent event, java.util.function.Consumer<AlarmSeriesActivity> check) {
        try (ActivityController<AlarmSeriesActivity> c = Robolectric.buildActivity(AlarmSeriesActivity.class)) {
            final AlarmSeriesActivity activity = AlarmSeriesTest.startScreen(c);
            activity.openSeries(event);
            ShadowLooper.idleMainLooper();
            check.accept(activity);
        }
    }

    @Test
    public void aSeriesThatHasNotBegunKeepsItsStart() {
        final long first = monday(20);
        open(event("FREQ=WEEKLY;BYDAY=MO", first), activity -> {
            final AlarmSeries s = activity.getSeries();
            assertEquals(first, (long) s.nextDates(System.currentTimeMillis(), 1).get(0));
            final ContentValues changed = s.eventValues(1, "Alarm: Team review", null, null,
                System.currentTimeMillis()).get(0);
            assertEquals(first, (long) changed.getAsLong(CalendarContract.Events.DTSTART));
        });
    }

    /** Every 2nd week stays on its weeks after a change. */
    @Test
    public void theIntervalKeepsItsPhase() {
        final long first = monday(-3);
        open(event("FREQ=WEEKLY;INTERVAL=2;BYDAY=MO;WKST=MO", first), activity -> {
            final List<Long> dates = activity.getSeries().nextDates(System.currentTimeMillis(), 2);
            // Weeks -3, -1, +1, +3: the next is in week +1 (or this week's Monday never).
            assertEquals(day(monday(1)), day(dates.get(0)));
            assertEquals(day(monday(3)), day(dates.get(1)));
        });
    }

    /** "10 times" that already rang 6 times goes on with 4. */
    @Test
    public void aCountGoesOnWithWhatIsLeft() {
        // Six Mondays before this week, and this Monday too once its 09:00 has passed.
        final int left = 10 - 6 - (monday(0) < System.currentTimeMillis() ? 1 : 0);
        open(event("FREQ=WEEKLY;BYDAY=MO;COUNT=10", monday(-6)), activity -> {
            assertEquals(left, activity.getSeries().count());
            assertTrue(activity.getSeries().sentence(context()).endsWith(left + " times"));
        });
    }

    @Test
    public void anEndedSeriesDoesNotOpen() {
        try (ActivityController<AlarmSeriesActivity> c = Robolectric.buildActivity(AlarmSeriesActivity.class)) {
            final AlarmSeriesActivity activity = AlarmSeriesTest.startScreen(c);
            assertFalse(activity.openSeries(event("FREQ=WEEKLY;BYDAY=MO;COUNT=3", monday(-10))));
            assertFalse(activity.openSeries(event("FREQ=WEEKLY;BYDAY=MO;UNTIL=20200101T000000Z", monday(-400))));
            assertTrue(activity.getSeries().isEmpty());
        }
    }

    @Test
    public void endingNeverMakesASeriesLonger() {
        final long now = at(2026, Calendar.NOVEMBER, 30, 19, 30);
        assertEquals("FREQ=WEEKLY;BYDAY=MO;UNTIL=20260301T000000Z",
            AlarmSeriesActivity.endedRule("FREQ=WEEKLY;BYDAY=MO;UNTIL=20260301T000000Z", now, false));
        assertEquals("FREQ=WEEKLY;BYDAY=MO;UNTIL=20261130T182959Z",
            AlarmSeriesActivity.endedRule("FREQ=WEEKLY;BYDAY=MO;UNTIL=20270301T000000Z", now, false));
    }

    /** Keeping every date again clears the skipped dates in the calendar. */
    @Test
    public void noSkipsClearsTheOldOnes() {
        final AlarmSeries s = AlarmSeriesTest.lastWednesday();
        final ContentValues values = s.eventValues(1, "Alarm: x", null, null,
            at(2026, Calendar.NOVEMBER, 30, 19, 30)).get(0);
        assertTrue(values.containsKey(CalendarContract.Events.EXDATE));
        assertNull(values.get(CalendarContract.Events.EXDATE));
    }

    @Test
    public void rulesWithPartsTheBoardDropsDoNotOpen() {
        final long now = at(2026, Calendar.NOVEMBER, 30, 19, 30);
        assertNull(AlarmSeries.fromEvent("FREQ=DAILY;BYMONTH=12", now, "PT1H", false, null));
        assertNull(AlarmSeries.fromEvent("FREQ=MONTHLY;BYMONTH=3;BYMONTHDAY=1", now, "PT1H", false, null));
        assertNull(AlarmSeries.fromEvent("FREQ=YEARLY;BYMONTH=13;BYMONTHDAY=1", now, "PT1H", false, null));
        assertNull(AlarmSeries.fromEvent("FREQ=MONTHLY;BYDAY=SA,SU,MO,TU,WE;BYSETPOS=1", now, "PT1H", false, null));
        assertNull(AlarmSeries.fromEvent("FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR;BYSETPOS=1", now, "PT1H", false, null));
        assertNull(AlarmSeries.fromEvent("FREQ=DAILY;COUNT=1000", now, "PT1H", false, null));
        // The workday rule still opens.
        assertEquals("FREQ=MONTHLY;BYDAY=MO,TU,WE,TH,FR;BYSETPOS=1", AlarmSeries.fromEvent(
            "FREQ=MONTHLY;BYDAY=MO,TU,WE,TH,FR;BYSETPOS=1", now, "PT1H", false, null).rrule());
    }

    /** The end day of the clock change back has 25 hours: 23:30 that day still counts. */
    @Test
    public void untilOnAClockChangeDay() {
        final AlarmSeries s = series(AlarmSeries.HOW, 1, AlarmSeries.UNIT, AlarmSeries.DAY,
            AlarmSeries.TIME, 23 * 60 + 30, AlarmSeries.DURATION, 15);
        s.addUntil(at(2027, Calendar.OCTOBER, 31, 0, 0));
        final List<Long> dates = s.nextDates(at(2027, Calendar.OCTOBER, 29, 12, 0), 10);
        assertEquals(List.of("2027-10-29 23:30", "2027-10-30 23:30", "2027-10-31 23:30"), days(dates));
        final AlarmSeries spring = series(AlarmSeries.HOW, 1, AlarmSeries.UNIT, AlarmSeries.DAY,
            AlarmSeries.TIME, 30, AlarmSeries.DURATION, 15);
        spring.addUntil(at(2027, Calendar.MARCH, 28, 0, 0));
        assertEquals(List.of("2027-03-27 00:30", "2027-03-28 00:30"),
            days(spring.nextDates(at(2027, Calendar.MARCH, 26, 12, 0), 10)));
    }

    /** After a rotation the series stays in its calendar, which cannot be changed while editing. */
    @Test
    public void editingSurvivesRotation() {
        try (ActivityController<AlarmSeriesActivity> c = Robolectric.buildActivity(AlarmSeriesActivity.class)) {
            AlarmSeriesActivity activity = AlarmSeriesTest.startScreen(c);
            activity.openSeries(event("FREQ=WEEKLY;INTERVAL=2;BYDAY=MO;WKST=MO", monday(-3)));
            ShadowLooper.idleMainLooper();
            final List<Long> before = activity.getSeries().nextDates(System.currentTimeMillis(), 3);
            c.recreate();
            ShadowLooper.idleMainLooper();
            activity = c.get();
            assertEquals("Save changes", activity.getBinding().seriesCreate.getText().toString());
            assertFalse(activity.getBinding().seriesCalendar.isEnabled());
            assertEquals(before, activity.getSeries().nextDates(System.currentTimeMillis(), 3));
        }
    }

    @Test
    public void seriesListIsGroupedByCalendar() {
        final DeviceCalendars.CalendarInfo family =
            new DeviceCalendars.CalendarInfo(1, "name@gmail.com", "com.google", "Family", 0xFF33B679, true);
        final DeviceCalendars.CalendarInfo work =
            new DeviceCalendars.CalendarInfo(4, "name@company.example", "com.microsoft.exchange", "Calendar", 0, true);
        final long start = at(2026, Calendar.JANUARY, 28, 9, 0);
        final List<AlarmSeriesActivity.SeriesEvent> events = List.of(
            new AlarmSeriesActivity.SeriesEvent(1, 4, "Alarm: Standup", "FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR", start,
                "PT15M", false, "", "", null),
            new AlarmSeriesActivity.SeriesEvent(2, 1, "Alarm: Team review", "FREQ=MONTHLY;BYDAY=-1WE", start,
                "PT60M", false, "", "", null),
            new AlarmSeriesActivity.SeriesEvent(3, 1, "Odd", "FREQ=HOURLY", start, "PT60M", false, "", "", null));
        final ListAdapter adapter = AlarmSeriesActivity.seriesAdapter(
            new android.view.ContextThemeWrapper(context(), com.best.deskclock.R.style.Theme_DeskClock),
            events, List.of(family, work), System.currentTimeMillis());
        assertEquals(5, adapter.getCount());
        assertEquals(family, adapter.getItem(0));
        assertFalse(adapter.isEnabled(0));
        assertTrue(adapter.isEnabled(1));
        // The board cannot show an hourly rule: listed, not tappable.
        assertFalse(adapter.isEnabled(2));
        assertEquals(work, adapter.getItem(3));
        final android.view.View row = adapter.getView(1, null, new android.widget.FrameLayout(context()));
        assertEquals("Every month on the last Wednesday at 09:00 for 1 h, forever",
            ((android.widget.TextView) row.findViewById(com.best.deskclock.R.id.picker_note)).getText().toString());
        final android.view.View header = adapter.getView(3, null, new android.widget.FrameLayout(context()));
        assertEquals("Exchange / Outlook · name@company.example", ((android.widget.TextView)
            header.findViewById(com.best.deskclock.R.id.picker_account)).getText().toString());
    }

    /** Denis: only current series, and finished ones only from the last 30 days. */
    @Test
    public void seriesListShowsCurrentAndLatelyEnded() {
        final long now = System.currentTimeMillis();
        final long day = 86_400_000L;
        AlarmSeriesTest.EXTRA_SERIES.add(new Object[]{43L, 1L, "Alarm: Course", "FREQ=WEEKLY;BYDAY=TU;COUNT=40",
            monday(-30), "PT60M", 0, "", "", null, now + 40 * day});
        AlarmSeriesTest.EXTRA_SERIES.add(new Object[]{44L, 1L, "Alarm: Old course", "FREQ=WEEKLY;BYDAY=TU;COUNT=4",
            monday(-8), "PT60M", 0, "", "", null, now - 10 * day});
        AlarmSeriesTest.EXTRA_SERIES.add(new Object[]{45L, 1L, "Alarm: Last year", "FREQ=WEEKLY;BYDAY=TU;COUNT=4",
            monday(-60), "PT60M", 0, "", "", null, now - 31 * day});
        final DeviceCalendars.CalendarInfo family =
            new DeviceCalendars.CalendarInfo(1, "name@gmail.com", "com.google", "Family", 0, true);
        final List<AlarmSeriesActivity.SeriesEvent> events =
            AlarmSeriesActivity.loadSeriesEvents(context(), List.of(family), now);
        final List<String> titles = new java.util.ArrayList<>();
        for (AlarmSeriesActivity.SeriesEvent event : events) {
            titles.add(event.title());
        }
        assertEquals(List.of("Alarm: Team review", "Alarm: Course", "Alarm: Old course"), titles);
        final ListAdapter adapter = AlarmSeriesActivity.seriesAdapter(
            new android.view.ContextThemeWrapper(context(), com.best.deskclock.R.style.Theme_DeskClock),
            events, List.of(family), now);
        // Header, two current ones, then the ended one: shown, not tappable, with its end date.
        assertEquals(4, adapter.getCount());
        assertTrue(adapter.isEnabled(1));
        assertTrue(adapter.isEnabled(2));
        assertFalse(adapter.isEnabled(3));
        final android.view.View ended = adapter.getView(3, null, new android.widget.FrameLayout(context()));
        assertTrue(((android.widget.TextView) ended.findViewById(com.best.deskclock.R.id.picker_note))
            .getText().toString().startsWith("Ended on "));
    }

    /** The days come from Settings > Calendars & series: 0 hides finished series, 365 keeps old ones. */
    @Test
    public void finishedSeriesFollowTheSetting() {
        final long now = System.currentTimeMillis();
        final long day = 86_400_000L;
        AlarmSeriesTest.EXTRA_SERIES.add(new Object[]{44L, 1L, "Alarm: Old course", "FREQ=WEEKLY;BYDAY=TU;COUNT=4",
            monday(-8), "PT60M", 0, "", "", null, now - 10 * day});
        AlarmSeriesTest.EXTRA_SERIES.add(new Object[]{45L, 1L, "Alarm: Last year", "FREQ=WEEKLY;BYDAY=TU;COUNT=4",
            monday(-60), "PT60M", 0, "", "", null, now - 300 * day});
        final List<DeviceCalendars.CalendarInfo> calendars = List.of(
            new DeviceCalendars.CalendarInfo(1, "name@gmail.com", "com.google", "Family", 0, true));
        FinishedSeries.setDays(context(), 0);
        assertEquals(1, AlarmSeriesActivity.loadSeriesEvents(context(), calendars, now).size());
        FinishedSeries.setDays(context(), 365);
        assertEquals(3, AlarmSeriesActivity.loadSeriesEvents(context(), calendars, now).size());
    }

    private static long localDay(int days) {
        final Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        c.add(Calendar.DAY_OF_YEAR, days);
        return c.getTimeInMillis();
    }

    /** Second review: an all-day series counts its dates from its first day, today still to come. */
    @Test
    public void allDayCountGoesOnWithWhatIsLeft() {
        final AlarmSeriesActivity.SeriesEvent event = new AlarmSeriesActivity.SeriesEvent(42, 1, "Alarm: Pills",
            "FREQ=DAILY;COUNT=10", AlarmSeries.toUtcDay(localDay(-3)), "P1D", true, "", "", null);
        open(event, activity -> assertEquals(7, activity.getSeries().count()));
        final AlarmSeriesActivity.SeriesEvent four = new AlarmSeriesActivity.SeriesEvent(42, 1, "Alarm: Pills",
            "FREQ=DAILY;COUNT=4", AlarmSeries.toUtcDay(localDay(-3)), "P1D", true, "", "", null);
        open(four, activity -> assertEquals(1, activity.getSeries().count()));
    }

    /** Counting is not limited to the 10 years the next dates look ahead. */
    @Test
    public void longSeriesCountAllTheirDates() {
        final AlarmSeries s = AlarmSeries.fromEvent("FREQ=MONTHLY;BYMONTHDAY=1;COUNT=200",
            at(2014, Calendar.JANUARY, 1, 9, 0), "PT60M", false, null);
        s.setAnchor(at(2014, Calendar.JANUARY, 1, 9, 0));
        assertEquals(144, s.countBetween(at(2014, Calendar.JANUARY, 1, 9, 0), at(2026, Calendar.JANUARY, 1, 0, 0)));
        // Every 2nd week from the anchor.
        final AlarmSeries weeks = AlarmSeries.fromEvent("FREQ=WEEKLY;INTERVAL=2;BYDAY=MO;WKST=MO",
            at(2026, Calendar.JANUARY, 5, 9, 0), "PT60M", false, null);
        weeks.setAnchor(at(2026, Calendar.JANUARY, 5, 9, 0));
        assertEquals(3, weeks.countBetween(at(2026, Calendar.JANUARY, 5, 9, 0), at(2026, Calendar.FEBRUARY, 3, 0, 0)));
    }

    /** A date earlier today has passed: it counts as done and stays in the old series. */
    @Test
    public void aDateEarlierTodayIsDone() {
        final Calendar c = Calendar.getInstance();
        final long now = c.getTimeInMillis();
        c.add(Calendar.MINUTE, -1);
        final long justBefore = c.getTimeInMillis();
        final int minute = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
        final AlarmSeries s = AlarmSeries.fromEvent("FREQ=DAILY;COUNT=5", justBefore - 2 * 86_400_000L, "PT1M",
            false, null);
        if (s.timeMinutes() != minute) {
            return; // a clock change in the last days
        }
        s.setAnchor(justBefore - 2 * 86_400_000L);
        assertEquals(3, s.countBetween(justBefore - 2 * 86_400_000L, now));
    }
}
