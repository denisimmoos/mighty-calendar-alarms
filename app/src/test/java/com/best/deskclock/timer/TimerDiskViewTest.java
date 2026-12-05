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
        // 9 o'clock is 15:00, 6 o'clock 30:00, 3 o'clock 45:00.
        assertEquals(15 * 60, TimerDiskView.secondsForAngle(270, 14 * 60));
        assertEquals(30 * 60, TimerDiskView.secondsForAngle(180, 30 * 60));
        assertEquals(45 * 60, TimerDiskView.secondsForAngle(90, 44 * 60));
    }

    /** #34: dragging sets seconds, 0.1 degrees each. */
    @Test
    public void handleAngleGivesSeconds() {
        // 4:30 is 27 degrees counter-clockwise from 12.
        assertEquals(4 * 60 + 30, TimerDiskView.secondsForAngle(360 - 27, 4 * 60));
        assertEquals(10 * 60 + 7, TimerDiskView.secondsForAngle(360 - 60.7, 10 * 60));
        assertEquals(10 * 60 + 53, TimerDiskView.secondsForAngle(360 - 65.3, 10 * 60));
    }

    /** #34: close to a whole minute the handle lands on it. */
    @Test
    public void wholeMinutesStayEasyToHit() {
        assertEquals(10 * 60, TimerDiskView.secondsForAngle(360 - 60.2, 10 * 60));
        assertEquals(10 * 60, TimerDiskView.secondsForAngle(360 - 59.8, 10 * 60));
        assertEquals(10 * 60 + 3, TimerDiskView.secondsForAngle(360 - 60.3, 10 * 60));
    }

    @Test
    public void handleDoesNotJumpAcross12() {
        // Dragging past 60:00 stays at 60:00, dragging below 0:01 stays at 0:01.
        assertEquals(3600, TimerDiskView.secondsForAngle(350, 59 * 60));
        assertEquals(1, TimerDiskView.secondsForAngle(10, 2 * 60));
        assertEquals(3600, TimerDiskView.secondsForAngle(0, 58 * 60));
        assertEquals(1, TimerDiskView.secondsForAngle(0, 2 * 60));
        assertEquals(1, TimerDiskView.secondsForAngle(359.9, 5));
    }
}
