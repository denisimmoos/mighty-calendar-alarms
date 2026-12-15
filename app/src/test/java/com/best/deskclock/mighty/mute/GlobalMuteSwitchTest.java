// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.mute;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.mighty.mute.GlobalMuteController.Mode;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/** The plain tap on a Global mute or Global off switch (Settings, widget, toolbar). */
@RunWith(RobolectricTestRunner.class)
public class GlobalMuteSwitchTest {

    private final Context mContext = ApplicationProvider.getApplicationContext();

    @After
    public void tearDown() {
        GlobalMuteController.disable(mContext);
        GlobalMuteController.disableOff(mContext);
    }

    @Test
    public void muteOnLastsUntilSwitchedOffInTheModeChosenLast() {
        GlobalMuteController.enableUntil(mContext, System.currentTimeMillis() + 60_000L, Mode.SILENT);
        GlobalMuteController.disable(mContext);
        GlobalMuteController.setMuted(mContext, true);
        assertTrue(GlobalMuteController.isActive(mContext));
        assertEquals(GlobalMuteController.FOREVER, GlobalMuteController.getEndTime(mContext));
        assertEquals(Mode.SILENT, GlobalMuteController.getMode(mContext));
        assertFalse("mute leaves off alone", GlobalMuteController.isOffActive(mContext));
        GlobalMuteController.setMuted(mContext, false);
        assertFalse(GlobalMuteController.isActive(mContext));
    }

    @Test
    public void muteOnVibratesTheFirstTime() {
        GlobalMuteController.setMuted(mContext, true);
        assertEquals(Mode.VIBRATE, GlobalMuteController.getMode(mContext));
    }

    @Test
    public void offOnLastsUntilSwitchedOnAgain() {
        GlobalMuteController.setOff(mContext, true);
        assertTrue(GlobalMuteController.isOffActive(mContext));
        assertEquals(GlobalMuteController.FOREVER, GlobalMuteController.getOffEndTime(mContext));
        assertFalse("off leaves mute alone", GlobalMuteController.isActive(mContext));
        GlobalMuteController.setOff(mContext, false);
        assertFalse(GlobalMuteController.isOffActive(mContext));
    }
}
