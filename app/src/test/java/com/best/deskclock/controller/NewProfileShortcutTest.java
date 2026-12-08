// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.controller;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import android.app.Application;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.mighty.calendar.CalendarProfileEditActivity;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The launcher offers "Create new profile" next to the timer, stopwatch and screensaver. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class NewProfileShortcutTest {

    @Test
    public void newProfileShortcutOpensTheProfileEditor() throws Exception {
        final Application app = ApplicationProvider.getApplicationContext();
        new ShortcutController().updateShortcuts();
        waitForShortcutManager();
        ShortcutInfo found = null;
        for (ShortcutInfo info : app.getSystemService(ShortcutManager.class).getDynamicShortcuts()) {
            if ("Create new profile".contentEquals(info.getLongLabel())) {
                found = info;
            }
        }
        assertNotNull(found);
        assertEquals(0, found.getRank());
        final Intent[] intents = found.getIntents();
        assertEquals(CalendarProfileEditActivity.class.getName(),
            intents[intents.length - 1].getComponent().getClassName());
    }

    @Test
    public void newSeriesShortcutOpensTheSeriesScreenOnTopOfTheApp() throws Exception {
        final Application app = ApplicationProvider.getApplicationContext();
        new ShortcutController().updateShortcuts();
        waitForShortcutManager();
        ShortcutInfo found = null;
        for (ShortcutInfo info : app.getSystemService(ShortcutManager.class).getDynamicShortcuts()) {
            if ("New alarm series".contentEquals(info.getLongLabel())) {
                found = info;
            }
        }
        assertNotNull(found);
        assertEquals("New series", found.getShortLabel().toString());
        assertEquals(2, found.getRank());
        final Intent[] intents = found.getIntents();
        assertEquals(2, intents.length);
        assertEquals(com.best.deskclock.DeskClock.class.getName(), intents[0].getComponent().getClassName());
        assertEquals(com.best.deskclock.mighty.calendar.AlarmSeriesActivity.class.getName(),
            intents[1].getComponent().getClassName());
    }

    /** "Today's alarms" comes right after "Create new profile", so launchers that show four keep it. */
    @Test
    public void todayShortcutOpensTheAgendaWindow() throws Exception {
        final Application app = ApplicationProvider.getApplicationContext();
        new ShortcutController().updateShortcuts();
        waitForShortcutManager();
        ShortcutInfo found = null;
        for (ShortcutInfo info : app.getSystemService(ShortcutManager.class).getDynamicShortcuts()) {
            if ("Show today's alarms".contentEquals(info.getLongLabel())) {
                found = info;
            }
        }
        assertNotNull(found);
        assertEquals(1, found.getRank());
        assertEquals(com.best.deskclock.mighty.calendar.MorningAgendaActivity.class.getName(),
            found.getIntent().getComponent().getClassName());
    }

    /** ShortcutManager runs on the disk executor; wait until it is done. */
    static void waitForShortcutManager() throws Exception {
        com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
    }
}
