// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static com.best.deskclock.mighty.calendar.CalendarSyncButton.PENDING_GRACE_MS;
import static com.best.deskclock.mighty.calendar.CalendarSyncButton.shouldSpin;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CalendarSyncButtonTest {

    private static final long NOW = 1_000_000L;

    @Test
    public void staysStillWhenNothingSyncs() {
        assertFalse(shouldSpin(false, false, false, 0, NOW));
        // A sync that someone else queued (for example while offline) doesn't spin or block it.
        assertFalse(shouldSpin(false, true, false, 0, NOW));
    }

    @Test
    public void spinsWhileAnySyncRuns() {
        // Also when Android or another app started it.
        assertTrue(shouldSpin(true, false, false, 0, NOW));
        assertTrue(shouldSpin(true, true, false, NOW - 10 * PENDING_GRACE_MS, NOW));
    }

    @Test
    public void tapSpinsUntilTheCheckIsDoneAndAtLeastOneTurn() {
        assertTrue(shouldSpin(false, false, true, NOW - 5_000, NOW));
        assertTrue(shouldSpin(false, false, false, NOW - 500, NOW));
        assertFalse(shouldSpin(false, false, false, NOW - 1_500, NOW));
    }

    @Test
    public void tappedSyncThatWaitsToStartSpinsOnlyForAWhile() {
        assertTrue(shouldSpin(false, true, false, NOW - 5_000, NOW));
        assertFalse(shouldSpin(false, true, false, NOW - PENDING_GRACE_MS - 1, NOW));
    }
}
