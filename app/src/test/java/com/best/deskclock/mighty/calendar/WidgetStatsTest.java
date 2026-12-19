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
        // A fresh start that is not seeded yet.
        DeskClockApplication.getDeviceSharedPreferences(context, "device_stats").edit().clear().commit();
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
    }

    @Test
    public void sinceStartStartsFromTheLogOnceThenCountsEveryNewEntry() {
        // Rings were always counted; the log holds what came before the newer counters.
        DeviceStats.onAlarmFired(context);
        DeviceStats.onAlarmFired(context);
        CalendarAlarmLog.insert(context, entry(CalendarAlarmLog.RANG, now - 20 * DAY, 1, "Work", 0));
        CalendarAlarmLog.insert(context, entry(CalendarAlarmLog.MISSED, now - 20 * DAY, 2, "Home", 0));
        CalendarAlarmLog.insert(context, entry(CalendarAlarmLog.DISMISSED, now - 20 * DAY, 1, "Work", 60));
        WidgetStats.Counts counts = WidgetStats.sinceStart(context);
        assertEquals(2, counts.rang());
        assertEquals(1, counts.missed());
        assertEquals(60, counts.avgRingSeconds());
        assertEquals("Work", counts.busiestProfile());
        // The start is the oldest log entry, older than the counters.
        assertTrue(DeviceStats.getStatsSince(context) <= now - 20 * DAY);
        assertEquals(20, WidgetStats.daysWithoutMiss(context, now));

        // New entries count once, also when the log forgets the old ones.
        WidgetStats.countSinceStart(context, entry(CalendarAlarmLog.DISMISSED, now, 1, "Work", 20));
        WidgetStats.countSinceStart(context, entry(CalendarAlarmLog.RANG, now, 2, "Home", 0));
        WidgetStats.countSinceStart(context, entry(CalendarAlarmLog.RANG, now, 2, "Home", 0));
        CalendarAlarmLog.clearAll(context);
        counts = WidgetStats.sinceStart(context);
        assertEquals(40, counts.avgRingSeconds());
        assertEquals("Home", counts.busiestProfile());
        assertEquals(2, counts.busiestCount());
        assertEquals(1, counts.missed());
    }

    @Test
    public void resetStartsAtZeroNotFromTheLog() {
        CalendarAlarmLog.insert(context, entry(CalendarAlarmLog.MISSED, now - DAY, 2, "Home", 0));
        DeviceStats.reset(context);
        assertEquals(0, WidgetStats.sinceStart(context).missed());
    }

    @Test
    public void sinceStartTravelsInTheBackup() throws Exception {
        CalendarAlarmLog.insert(context, entry(CalendarAlarmLog.MISSED, now - DAY, 2, "Home", 0));
        WidgetStats.countSinceStart(context, entry(CalendarAlarmLog.RANG, now, 2, "Home", 0));
        final org.json.JSONObject backup = DeviceStats.exportForBackup(context);
        DeviceStats.reset(context);
        DeviceStats.restoreFromBackup(context, backup);
        final WidgetStats.Counts counts = WidgetStats.sinceStart(context);
        assertEquals(1, counts.missed());
        assertEquals("Home", counts.busiestProfile());
    }

    @Test
    public void aBackupFromBeforeTheNewCountersStartsThemFromTheRestoredLog() throws Exception {
        WidgetStats.countSinceStart(context, entry(CalendarAlarmLog.MISSED, now - 2 * DAY, 2, "Home", 0));
        WidgetStats.countSinceStart(context, entry(CalendarAlarmLog.MISSED, now - DAY, 2, "Home", 0));
        final org.json.JSONObject old = new org.json.JSONObject()
            .put("total_ring_count", 3).put("total_snooze_count", 1).put("stats_since", now - 9 * DAY);
        // The restored log holds one missed alarm.
        CalendarAlarmLog.clearAll(context);
        CalendarAlarmLog.insert(context, entry(CalendarAlarmLog.MISSED, now - 3 * DAY, 2, "Home", 0));
        DeviceStats.restoreFromBackup(context, old);
        assertEquals(1, WidgetStats.sinceStart(context).missed());
    }

    @Test
    public void aCalendarCheckRefreshesOnlyATodayWidgetWithStatistics() {
        WidgetStats.noteTodayShown(context, true);
        assertTrue(WidgetStats.isTodayShown(context));
        WidgetStats.noteTodayShown(context, false);
        assertFalse(WidgetStats.isTodayShown(context));
    }

    @Test
    public void nextAlarmWidgetTexts() {
        DeviceStats.onAlarmFired(context);
        DeviceStats.onAlarmFired(context);
        DeviceStats.onAlarmSnoozed(context);
        final WidgetStats.NextAlarm stats = WidgetStats.forNextAlarm(context, now);
        assertTrue(stats.headline(), stats.headline().startsWith("2 alarms since "));
        assertEquals("1 snooze · 0 missed", stats.detail());
        assertEquals("No upcoming alarm", stats.footer());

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
    public void todayScreenOfAnEmptyDayShowsEverythingSinceTheStart() {
        DeviceStats.onAlarmFired(context);
        WidgetStats.countSinceStart(context, entry(CalendarAlarmLog.RANG, now - DAY, 1, "Work", 0));
        WidgetStats.countSinceStart(context, entry(CalendarAlarmLog.DISMISSED, now - DAY + 70_000, 1, "Work", 70));
        final WidgetStats.Today stats = WidgetStats.forToday(context, now, false);
        assertNotNull(stats.counts());
        assertEquals(1, stats.counts().rang());
        assertTrue(stats.caption(), stats.caption().startsWith("Since "));
        assertEquals("Dismissed after 1 min 10 s on average", stats.lines().get(0).text());
        assertEquals("Most alarms: Work (1)", stats.lines().get(1).text());
    }

    @Test
    public void upcomingScreenOfAnEmptyDayShowsTodaysNumbersAndLooksAhead() {
        WidgetStats.countSinceStart(context, entry(CalendarAlarmLog.MISSED, now - 5 * DAY - 1000, 1, "Work", 0));
        final WidgetStats.Today stats = WidgetStats.forToday(context, now, true);
        assertEquals(0, stats.counts().missed());
        assertEquals("Today", stats.caption());
        final String lines = stats.lines().toString();
        assertTrue(lines, lines.contains("No missed alarm for 5 days"));
    }

    @Test
    public void upcomingScreenAfterTheDaysAlarmsShowsTodaysNumbers() {
        final long start = TodayAlarms.startOfDay(now);
        DeviceStats.onAlarmFired(context);
        DeviceStats.onAlarmFired(context);
        log(CalendarAlarmLog.RANG, start + 1000, 1, "Work", 0);
        log(CalendarAlarmLog.SNOOZED, start + 2000, 1, "Work", 0);
        // Yesterday: not today's.
        log(CalendarAlarmLog.RANG, start - 1000, 1, "Work", 0);
        final WidgetStats.Today stats = WidgetStats.forToday(context, now, true);
        assertEquals(1, stats.counts().rang());
        assertEquals(1, stats.counts().snoozed());
        assertEquals("Today", stats.caption());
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
