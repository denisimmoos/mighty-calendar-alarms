// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Map;
import java.util.Set;

/** Impossible numbers in the settings, for example from an edited backup, crash nothing (#132). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class DamagedSettingsTest {

    private final SharedPreferences mPrefs = ApplicationProvider.getApplicationContext()
        .getSharedPreferences("damaged_test", Context.MODE_PRIVATE);

    @Test
    public void impossibleNumbersCrashNothing() {
        for (int number : new int[]{-1, 9, Integer.MAX_VALUE, Integer.MIN_VALUE}) {
            mPrefs.edit().putStringSet("sw_ids", Set.of("1")).putInt("sw_state_1", number)
                .putInt("sw_lap_num_1", number).putInt("sort_preference", number)
                .putInt("number_of_cities", number).commit();
            assertTrue(StopwatchDAO.getStopwatches(mPrefs).get(0).isReset());
            assertTrue(StopwatchDAO.getLaps(mPrefs, 1).size() <= 100);
            assertEquals(DataModel.CitySort.NAME, SettingsDAO.getCitySort(mPrefs));
            assertTrue(CityDAO.getSelectedCities(mPrefs, Map.of()).isEmpty());
        }
    }

    @Test
    public void anUnreadableAddTimeButtonAddsOneMinute() {
        final Timer timer = TimerDAO.addTimer(mPrefs, new Timer(-1, Timer.State.RESET, 60_000, 60_000,
            Timer.UNUSED, Timer.UNUSED, 60_000, "", "x", false));
        assertEquals(timer.getId(), TimerDAO.getTimers(mPrefs).get(0).getId());
        assertEquals("60", TimerDAO.getTimers(mPrefs).get(0).getButtonTime());
    }
}
