// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.timer;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Disk view vibrations at full minutes (Denis, 2026-11-30). */
public class TimerDiskVibrationsTest {

    @Test
    public void onlyEveryMinuteVibratesOnceEachMinute() {
        assertEquals(1, TimerDiskVibrations.buzzes(24, true, false));
        assertEquals(1, TimerDiskVibrations.buzzes(25, true, false));
    }

    @Test
    public void onlyEveryFiveMinutesVibratesTwiceOnMultiplesOf5() {
        assertEquals(2, TimerDiskVibrations.buzzes(25, false, true));
        assertEquals(0, TimerDiskVibrations.buzzes(24, false, true));
    }

    @Test
    public void bothOnVibrateOnceOrTwice() {
        assertEquals(1, TimerDiskVibrations.buzzes(24, true, true));
        assertEquals(2, TimerDiskVibrations.buzzes(20, true, true));
    }

    @Test
    public void nothingAtTheEndOrWhenOff() {
        assertEquals(0, TimerDiskVibrations.buzzes(0, true, true));
        assertEquals(0, TimerDiskVibrations.buzzes(5, false, false));
    }

    @Test
    public void minutesLeftRoundUp() {
        assertEquals(24, TimerDiskVibrations.minutesLeftRoundedUp(24 * 60_000L));
        assertEquals(25, TimerDiskVibrations.minutesLeftRoundedUp(24 * 60_000L + 1));
        assertEquals(0, TimerDiskVibrations.minutesLeftRoundedUp(0));
    }

    @Test
    public void sinceStartCountsMinutesFromTheSetTime() {
        final long set = 4 * 60_000L + 23_000L;
        // Set 4:23: one minute has passed at 3:23 left, two at 2:23.
        assertEquals(0, TimerDiskVibrations.minutesSinceStart(set, 3 * 60_000L + 23_001L));
        assertEquals(1, TimerDiskVibrations.minutesSinceStart(set, 3 * 60_000L + 23_000L));
        assertEquals(2, TimerDiskVibrations.minutesSinceStart(set, 2 * 60_000L + 23_000L));
    }
}
