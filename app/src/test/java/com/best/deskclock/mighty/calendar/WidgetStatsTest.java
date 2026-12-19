// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;
import com.best.deskclock.mighty.stats.DeviceStats;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** Statistics on empty widgets (#113): counts, periods, texts and the switch. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "en-rUS")
public class WidgetStatsTest {

    private static final long DAY = TimeUnit.DAYS.toMillis(1);

    private final Context context = ApplicationProvider.getApplicationContext();
    private long now;

    @Before
    public void setUp() {
        now = System.currentTimeMillis();
        CalendarAlarmLog.clearAll(context);
    }

    private static CalendarAlarmLog.Entry entry(String type, long time, long profileId, String profile, int rangSeconds) {
        final CalendarAlarmLog.Entry e = new CalendarAlarmLog.Entry();
        e.type = type;
        e.time = time;
        e.title = "Stand-up";
        e.profileId = profileId;
        e.profileName = profile;
        e.eventKey = "k" + time;
        e.rangSeconds = rangSeconds;
        return e;
    }

    private void log(String type, long time, long profileId, String profile, int rangSeconds) {
        CalendarAlarmLog.insert(context, entry(type, time, profileId, profile, rangSeconds));
    }

    @Test
    public void countsRangSnoozedMissedAverageAndBusiestProfile() {
        final List<CalendarAlarmLog.Entry> entries = List.of(
            entry(CalendarAlarmLog.RANG, now - 1000, 1, "Work", 0),
            entry(CalendarAlarmLog.RANG, now - 2000, 1, "Work", 0),
            entry(CalendarAlarmLog.RANG, now - 3000, 2, "Home", 0),
            entry(CalendarAlarmLog.SNOOZED, now - 4000, 1, "Work", 30),
            entry(CalendarAlarmLog.AUTO_SNOOZED, now - 5000, 1, "Work", 0),
            entry(CalendarAlarmLog.MISSED, now - 6000, 2, "Home", 0),
            entry(CalendarAlarmLog.NOT_ANSWERED, now - 7000, 2, "Home", 0),
            entry(CalendarAlarmLog.DISMISSED, now - 8000, 1, "Work", 60),
            entry(CalendarAlarmLog.DISMISSED, now - 9000, 1, "Work", 100),
            // Dismissed from the notification while snoozed: no ring time, not in the average.
            entry(CalendarAlarmLog.DISMISSED, now - 9500, 1, "Work", 0),
            // Before the period: not counted.
            entry(CalendarAlarmLog.RANG, now - 10 * DAY, 2, "Home", 0));
        final Map<Long, String> names = new HashMap<>();
        names.put(1L, "Office");
        final WidgetStats.Counts counts = WidgetStats.count(entries, now - 7 * DAY, names);
        assertEquals(3, counts.rang());
        assertEquals(2, counts.snoozed());
        assertEquals(2, counts.missed());
        assertEquals(80, counts.avgRingSeconds());
        // The current name of the profile, not the logged one.
        assertEquals("Office", counts.busiestProfile());
        assertEquals(2, counts.busiestCount());
    }

    @Test
    public void emptyLogCountsNothing() {
        final WidgetStats.Counts counts = WidgetStats.count(List.of(), 0, new HashMap<>());
        assertEquals(0, counts.rang());
        assertEquals(0, counts.avgRingSeconds());
        assertNull(counts.busiestProfile());
        assertEquals(-1, WidgetStats.daysWithoutMiss(List.of(), now));
    }

    @Test
    public void daysWithoutMissCountFromTheLastMissOrTheOldestEntry() {
        assertEquals(3, WidgetStats.daysWithoutMiss(List.of(
            entry(CalendarAlarmLog.MISSED, now - 3 * DAY - 1000, 1, "Work", 0),
            entry(CalendarAlarmLog.RANG, now - 20 * DAY, 1, "Work", 0)), now));
        assertEquals(20, WidgetStats.daysWithoutMiss(List.of(
            entry(CalendarAlarmLog.RANG, now - DAY, 1, "Work", 0),
            entry(CalendarAlarmLog.RANG, now - 20 * DAY - 1000, 1, "Work", 0)), now));
    }

    @Test
    public void periodIsSevenDaysOrTheShorterKeepTime() {
        assertEquals(7, WidgetStats.days(context));
        CalendarAlarmLog.setKeepDays(context, 3);
        assertEquals(3, WidgetStats.days(context));
        CalendarAlarmLog.setKeepDays(context, 30);
    }

    @Test
    public void nextAlarmWidgetTexts() {
        log(CalendarAlarmLog.RANG, now - DAY, 1, "Work", 0);
        log(CalendarAlarmLog.RANG, now - 2 * DAY, 1, "Work", 0);
        log(CalendarAlarmLog.SNOOZED, now - 2 * DAY, 1, "Work", 20);
        log(CalendarAlarmLog.RANG, now - 9 * DAY, 1, "Work", 0);
        final WidgetStats.NextAlarm stats = WidgetStats.forNextAlarm(context, now);
        assertEquals("2 alarms in 7 days", stats.headline());
        assertEquals("1 snooze · 0 missed", stats.detail());
        assertEquals("No upcoming alarm", stats.footer());

        DeskClockApplication.getDefaultSharedPreferences(context).edit()
            .putLong(CalendarAlarmSync.KEY_LAST_CHECK, now).apply();
        assertEquals("No upcoming alarm · checked " + TodayAlarms.time(context, now),
            WidgetStats.forNextAlarm(context, now).footer());
    }

    @Test
    public void lastCheckOfAnEarlierDayNamesTheDay() {
        DeskClockApplication.getDefaultSharedPreferences(context).edit()
            .putLong(CalendarAlarmSync.KEY_LAST_CHECK, TodayAlarms.startOfDay(now) - 3600_000L).apply();
        final String check = WidgetStats.lastCheck(context, now);
        assertNotNull(check);
        assertTrue(check, check.matches("\\p{L}+\\.? .+"));
    }

    @Test
    public void todayScreenOfAnEmptyDayLooksBack() {
        log(CalendarAlarmLog.RANG, now - DAY, 1, "Work", 0);
        log(CalendarAlarmLog.DISMISSED, now - DAY + 70_000, 1, "Work", 70);
        final WidgetStats.Today stats = WidgetStats.forToday(context, now, false, false);
        assertNotNull(stats.counts());
        assertEquals(1, stats.counts().rang());
        assertEquals("Last 7 days", stats.caption());
        assertEquals("Dismissed after 1 min 10 s on average", stats.lines().get(0).text());
        assertEquals("Most alarms: Work (1)", stats.lines().get(1).text());
    }

    @Test
    public void upcomingScreenOfAnEmptyDayLooksAheadWithoutNumbers() {
        DeviceStats.reset(context);
        DeviceStats.onAlarmFired(context);
        DeviceStats.onAlarmFired(context);
        log(CalendarAlarmLog.RANG, now - 5 * DAY - 1000, 1, "Work", 0);
        final WidgetStats.Today stats = WidgetStats.forToday(context, now, true, false);
        assertNull(stats.counts());
        assertNull(stats.caption());
        final String lines = stats.lines().toString();
        assertTrue(lines, lines.contains("Rung 2 times, snoozed 0 times since"));
        assertTrue(lines, lines.contains("No missed alarm for 5 days"));
    }

    @Test
    public void upcomingScreenAfterTheDaysAlarmsSumsUpToday() {
        final long start = TodayAlarms.startOfDay(now);
        log(CalendarAlarmLog.RANG, start + 1000, 1, "Work", 0);
        log(CalendarAlarmLog.DISMISSED, start + 51_000, 1, "Work", 50);
        // Yesterday: not part of today.
        log(CalendarAlarmLog.RANG, start - 1000, 1, "Work", 0);
        final WidgetStats.Today stats = WidgetStats.forToday(context, now, true, true);
        assertNotNull(stats.counts());
        assertEquals(1, stats.counts().rang());
        assertEquals("Today so far", stats.caption());
        assertEquals("Dismissed after 50 s on average today", stats.lines().get(0).text());
    }

    @Test
    public void switchAndOffUntil() {
        assertTrue(WidgetStats.isOn(context, now));
        WidgetStats.offUntil(context, now + DAY);
        assertFalse(WidgetStats.isOn(context, now));
        assertTrue(WidgetStats.isOn(context, now + DAY + 1));
        WidgetStats.setEnabled(context, false);
        assertFalse(WidgetStats.isOn(context, now + 2 * DAY));
        assertEquals(0, WidgetStats.getOffUntil(context));
        WidgetStats.setEnabled(context, true);
        assertTrue(WidgetStats.isOn(context, now));
    }

    @Test
    public void statisticsLinesWrapInsteadOfBeingCutOff() {
        final android.widget.RemoteViews row = new android.widget.RemoteViews(context.getPackageName(),
            R.layout.appwidget_today_stats_line);
        row.setTextViewText(R.id.todayStatsLineText, "Rung 412 times, snoozed 96 times since 25 Nov");
        final FrameLayout parent = new FrameLayout(context);
        final View view = row.apply(context, parent);
        final TextView text = view.findViewById(R.id.todayStatsLineText);
        assertEquals(Integer.MAX_VALUE, text.getMaxLines());
        assertNull(text.getEllipsize());
    }
}
