package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Focus (#112): which events turn Do Not Disturb on, until when, and when to look again. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class CalendarFocusTest {

    private static final long MIN = 60_000L;
    private static final long NOW = 1_800_000_000_000L;

    private static CalendarProfile profile(long id) {
        final CalendarProfile profile = new CalendarProfile();
        profile.id = id;
        profile.focusEnabled = true;
        return profile;
    }

    private static long sRowId = 100;

    private static CalendarAlarmEvent event(long profileId, long begin, long end) {
        final CalendarAlarmEvent event = new CalendarAlarmEvent(profileId, sRowId, begin, "Meeting " + sRowId);
        event.id = sRowId++;
        event.end = end;
        return event;
    }

    private static CalendarFocus.Plan plan(List<CalendarProfile> profiles, List<CalendarAlarmEvent> events) {
        return CalendarFocus.plan(CalendarFocus.windows(profiles, events, NOW, false), NOW, Set.of(), Set.of(),
            id -> false);
    }

    @Test
    public void runningEventTurnsFocusOnUntilItsEnd() {
        final CalendarAlarmEvent running = event(1, NOW - 10 * MIN, NOW + 20 * MIN);
        final CalendarFocus.Plan plan = plan(List.of(profile(1)), List.of(running));
        assertTrue(plan.isOn());
        assertEquals(Set.of(CalendarFocus.id(running)), plan.activeIds());
        assertEquals(NOW + 20 * MIN, plan.activeEnd());
        // Look again at the end.
        assertEquals(NOW + 20 * MIN, plan.nextWake());
        assertEquals(CalendarProfile.FOCUS_ALARMS_ONLY, plan.filter());
    }

    @Test
    public void laterEventOnlyPlansTheStart() {
        final CalendarFocus.Plan plan = plan(List.of(profile(1)), List.of(event(1, NOW + 60 * MIN, NOW + 90 * MIN)));
        assertFalse(plan.isOn());
        assertEquals(NOW + 60 * MIN, plan.nextWake());
    }

    @Test
    public void overlappingEventsKeepFocusOnUntilTheLastEnds() {
        final CalendarAlarmEvent first = event(1, NOW - 30 * MIN, NOW + 10 * MIN);
        final CalendarAlarmEvent second = event(1, NOW - 5 * MIN, NOW + 45 * MIN);
        final CalendarFocus.Plan plan = plan(List.of(profile(1)), List.of(first, second));
        assertEquals(NOW + 45 * MIN, plan.activeEnd());
        assertEquals(CalendarFocus.id(second), plan.main().id());
        // The first end is looked at too: Focus then stays on for the second.
        assertEquals(NOW + 10 * MIN, plan.nextWake());
        final CalendarFocus.Plan later = CalendarFocus.plan(
            CalendarFocus.windows(List.of(profile(1)), List.of(first, second), NOW + 10 * MIN, false),
            NOW + 10 * MIN, Set.of(), plan.activeIds(), id -> false);
        assertEquals(Set.of(CalendarFocus.id(second)), later.activeIds());
    }

    @Test
    public void deletedEventEndsFocus() {
        // The calendar check removed the event's row: nothing is left to keep Focus on.
        final CalendarFocus.Plan plan = CalendarFocus.plan(
            CalendarFocus.windows(List.of(profile(1)), new ArrayList<>(), NOW, false), NOW, Set.of(),
            Set.of("1/42/7@0"), id -> false);
        assertFalse(plan.isOn());
        assertEquals(0, plan.nextWake());
    }

    @Test
    public void allDayEventsGetNoFocus() {
        // All-day events are stored without an end.
        final CalendarAlarmEvent allDay = event(1, NOW - 60 * MIN, 0);
        assertTrue(CalendarFocus.windows(List.of(profile(1)), List.of(allDay), NOW, false).isEmpty());
    }

    @Test
    public void focusSwitchedOffPausedOrGlobalOffGetsNoFocus() {
        final CalendarAlarmEvent running = event(1, NOW - MIN, NOW + MIN);
        final CalendarProfile focusOff = profile(1);
        focusOff.focusEnabled = false;
        assertTrue(CalendarFocus.windows(List.of(focusOff), List.of(running), NOW, false).isEmpty());

        final CalendarProfile focusOffUntil = profile(1);
        focusOffUntil.focusEnabled = false;
        focusOffUntil.focusOffUntil = NOW + 60 * MIN;
        assertTrue(CalendarFocus.windows(List.of(focusOffUntil), List.of(running), NOW, false).isEmpty());
        // The "Off until" time has passed: Focus is on again.
        focusOffUntil.focusOffUntil = NOW - MIN;
        assertEquals(1, CalendarFocus.windows(List.of(focusOffUntil), List.of(running), NOW, false).size());

        final CalendarProfile paused = profile(1);
        paused.enabled = false;
        paused.offUntil = NOW + 60 * MIN;
        assertTrue(CalendarFocus.windows(List.of(paused), List.of(running), NOW, false).isEmpty());

        assertTrue(CalendarFocus.windows(List.of(profile(1)), List.of(running), NOW, true).isEmpty());
    }

    @Test
    public void singleAlarmSwitchedOffGetsNoFocus() {
        final CalendarAlarmEvent running = event(1, NOW - MIN, NOW + MIN);
        running.userEnabled = false;
        assertTrue(CalendarFocus.windows(List.of(profile(1)), List.of(running), NOW, false).isEmpty());
    }

    @Test
    public void wifiAwayAtTheStartKeepsFocusOffButNotOnceItRuns() {
        final CalendarAlarmEvent running = event(1, NOW - MIN, NOW + 30 * MIN);
        final List<CalendarFocus.Window> windows = CalendarFocus.windows(List.of(profile(1)), List.of(running), NOW, false);
        assertFalse(CalendarFocus.plan(windows, NOW, Set.of(), Set.of(), id -> true).isOn());
        // Already on: a later check without a fresh scan doesn't end it.
        assertTrue(CalendarFocus.plan(windows, NOW, Set.of(), Set.of(CalendarFocus.id(running)), id -> true).isOn());
    }

    @Test
    public void endedByTheUserStaysOffForThatEvent() {
        final CalendarAlarmEvent running = event(1, NOW - MIN, NOW + 30 * MIN);
        final CalendarAlarmEvent next = event(1, NOW + 60 * MIN, NOW + 90 * MIN);
        final CalendarFocus.Plan plan = CalendarFocus.plan(
            CalendarFocus.windows(List.of(profile(1)), List.of(running, next), NOW, false), NOW,
            Set.of(CalendarFocus.id(running)), Set.of(CalendarFocus.id(running)), id -> false);
        assertFalse(plan.isOn());
        assertNull(plan.main());
        // The next event starts Focus again.
        assertEquals(NOW + 60 * MIN, plan.nextWake());
    }

    @Test
    public void alarmsOnlyWinsOverPriority() {
        final CalendarProfile priority = profile(1);
        priority.focusFilter = CalendarProfile.FOCUS_PRIORITY;
        final CalendarFocus.Plan alone = plan(List.of(priority), List.of(event(1, NOW - MIN, NOW + MIN)));
        assertEquals(CalendarProfile.FOCUS_PRIORITY, alone.filter());

        final CalendarFocus.Plan both = plan(List.of(priority, profile(2)),
            List.of(event(1, NOW - MIN, NOW + MIN), event(2, NOW - MIN, NOW + MIN)));
        assertEquals(CalendarProfile.FOCUS_ALARMS_ONLY, both.filter());
        assertEquals(Set.of(1L, 2L), both.activeProfiles());
    }

    @Test
    public void nextFocusForTheProfileCardHasBeginAndEnd() {
        final CalendarProfile p = profile(1);
        final List<CalendarAlarmEvent> events = List.of(event(1, NOW + 120 * MIN, NOW + 150 * MIN),
            event(1, NOW + 60 * MIN, NOW + 90 * MIN), event(1, NOW + 30 * MIN, 0));
        assertEquals(new CalendarFocus.Times(NOW + 60 * MIN, NOW + 90 * MIN), CalendarFocus.nextFor(p, events, NOW));
        // Off until after the first one: the card names the one after it.
        p.focusEnabled = false;
        p.focusOffUntil = NOW + 100 * MIN;
        assertEquals(new CalendarFocus.Times(NOW + 120 * MIN, NOW + 150 * MIN), CalendarFocus.nextFor(p, events, NOW));
        p.focusOffUntil = 0;
        assertNull(CalendarFocus.nextFor(p, events, NOW));
    }

    @Test
    public void overlapBeginsAtTheEarliestStart() {
        final CalendarFocus.Plan plan = plan(List.of(profile(1)),
            List.of(event(1, NOW - 30 * MIN, NOW + 10 * MIN), event(1, NOW - 5 * MIN, NOW + 45 * MIN)));
        assertEquals(NOW - 30 * MIN, plan.activeBegin());
        assertEquals(NOW + 45 * MIN, plan.activeEnd());
    }

    @Test
    public void isUsedCountsProfilesOffUntilASetTime() {
        final CalendarProfile none = new CalendarProfile();
        assertFalse(CalendarFocus.isUsed(List.of(none)));
        final CalendarProfile paused = new CalendarProfile();
        paused.focusOffUntil = NOW;
        assertTrue(CalendarFocus.isUsed(List.of(none, paused)));
    }

    @Test
    public void idNamesProfileRowAndOccurrence() {
        final CalendarAlarmEvent event = event(3, NOW, NOW + MIN);
        event.eventKey = CalendarAlarmEvent.buildKey(9, NOW);
        final String id = CalendarFocus.id(event);
        assertEquals(3, CalendarFocus.profileOf(id));
        // Moved: same row id, other start, other id.
        event.eventKey = CalendarAlarmEvent.buildKey(9, NOW + MIN);
        assertFalse(id.equals(CalendarFocus.id(event)));
        // Stored by an older build: only a row id.
        assertEquals(CalendarProfile.INVALID_ID, CalendarFocus.profileOf("42"));
    }

    @Test
    public void offUntilEndIsAWakeUp() {
        final CalendarProfile paused = profile(1);
        paused.focusEnabled = false;
        paused.focusOffUntil = NOW + 5 * MIN;
        // The running event gets Focus only after the "Off until" end: look again then.
        final CalendarFocus.Plan plan = plan(List.of(paused), List.of(event(1, NOW - MIN, NOW + 60 * MIN)));
        assertFalse(plan.isOn());
        assertEquals(NOW + 5 * MIN, CalendarFocus.nextWake(plan, List.of(paused), NOW));
        // Over already, or Focus simply on: no extra wake-up.
        paused.focusOffUntil = NOW - MIN;
        assertEquals(plan.nextWake(), CalendarFocus.nextWake(plan, List.of(paused), NOW));
    }
}
