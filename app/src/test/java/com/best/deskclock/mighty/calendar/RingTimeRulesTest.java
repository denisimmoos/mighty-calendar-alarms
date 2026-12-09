// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * The ring-time rules shared by the calendar check and the screens: end alarms of very short
 * events (#70).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class RingTimeRulesTest {

    private static final long MINUTE = 60_000L;
    /** 10:00 on some day, on the minute. */
    private static final long TEN = 1_000_000L * MINUTE;

    private static CalendarAlarmEvent event(long begin, long end) {
        final CalendarAlarmEvent e = new CalendarAlarmEvent(1, 1, begin, "Alarm: Stand-up");
        e.end = end;
        e.alarmId = 10;
        return e;
    }

    /** #70: a check during the first minute of a 1-minute event keeps its end alarm. */
    @Test
    public void endAlarmOfAOneMinuteEventDoesNotDependOnWhenTheCheckRuns() {
        final CalendarProfile profile = new CalendarProfile();
        profile.ringAtEnd = true;
        final CalendarAlarmEvent e = event(TEN, TEN + MINUTE);
        assertTrue(CalendarAlarmSync.ringsAtEnd(profile, e));
        // An event that starts and ends in the same minute has no end alarm.
        assertFalse(CalendarAlarmSync.ringsAtEnd(profile, event(TEN, TEN + 30_000)));
        profile.ringAtEnd = false;
        assertFalse(CalendarAlarmSync.ringsAtEnd(profile, e));
    }

    /** #70: the alarm before the end, due in the first minute of the event, is kept. */
    @Test
    public void alarmBeforeTheEndInTheFirstMinuteIsKept() {
        final CalendarProfile profile = new CalendarProfile();
        profile.ringAtStart = true;
        profile.ringBeforeEnd = true;
        profile.endOffsetMinutes = 5;
        // 10:00–10:06, 5 minutes before the end: 10:01, a minute after the start alarm.
        assertTrue(CalendarAlarmSync.ringsBeforeEnd(profile, event(TEN, TEN + 6 * MINUTE)));
        // 10:00–10:05: 5 minutes before the end is the start, which already rings.
        assertFalse(CalendarAlarmSync.ringsBeforeEnd(profile, event(TEN, TEN + 5 * MINUTE)));
    }

}
