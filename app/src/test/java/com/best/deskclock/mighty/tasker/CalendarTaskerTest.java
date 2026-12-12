// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.mighty.calendar.CalendarAlarmLog;
import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Map;

/** The rules of the Tasker task (#77): which alarm, when it runs, what Tasker gets. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class CalendarTaskerTest {

    private static final long NOW = 1_800_000_000_000L;

    private static CalendarProfile profile(int when) {
        final CalendarProfile p = new CalendarProfile();
        p.name = "Work";
        p.calendarName = "Office";
        p.taskerEnabled = true;
        p.taskerTask = "Lights on";
        p.taskerWhen = when;
        return p;
    }

    @Test
    public void everyTaskerOptionStartsOff() {
        final CalendarProfile p = new CalendarProfile();
        assertFalse(p.taskerEnabled);
        assertEquals("", p.taskerTask);
        assertEquals(0, p.taskerWhen);
        assertFalse(p.taskerOnSnooze);
        assertFalse(p.taskerOnSnoozeRing);
        assertEquals(0, p.taskerOffUntil);
        assertFalse(CalendarTasker.shouldRun(p, CalendarTasker.WHEN_START, CalendarTasker.Kind.RING, false, NOW));
    }

    @Test
    public void theAlarmAtTheRingTimeIsBeforeTheStartOnlyWithAnOffset() {
        final CalendarProfile p = profile(0);
        assertEquals(CalendarTasker.WHEN_START, CalendarTasker.whenBit(CalendarAlarmLog.SLOT_EARLY, p, false));
        p.offsetEnabled = true;
        p.offsetMinutes = 10;
        assertEquals(CalendarTasker.WHEN_BEFORE_START, CalendarTasker.whenBit(CalendarAlarmLog.SLOT_EARLY, p, false));
        // An all-day event rings once, at its all-day time: that is its start.
        assertEquals(CalendarTasker.WHEN_START, CalendarTasker.whenBit(CalendarAlarmLog.SLOT_EARLY, p, true));
        assertEquals(CalendarTasker.WHEN_START, CalendarTasker.whenBit(CalendarAlarmLog.SLOT_START, p, false));
        assertEquals(CalendarTasker.WHEN_BEFORE_END, CalendarTasker.whenBit(CalendarAlarmLog.SLOT_BEFORE_END, p, false));
        assertEquals(CalendarTasker.WHEN_END, CalendarTasker.whenBit(CalendarAlarmLog.SLOT_END, p, false));
        assertEquals(0, CalendarTasker.whenBit(CalendarAlarmLog.SLOT_UNKNOWN, p, false));
    }

    @Test
    public void onlyTheChosenAlarmsStartTheTask() {
        final CalendarProfile p = profile(CalendarTasker.WHEN_BEFORE_START | CalendarTasker.WHEN_END);
        assertTrue(CalendarTasker.shouldRun(p, CalendarTasker.WHEN_BEFORE_START, CalendarTasker.Kind.RING, false, NOW));
        assertTrue(CalendarTasker.shouldRun(p, CalendarTasker.WHEN_END, CalendarTasker.Kind.RING, false, NOW));
        assertFalse(CalendarTasker.shouldRun(p, CalendarTasker.WHEN_START, CalendarTasker.Kind.RING, false, NOW));
        assertFalse(CalendarTasker.shouldRun(p, CalendarTasker.WHEN_BEFORE_END, CalendarTasker.Kind.RING, false, NOW));
        assertFalse(CalendarTasker.shouldRun(p, 0, CalendarTasker.Kind.RING, false, NOW));
    }

    @Test
    public void snoozeAndTheRingAfterItNeedTheirSwitches() {
        final CalendarProfile p = profile(CalendarTasker.WHEN_START);
        assertFalse(CalendarTasker.shouldRun(p, CalendarTasker.WHEN_START, CalendarTasker.Kind.SNOOZE, false, NOW));
        assertFalse(CalendarTasker.shouldRun(p, CalendarTasker.WHEN_START, CalendarTasker.Kind.SNOOZE_RING, false, NOW));
        p.taskerOnSnooze = true;
        assertTrue(CalendarTasker.shouldRun(p, CalendarTasker.WHEN_START, CalendarTasker.Kind.SNOOZE, false, NOW));
        assertFalse(CalendarTasker.shouldRun(p, CalendarTasker.WHEN_START, CalendarTasker.Kind.SNOOZE_RING, false, NOW));
        p.taskerOnSnoozeRing = true;
        assertTrue(CalendarTasker.shouldRun(p, CalendarTasker.WHEN_START, CalendarTasker.Kind.SNOOZE_RING, false, NOW));
        // Only for the chosen alarms.
        assertFalse(CalendarTasker.shouldRun(p, CalendarTasker.WHEN_END, CalendarTasker.Kind.SNOOZE, false, NOW));
    }

    @Test
    public void switchedOffOrWithoutTaskNothingRuns() {
        final CalendarProfile p = profile(CalendarTasker.WHEN_START);
        p.taskerTask = " ";
        assertFalse(CalendarTasker.shouldRun(p, CalendarTasker.WHEN_START, CalendarTasker.Kind.RING, false, NOW));
        p.taskerTask = "Lights on";
        p.taskerEnabled = false;
        assertFalse(CalendarTasker.shouldRun(p, CalendarTasker.WHEN_START, CalendarTasker.Kind.RING, false, NOW));
        assertFalse(CalendarTasker.shouldRun(null, CalendarTasker.WHEN_START, CalendarTasker.Kind.RING, false, NOW));
    }

    @Test
    public void offUntilEndsByItself() {
        final CalendarProfile p = profile(CalendarTasker.WHEN_START);
        p.taskerEnabled = false;
        p.taskerOffUntil = NOW + 60_000L;
        assertFalse(CalendarTasker.shouldRun(p, CalendarTasker.WHEN_START, CalendarTasker.Kind.RING, false, NOW));
        assertTrue(CalendarTasker.shouldRun(p, CalendarTasker.WHEN_START, CalendarTasker.Kind.RING, false, NOW + 60_000L));
    }

    @Test
    public void aProfileTestStartsTheTaskAtEveryAlarm() {
        final CalendarProfile p = profile(CalendarTasker.WHEN_END);
        assertTrue(CalendarTasker.shouldRun(p, CalendarTasker.WHEN_START, CalendarTasker.Kind.RING, true, NOW));
        assertEquals(CalendarTasker.TRIGGER_TEST, CalendarTasker.trigger(CalendarTasker.Kind.RING, CalendarTasker.WHEN_START, true));
    }

    @Test
    public void triggerSaysWhatHappened() {
        assertEquals("before_start", CalendarTasker.trigger(CalendarTasker.Kind.RING, CalendarTasker.WHEN_BEFORE_START, false));
        assertEquals("start", CalendarTasker.trigger(CalendarTasker.Kind.RING, CalendarTasker.WHEN_START, false));
        assertEquals("before_end", CalendarTasker.trigger(CalendarTasker.Kind.RING, CalendarTasker.WHEN_BEFORE_END, false));
        assertEquals("end", CalendarTasker.trigger(CalendarTasker.Kind.RING, CalendarTasker.WHEN_END, false));
        assertEquals("snooze", CalendarTasker.trigger(CalendarTasker.Kind.SNOOZE, CalendarTasker.WHEN_END, false));
        assertEquals("snooze_ring", CalendarTasker.trigger(CalendarTasker.Kind.SNOOZE_RING, CalendarTasker.WHEN_END, false));
    }

    @Test
    public void taskerGetsEveryVariable() {
        final Application context = ApplicationProvider.getApplicationContext();
        final CalendarAlarmEvent event = new CalendarAlarmEvent(1, 42, NOW, "Alarm: Dentist");
        event.end = NOW + 30 * 60_000L;
        final Map<String, String> v = CalendarTasker.variables(context, "snooze", CalendarTasker.WHEN_START, event,
            profile(CalendarTasker.WHEN_START), "Room 1", "Bring the card", 2, 10);
        assertEquals("[mca_trigger, mca_alarm, mca_title, mca_location, mca_description, mca_start, mca_end, "
            + "mca_start_text, mca_end_text, mca_all_day, mca_calendar, mca_profile, mca_snooze_count, "
            + "mca_snooze_minutes, mca_test]", v.keySet().toString());
        assertEquals("snooze", v.get("mca_trigger"));
        assertEquals("start", v.get("mca_alarm"));
        assertEquals("Alarm: Dentist", v.get("mca_title"));
        assertEquals("Room 1", v.get("mca_location"));
        assertEquals("Bring the card", v.get("mca_description"));
        assertEquals(String.valueOf(NOW / 1000), v.get("mca_start"));
        assertEquals(String.valueOf(NOW / 1000 + 1800), v.get("mca_end"));
        assertFalse(v.get("mca_start_text").isEmpty());
        assertFalse(v.get("mca_end_text").isEmpty());
        assertEquals("false", v.get("mca_all_day"));
        assertEquals("Office", v.get("mca_calendar"));
        assertEquals("Work", v.get("mca_profile"));
        assertEquals("2", v.get("mca_snooze_count"));
        assertEquals("10", v.get("mca_snooze_minutes"));
        assertEquals("false", v.get("mca_test"));
        // Every name is lower case and starts with mca_.
        for (String name : v.keySet()) {
            assertEquals(name, name.toLowerCase(java.util.Locale.ROOT));
            assertTrue(name.startsWith("mca_"));
        }
    }
}
