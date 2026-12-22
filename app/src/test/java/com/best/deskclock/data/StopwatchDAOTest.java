// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.List;

/** Stopwatches and their laps survive a restart of the app, also those of the old single stopwatch. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class StopwatchDAOTest {

    private final SharedPreferences mPrefs = ApplicationProvider.getApplicationContext()
        .getSharedPreferences("stopwatch_test", Context.MODE_PRIVATE);

    private static Stopwatch stopwatch(Stopwatch.State state, long accumulated, String label) {
        return new Stopwatch(Stopwatch.UNUSED_ID, state, Stopwatch.UNUSED, Stopwatch.UNUSED, accumulated, label);
    }

    @Test
    public void aNewAppHasOneStoppedStopwatch() {
        final List<Stopwatch> stopwatches = StopwatchDAO.getStopwatches(mPrefs);
        assertEquals(1, stopwatches.size());
        assertTrue(stopwatches.get(0).isReset());
        assertEquals(0, stopwatches.get(0).getId());
        // Read again: still the same one, not a second.
        assertEquals(stopwatches, StopwatchDAO.getStopwatches(mPrefs));
    }

    @Test
    public void everyValueIsReadBackInTheOrderOfCreation() {
        final Stopwatch run = StopwatchDAO.addStopwatch(mPrefs,
            new Stopwatch(Stopwatch.UNUSED_ID, Stopwatch.State.RUNNING, 10, 20, 5000, "Run"));
        final Stopwatch swim = StopwatchDAO.addStopwatch(mPrefs, stopwatch(Stopwatch.State.PAUSED, 7000, null));
        assertEquals(List.of(run, swim), StopwatchDAO.getStopwatches(mPrefs));

        final Stopwatch renamed = swim.setLabel("Swim");
        StopwatchDAO.updateStopwatch(mPrefs, renamed);
        assertEquals(List.of(run, renamed), StopwatchDAO.getStopwatches(mPrefs));

        // A reset stopwatch keeps its name, not its time.
        StopwatchDAO.updateStopwatch(mPrefs, renamed.reset());
        final Stopwatch reset = StopwatchDAO.getStopwatches(mPrefs).get(1);
        assertTrue(reset.isReset());
        assertEquals(0, reset.getAccumulatedTime());
        assertEquals("Swim", reset.getLabel());
    }

    @Test
    public void lapsComeNewestFirstAndBelongToTheirStopwatch() {
        StopwatchDAO.addLap(mPrefs, 1, 1, 1000);
        StopwatchDAO.addLap(mPrefs, 1, 2, 2500);
        // Stopwatch 11, lap 1 and stopwatch 1, lap 11 must not share a place.
        StopwatchDAO.addLap(mPrefs, 11, 1, 99);
        final List<Lap> laps = StopwatchDAO.getLaps(mPrefs, 1);
        assertEquals(2, laps.size());
        assertEquals(2, laps.get(0).getLapNumber());
        assertEquals(1500, laps.get(0).getLapTime());
        assertEquals(2500, laps.get(0).getAccumulatedTime());
        assertEquals(1000, laps.get(1).getLapTime());

        StopwatchDAO.clearLaps(mPrefs, 1);
        assertTrue(StopwatchDAO.getLaps(mPrefs, 1).isEmpty());
        assertEquals(1, StopwatchDAO.getLaps(mPrefs, 11).size());
    }

    @Test
    public void removingTheSelectedStopwatchSelectsAnotherAndLeavesNothingBehind() {
        final Stopwatch first = StopwatchDAO.addStopwatch(mPrefs, stopwatch(Stopwatch.State.PAUSED, 1, "One"));
        final Stopwatch second = StopwatchDAO.addStopwatch(mPrefs, stopwatch(Stopwatch.State.PAUSED, 2, "Two"));
        StopwatchDAO.setSelectedStopwatchId(mPrefs, second.getId());
        StopwatchDAO.addLap(mPrefs, second.getId(), 1, 1);

        StopwatchDAO.removeStopwatch(mPrefs, second);
        assertEquals(List.of(first), StopwatchDAO.getStopwatches(mPrefs));
        assertEquals(first.getId(), StopwatchDAO.getSelectedStopwatchId(mPrefs));

        StopwatchDAO.removeStopwatch(mPrefs, first);
        assertTrue("left over: " + mPrefs.getAll(), mPrefs.getAll().isEmpty());
    }

    /** A negative time (a clock that jumped) is reset instead of shown. */
    @Test
    public void badTimesAreReset() {
        StopwatchDAO.addStopwatch(mPrefs, stopwatch(Stopwatch.State.PAUSED, -5, "Run"));
        final Stopwatch read = StopwatchDAO.getStopwatches(mPrefs).get(0);
        assertTrue(read.isReset());
        assertEquals("Run", read.getLabel());
    }

    @Test
    public void theOldSingleStopwatchKeepsItsTimeAndLaps() {
        mPrefs.edit().putInt("sw_state", Stopwatch.State.PAUSED.ordinal())
            .putLong("sw_accum_time", 4000).putInt("sw_lap_num", 2)
            .putLong("sw_lap_time_1", 1000).putLong("sw_lap_time_2", 3000).commit();
        final List<Stopwatch> stopwatches = StopwatchDAO.getStopwatches(mPrefs);
        assertEquals(1, stopwatches.size());
        assertTrue(stopwatches.get(0).isPaused());
        assertEquals(4000, stopwatches.get(0).getTotalTime());
        assertNull(stopwatches.get(0).getLabel());
        final List<Lap> laps = StopwatchDAO.getLaps(mPrefs, stopwatches.get(0).getId());
        assertEquals(2, laps.size());
        assertEquals(2000, laps.get(0).getLapTime());
        assertFalse(mPrefs.contains("sw_state"));
        assertFalse(mPrefs.contains("sw_lap_time_1"));
    }
}
