// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import android.content.SharedPreferences;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.mighty.backup.PreferenceCleanup;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Issue #26: flipping the phone does nothing unless the user chose an action. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class FlipActionDefaultTest {

    private SharedPreferences prefs() {
        return DeskClockApplication.getDefaultSharedPreferences(ApplicationProvider.getApplicationContext());
    }

    @Test
    public void noStoredValueMeansNothing() {
        // The app started (Robolectric runs onCreate) and wrote no flip value.
        assertFalse(prefs().contains(PreferencesKeys.KEY_FLIP_ACTION));
        assertEquals(0, SettingsDAO.getFlipAction(prefs()));
    }

    @Test
    public void storedChoicesStayAsTheyAre() {
        for (String stored : new String[] {"0", "1", "2"}) {
            prefs().edit().putString(PreferencesKeys.KEY_FLIP_ACTION, stored).commit();
            PreferenceCleanup.cleanUp(prefs());
            assertEquals(stored, prefs().getString(PreferencesKeys.KEY_FLIP_ACTION, null));
        }
    }

    @Test
    public void oldMigrationFlagIsRemoved() {
        prefs().edit().putBoolean("key_flip_snooze_default_applied", true).commit();
        PreferenceCleanup.cleanUp(prefs());
        assertFalse(prefs().contains("key_flip_snooze_default_applied"));
    }
}
