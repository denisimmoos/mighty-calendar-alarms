// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.provider.CalendarAlarmEvent;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Calendar;
import java.util.List;
import java.util.Map;

/**
 * The Today widget keeps the alarms of the day that already rang, from the alarm log, and shows
 * the status of each alarm on its own line (#73).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class TodayAlarmsLogTest {

    private static final long PROFILE = 7;
    private static final long HOUR = 3_600_000L;

    private final Context context = ApplicationProvider.getApplicationContext();
    private final long day = TodayAlarms.startOfDay(System.currentTimeMillis());
    private final long now = day + 12 * HOUR;

    private static TodayAlarms.Item planned(long time, int state, long eventId, long begin) {
        return new TodayAlarms.Item(time, "Stand-up", "", "Work", state, eventId, 0, PROFILE, begin, begin + HOUR);
    }

    private static CalendarAlarmLog.Entry entry(long id, long time, String type, long eventId, long begin) {
        final CalendarAlarmLog.Entry entry = new CalendarAlarmLog.Entry();
        entry.id = id;
        entry.time = time;
        entry.type = type;
        entry.title = "Alarm: Dentist";
        entry.profileId = PROFILE;
        entry.eventKey = CalendarAlarmEvent.buildKey(eventId, begin);
        return entry;
    }

    private List<TodayAlarms.Item> merge(List<TodayAlarms.Item> planned, List<CalendarAlarmLog.Entry> log,
                                         Map<String, AlarmInstance> live) {
        return TodayAlarms.mergeLog(context, planned, log, live, Map.of(PROFILE, "Work"), now);
    }

    @Test
    public void alarmOnlyInTheLogStaysWithItsNewestStatus() {
        final long begin = day + 8 * HOUR;
        final List<TodayAlarms.Item> items = merge(List.of(), List.of(
            entry(2, begin + 120_000, CalendarAlarmLog.DISMISSED, 42, begin),
            entry(1, begin, CalendarAlarmLog.RANG, 42, begin)), Map.of());
        assertEquals(1, items.size());
        final TodayAlarms.Item item = items.get(0);
        // At the time it first rang, gray, with what became of it.
        assertEquals(begin, item.time());
        assertEquals(TodayAlarms.STATE_RANG, item.state());
        assertEquals("Alarm: Dentist", item.title());
        assertEquals("Work", item.profile());
        assertEquals(42, item.eventId());
        assertEquals(begin, item.begin());
        assertTrue(item.status(), item.status().endsWith(" · " + TodayAlarms.time(context, begin + 120_000)));
        assertTrue(item.status(), item.status().startsWith(
            CalendarAlarmLog.describeOutcome(context, entry(2, 0, CalendarAlarmLog.DISMISSED, 42, begin))));
    }

    @Test
    public void entriesOfOtherDaysAndChecksAreLeftOut() {
        final long yesterday = day - 4 * HOUR;
        final CalendarAlarmLog.Entry check = entry(3, day + HOUR, CalendarAlarmLog.CHECK, 43, day);
        final CalendarAlarmLog.Entry noKey = entry(4, day + HOUR, CalendarAlarmLog.RANG, 44, day);
        noKey.eventKey = null;
        // An entry without an event key is still an alarm of today, as in History.
        final List<TodayAlarms.Item> items = merge(List.of(), List.of(
            entry(1, yesterday, CalendarAlarmLog.RANG, 41, yesterday), check, noKey), Map.of());
        assertEquals(items.toString(), 1, items.size());
        assertEquals("Alarm: Dentist", items.get(0).title());
        assertEquals(day + HOUR, items.get(0).time());
    }

    @Test
    public void aTaskerTaskIsNoAlarmRowOfItsOwn() {
        // Rang, the Tasker task started, then snoozed: one row for the alarm, never one for the task.
        final long begin = day + 8 * HOUR;
        final CalendarAlarmLog.Entry rang = entry(1, begin, CalendarAlarmLog.RANG, 42, begin);
        rang.slot = 2;
        final CalendarAlarmLog.Entry tasker = entry(2, begin + 1_000, CalendarAlarmLog.TASKER, 42, begin);
        tasker.details = "OK;start;MCA Tasker Test";
        final CalendarAlarmLog.Entry snoozed = entry(3, begin + 60_000, CalendarAlarmLog.SNOOZED, 42, begin);
        snoozed.slot = 2;
        final CalendarAlarmLog.Entry taskerLast = entry(4, begin + 61_000, CalendarAlarmLog.TASKER, 42, begin);
        taskerLast.slot = 2;
        taskerLast.details = "OK;snooze;MCA Tasker Test";
        final List<TodayAlarms.Item> items = merge(List.of(), List.of(taskerLast, snoozed, tasker, rang), Map.of());
        assertEquals(items.toString(), 1, items.size());
        // Its status comes from the alarm, not from the task.
        assertTrue(items.get(0).status(), items.get(0).status().startsWith(
            CalendarAlarmLog.describeOutcome(context, snoozed)));
    }

    @Test
    public void plannedAlarmThatRangGetsItsStatusOnce() {
        final long begin = day + 9 * HOUR;
        final List<TodayAlarms.Item> items = merge(List.of(planned(begin, TodayAlarms.STATE_RANG, 42, begin)),
            List.of(entry(1, begin, CalendarAlarmLog.MISSED, 42, begin)), Map.of());
        assertEquals(1, items.size());
        assertEquals(context.getString(com.best.deskclock.R.string.alarm_log_missed)
            + " · " + TodayAlarms.time(context, begin), items.get(0).status());
    }

    @Test
    public void upcomingAlarmHasNoStatusAndPastOneWithoutLogSaysRang() {
        final long later = day + 15 * HOUR;
        final long earlier = day + 10 * HOUR;
        final List<TodayAlarms.Item> items = merge(List.of(
            planned(later, TodayAlarms.STATE_RINGS, 1, later),
            planned(earlier, TodayAlarms.STATE_RANG, 2, earlier)), List.of(), Map.of());
        // Sorted by time.
        assertEquals(earlier, items.get(0).time());
        assertEquals("✓ " + context.getString(com.best.deskclock.R.string.alarm_log_rang), items.get(0).status());
        assertEquals("", items.get(1).status());
    }

    @Test
    public void ringingAndSnoozedAlarmsSaySo() {
        final long begin = day + 11 * HOUR;
        final AlarmInstance ringing = new AlarmInstance(Calendar.getInstance(), 5L);
        ringing.mAlarmState = AlarmInstance.FIRED_STATE;
        final Calendar until = Calendar.getInstance();
        until.setTimeInMillis(now + 10 * 60_000);
        final AlarmInstance snoozed = new AlarmInstance(until, 6L);
        snoozed.mAlarmState = AlarmInstance.SNOOZE_STATE;
        final List<TodayAlarms.Item> items = merge(List.of(
                planned(begin, TodayAlarms.STATE_RANG, 1, begin),
                planned(begin + 60_000, TodayAlarms.STATE_RANG, 2, begin)),
            List.of(entry(1, begin, CalendarAlarmLog.RANG, 1, begin),
                entry(2, begin + 60_000, CalendarAlarmLog.SNOOZED, 2, begin)),
            Map.of(PROFILE + "|" + CalendarAlarmEvent.buildKey(1, begin) + "#0", ringing,
                PROFILE + "|" + CalendarAlarmEvent.buildKey(2, begin) + "#0", snoozed));
        assertEquals(2, items.size());
        assertEquals(TodayAlarms.STATE_ACTIVE, items.get(0).state());
        assertEquals(context.getString(com.best.deskclock.R.string.today_widget_ringing), items.get(0).status());
        assertEquals(TodayAlarms.STATE_ACTIVE, items.get(1).state());
        assertEquals(context.getString(com.best.deskclock.R.string.calendar_info_snoozed_until,
            TodayAlarms.time(context, now + 10 * 60_000)), items.get(1).status());
    }

    /** The phone test: an alarm at 05:55 vanished because its event rang again later that day. */
    @Test
    public void pastRingStaysNextToTheEventsUpcomingRing() {
        final long begin = day + 6 * HOUR;
        final long early = begin - 5 * 60_000;
        final long end = day + 18 * HOUR;
        final CalendarAlarmLog.Entry rang = entry(1, early, CalendarAlarmLog.RANG, 42, begin);
        rang.slot = CalendarAlarmLog.SLOT_EARLY;
        final CalendarAlarmLog.Entry dismissed = entry(2, early + 60_000, CalendarAlarmLog.DISMISSED, 42, begin);
        dismissed.slot = CalendarAlarmLog.SLOT_EARLY;
        final List<TodayAlarms.Item> items = merge(List.of(
                planned(early, TodayAlarms.STATE_RANG, 42, begin),
                planned(end, TodayAlarms.STATE_RINGS, 42, begin)),
            List.of(dismissed, rang), Map.of());
        assertEquals(items.toString(), 2, items.size());
        // 05:55 from the history, gray, with its status; the planned past ring is not doubled.
        assertEquals(early, items.get(0).time());
        assertEquals(TodayAlarms.STATE_RANG, items.get(0).state());
        assertTrue(items.get(0).status(), items.get(0).status().endsWith(TodayAlarms.time(context, early + 60_000)));
        assertEquals("Work", items.get(0).profile());
        assertEquals(begin + HOUR, items.get(0).end());
        // The ring at the end is still to come.
        assertEquals(end, items.get(1).time());
        assertEquals("", items.get(1).status());
    }

    /** First rang yesterday, snoozed past midnight: no history entry today, still a row. */
    @Test
    public void alarmSnoozedPastMidnightKeepsItsRow() {
        final long yesterday = day - HOUR;
        final Calendar until = Calendar.getInstance();
        until.setTimeInMillis(day + 5 * 60_000);
        final AlarmInstance snoozed = new AlarmInstance(until, 6L);
        snoozed.mAlarmState = AlarmInstance.SNOOZE_STATE;
        snoozed.mLabel = "Alarm: Dentist";
        final List<TodayAlarms.Item> items = merge(List.of(),
            List.of(entry(1, yesterday, CalendarAlarmLog.RANG, 42, yesterday)),
            Map.of(PROFILE + "|" + CalendarAlarmEvent.buildKey(42, yesterday) + "#0", snoozed));
        assertEquals(items.toString(), 1, items.size());
        assertEquals("Alarm: Dentist", items.get(0).title());
        assertEquals("Work", items.get(0).profile());
        assertEquals(TodayAlarms.STATE_ACTIVE, items.get(0).state());
        assertEquals(context.getString(com.best.deskclock.R.string.calendar_info_snoozed_until,
            TodayAlarms.time(context, day + 5 * 60_000)), items.get(0).status());
    }

    @Test
    public void parsesEventKeys() {
        assertArrayEquals(new long[]{42, 1_700_000_000_000L}, TodayAlarms.parseKey("42@1700000000000"));
        assertArrayEquals(new long[]{0, 0}, TodayAlarms.parseKey("broken"));
    }
}
