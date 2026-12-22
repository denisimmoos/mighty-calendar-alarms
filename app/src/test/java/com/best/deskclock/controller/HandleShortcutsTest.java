// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.controller;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Intent;

import com.best.deskclock.DeskClock;
import com.best.deskclock.stopwatch.StopwatchService;
import com.best.deskclock.uidata.UiDataModel;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

/** The stopwatch shortcuts of the launcher open the Stopwatch tab with the asked action. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class HandleShortcutsTest {

    @Before
    public void setUp() {
        UiDataModel.getUiDataModel().setSelectedTab(UiDataModel.Tab.CLOCKS);
    }

    private static HandleShortcuts open(Intent intent) {
        final HandleShortcuts activity =
            Robolectric.buildActivity(HandleShortcuts.class, intent).create().get();
        assertTrue("the invisible activity stays open", activity.isFinishing());
        return activity;
    }

    @Test
    public void startAndPauseOpenTheStopwatchTab() {
        for (String action : new String[]{StopwatchService.ACTION_START_STOPWATCH,
            StopwatchService.ACTION_PAUSE_STOPWATCH}) {
            UiDataModel.getUiDataModel().setSelectedTab(UiDataModel.Tab.CLOCKS);
            final HandleShortcuts activity = open(new Intent(action));
            final Intent opened = Shadows.shadowOf(activity).getNextStartedActivity();
            assertEquals(DeskClock.class.getName(), opened.getComponent().getClassName());
            assertEquals(action, opened.getAction());
            assertEquals(Activity.RESULT_OK, Shadows.shadowOf(activity).getResultCode());
            assertEquals(UiDataModel.Tab.STOPWATCH, UiDataModel.getUiDataModel().getSelectedTab());
        }
    }

    @Test
    public void anUnknownActionChangesNothing() {
        final HandleShortcuts activity = open(new Intent("unknown"));
        assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
        assertEquals(Activity.RESULT_CANCELED, Shadows.shadowOf(activity).getResultCode());
        assertEquals(UiDataModel.Tab.CLOCKS, UiDataModel.getUiDataModel().getSelectedTab());
    }
}
