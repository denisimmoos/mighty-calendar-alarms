// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;

import com.best.deskclock.mighty.mute.GlobalMuteController;
import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;

import org.junit.Test;

import java.util.Calendar;
import java.util.List;
import java.util.Map;

/** Which alarms the morning agenda and the Today widget list, and how. */
public class TodayAlarmsTest {

    private static long at(int day, int hour, int minute) {
        final Calendar c = Calendar.getInstance();
        c.set(2026, Calendar.DECEMBER, day, hour, minute, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    private static CalendarProfile profile(long id, String name) {
        final CalendarProfile p = new CalendarProfile();
        p.id = id;
        p.name = name;
        p.enabled = true;
        p.ringAtStart = true;
        return p;
    }

    private static CalendarAlarmEvent event(long profileId, long eventId, long begin, String title) {
        final CalendarAlarmEvent e = new CalendarAlarmEvent(profileId, eventId, begin, title);
        e.end = begin + 3_600_000L;
        e.alarmId = 1;
        return e;
    }

    @Test
    public void listsOnlyTodaySortedByRingTime() {
        final CalendarProfile work = profile(1, "Work");
        final long now = at(8, 6, 0);
        final List<TodayAlarms.Item> items = TodayAlarms.collect(List.of(work), Map.of(1L, List.of(
            event(1, 10, at(8, 9, 20), "Team"),
            event(1, 11, at(8, 7, 30), "Wake up"),
            event(1, 12, at(9, 7, 30), "Tomorrow"),
            event(1, 13, at(7, 23, 0), "Yesterday"))), now, 0, 0);
        assertEquals(2, items.size());
        assertEquals("Wake up", items.get(0).title());
        assertEquals("Team", items.get(1).title());
        assertEquals("Work", items.get(0).profile());
    }

    @Test
    public void ringsWithTheOffsetBeforeTheStart() {
        final CalendarProfile work = profile(1, "Work");
        work.offsetEnabled = true;
        work.offsetMinutes = 10;
        work.ringAtStart = false;
        final CalendarAlarmEvent e = event(1, 10, at(8, 9, 0), "Team");
        assertEquals(at(8, 8, 50), (long) TodayAlarms.ringTimesOfDay(work, e, at(8, 0, 0), at(9, 0, 0)).get(0));
    }

    @Test
    public void anEventThatOnlyRingsAtItsEndShowsTheEnd() {
        final CalendarProfile work = profile(1, "Work");
        work.ringAtStart = false;
        work.ringAtEnd = true;
        final CalendarAlarmEvent e = event(1, 10, at(8, 9, 0), "Team");
        assertEquals(at(8, 10, 0), (long) TodayAlarms.ringTimesOfDay(work, e, at(8, 0, 0), at(9, 0, 0)).get(0));
    }

    @Test
    public void betweenTheStartAndTheEndAlarmTheEntryShowsTheEndAlarmAndStillRings() {
        // Issue #53: an event that rings at 09:00 and 10:00 is not "rang" at 09:30.
        final CalendarProfile work = profile(1, "Work");
        work.ringAtStart = true;
        work.ringAtEnd = true;
        final List<TodayAlarms.Item> items = TodayAlarms.collect(List.of(work), Map.of(1L, List.of(
            event(1, 10, at(8, 9, 0), "Team"))), at(8, 9, 30), 0, 0);
        assertEquals(1, items.size());
        assertEquals(at(8, 10, 0), items.get(0).time());
        assertEquals(TodayAlarms.STATE_RINGS, items.get(0).state());
    }

    @Test
    public void onceAllAlarmsOfTheDayRangTheEntryShowsTheLastOneAsRang() {
        final CalendarProfile work = profile(1, "Work");
        work.ringAtStart = true;
        work.ringAtEnd = true;
        final List<TodayAlarms.Item> items = TodayAlarms.collect(List.of(work), Map.of(1L, List.of(
            event(1, 10, at(8, 9, 0), "Team"))), at(8, 10, 30), 0, 0);
        assertEquals(at(8, 10, 0), items.get(0).time());
        assertEquals(TodayAlarms.STATE_RANG, items.get(0).state());
    }

    @Test
    public void states() {
        final long now = at(8, 7, 0);
        final CalendarProfile work = profile(1, "Work");
        final CalendarAlarmEvent e = event(1, 10, at(8, 9, 0), "Team");
        final long time = at(8, 9, 0);
        assertEquals(TodayAlarms.STATE_RINGS, TodayAlarms.state(work, e, time, now, 0, 0));
        assertEquals(TodayAlarms.STATE_RANG, TodayAlarms.state(work, e, time, at(8, 10, 0), 0, 0));
        // Global mute until 10:00 / Global off until 10:00.
        assertEquals(TodayAlarms.STATE_SILENT, TodayAlarms.state(work, e, time, now, 0, at(8, 10, 0)));
        assertEquals(TodayAlarms.STATE_OFF, TodayAlarms.state(work, e, time, now, at(8, 10, 0), 0));
        assertEquals(TodayAlarms.STATE_RINGS, TodayAlarms.state(work, e, time, now, at(8, 8, 0), 0));
        assertEquals(TodayAlarms.STATE_OFF, TodayAlarms.state(work, e, time, now,
            GlobalMuteController.FOREVER, 0));
        // The profile silenced, the alarm switched off, the profile off.
        work.silentUntil = CalendarProfile.SILENT_FOREVER;
        assertEquals(TodayAlarms.STATE_SILENT, TodayAlarms.state(work, e, time, now, 0, 0));
        work.silentUntil = 0;
        e.userEnabled = false;
        assertEquals(TodayAlarms.STATE_OFF, TodayAlarms.state(work, e, time, now, 0, 0));
        e.userEnabled = true;
        work.enabled = false;
        assertEquals(TodayAlarms.STATE_OFF, TodayAlarms.state(work, e, time, now, 0, 0));
        // Off until 08:00: rings again after that.
        work.offUntil = at(8, 8, 0);
        assertEquals(TodayAlarms.STATE_RINGS, TodayAlarms.state(work, e, time, now, 0, 0));
    }

    /** #75: a higher profile that is off and the lower one that rings its event: one row. */
    @Test
    public void listsAnEventOnceWhenAHigherProfileIsOff() {
        final CalendarProfile important = profile(1, "Important");
        important.enabled = false;
        final CalendarProfile work = profile(2, "Work");
        final long now = at(8, 6, 0);
        final List<TodayAlarms.Item> items = TodayAlarms.collect(List.of(important, work), Map.of(
            1L, List.of(event(1, 10, at(8, 9, 0), "Important meeting")),
            2L, List.of(event(2, 10, at(8, 9, 0), "Important meeting"))), now, 0, 0);
        assertEquals(1, items.size());
        assertEquals("Work", items.get(0).profile());
        assertEquals(TodayAlarms.STATE_RINGS, items.get(0).state());

        // Both off: still one row, of the higher profile.
        work.enabled = false;
        final List<TodayAlarms.Item> off = TodayAlarms.collect(List.of(important, work), Map.of(
            1L, List.of(event(1, 10, at(8, 9, 0), "Important meeting")),
            2L, List.of(event(2, 10, at(8, 9, 0), "Important meeting"))), now, 0, 0);
        assertEquals(1, off.size());
        assertEquals("Important", off.get(0).profile());
    }

    @Test
    public void agendaTimeIsTodayOrTomorrow() {
        assertEquals(at(8, 7, 0), MorningAgenda.nextTime(at(8, 6, 0), 7 * 60));
        assertEquals(at(9, 7, 0), MorningAgenda.nextTime(at(8, 7, 0), 7 * 60));
        assertEquals(at(9, 6, 15), MorningAgenda.nextTime(at(8, 22, 0), 6 * 60 + 15));
    }
}
