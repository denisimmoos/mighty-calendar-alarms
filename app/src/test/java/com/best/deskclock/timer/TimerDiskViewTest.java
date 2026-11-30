// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.timer;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The 60-minute face of the disk timer and its handle. */
public class TimerDiskViewTest {

    @Test
    public void diskCoversTheMinutesLeftOutOf60() {
        assertEquals(0f, TimerDiskView.fraction(-5000), 0f);
        assertEquals(0.25f, TimerDiskView.fraction(15 * 60_000L), 1e-6f);
        assertEquals(1f, TimerDiskView.fraction(60 * 60_000L), 0f);
        // More than an hour left: the disk stays full.
        assertEquals(1f, TimerDiskView.fraction(90 * 60_000L), 0f);
    }

    @Test
    public void handleAngleGivesMinutesCounterClockwise() {
        // 9 o'clock is 15 minutes, 6 o'clock 30, 3 o'clock 45.
        assertEquals(15, TimerDiskView.minutesForAngle(270, 14));
        assertEquals(30, TimerDiskView.minutesForAngle(180, 30));
        assertEquals(45, TimerDiskView.minutesForAngle(90, 44));
    }

    @Test
    public void handleDoesNotJumpAcross12() {
        // Dragging past 60 stays at 60, dragging below 1 stays at 1.
        assertEquals(60, TimerDiskView.minutesForAngle(350, 59));
        assertEquals(1, TimerDiskView.minutesForAngle(10, 2));
        assertEquals(60, TimerDiskView.minutesForAngle(0, 58));
        assertEquals(1, TimerDiskView.minutesForAngle(0, 2));
    }
}
