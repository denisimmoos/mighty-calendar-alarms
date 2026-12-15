// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.tiles;

import static com.best.deskclock.settings.PreferencesDefaultValues.VISIBLE_TAB_CLOCK;
import static com.best.deskclock.settings.PreferencesDefaultValues.VISIBLE_TAB_STOPWATCH;
import static com.best.deskclock.settings.PreferencesDefaultValues.VISIBLE_TAB_TIMER;
import static com.best.deskclock.settings.PreferencesKeys.KEY_VISIBLE_TABS;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.service.quicksettings.Tile;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.uidata.UiDataModel;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Set;

/**
 * Pins what the stopwatch and timer quick-settings tiles show and do. Written before their shared
 * code moved into one base class (#95). Android 13, where a tap opens the app with an intent.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class TileServicesTest {

    private Context mContext;

    @Before
    public void setUp() {
        mContext = ApplicationProvider.getApplicationContext();
        DataModel.getDataModel().resetStopwatch();
    }

    @After
    public void tearDown() {
        DataModel.getDataModel().resetStopwatch();
    }

    @Test
    public void stopwatchTileStartsAndPausesTheStopwatch() {
        final StopwatchTileService service = Robolectric.setupService(StopwatchTileService.class);
        final Tile tile = service.getQsTile();

        service.onStartListening();
        assertEquals(Tile.STATE_INACTIVE, tile.getState());
        assertEquals(mContext.getString(R.string.shortcut_start_stopwatch_short), tile.getSubtitle());

        service.onClick();
        assertTrue(DataModel.getDataModel().getStopwatch().isRunning());
        assertEquals(UiDataModel.Tab.STOPWATCH, UiDataModel.getUiDataModel().getSelectedTab());
        service.onStartListening();
        assertEquals(Tile.STATE_ACTIVE, tile.getState());
        assertEquals(mContext.getString(R.string.shortcut_pause_stopwatch_short), tile.getSubtitle());

        service.onClick();
        assertFalse(DataModel.getDataModel().getStopwatch().isRunning());
        service.onStopListening();
        assertEquals(Tile.STATE_ACTIVE, tile.getState());
        assertEquals(mContext.getString(R.string.shortcut_start_stopwatch_short), tile.getSubtitle());
    }

    @Test
    public void timerTileOpensTheTimersAndCountsThem() {
        final TimerTileService service = Robolectric.setupService(TimerTileService.class);
        final Tile tile = service.getQsTile();
        final int count = DataModel.getDataModel().getTimers().size();

        service.onTileAdded();
        assertEquals(mContext.getResources().getQuantityString(R.plurals.timers_in_use, count, count),
            tile.getSubtitle());

        service.onClick();
        assertEquals(UiDataModel.Tab.TIMERS, UiDataModel.getUiDataModel().getSelectedTab());
    }

    @Test
    public void tilesAreUnavailableWhenTheirTabIsHidden() {
        DeskClockApplication.getDefaultSharedPreferences(mContext).edit()
            .putStringSet(KEY_VISIBLE_TABS, Set.of(VISIBLE_TAB_CLOCK)).commit();
        try {
            final StopwatchTileService stopwatch = Robolectric.setupService(StopwatchTileService.class);
            stopwatch.onStartListening();
            assertEquals(Tile.STATE_UNAVAILABLE, stopwatch.getQsTile().getState());
            assertNull(stopwatch.getQsTile().getSubtitle());

            final TimerTileService timer = Robolectric.setupService(TimerTileService.class);
            timer.onStartListening();
            assertEquals(Tile.STATE_UNAVAILABLE, timer.getQsTile().getState());
            assertNull(timer.getQsTile().getSubtitle());
        } finally {
            DeskClockApplication.getDefaultSharedPreferences(mContext).edit()
                .putStringSet(KEY_VISIBLE_TABS, Set.of(VISIBLE_TAB_CLOCK, VISIBLE_TAB_TIMER, VISIBLE_TAB_STOPWATCH))
                .commit();
        }
    }
}
