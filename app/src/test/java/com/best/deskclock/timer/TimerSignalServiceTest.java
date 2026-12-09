// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.timer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowPowerManager;

/**
 * Issue #52: while signals are due, every check renews the wake lock, so it doesn't run out after
 * 70 minutes (a timer longer than the face, or timers one after the other).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class TimerSignalServiceTest {

    private final Context mContext = ApplicationProvider.getApplicationContext();

    @Test
    public void everyCheckTakesTheWakeLockAgain() {
        TimerSignalService.start(mContext);
        final ServiceController<TimerSignalService> controller =
            Robolectric.buildService(TimerSignalService.class, new Intent(mContext, TimerSignalService.class))
                .create().startCommand(0, 1);
        final PowerManager.WakeLock lock = ShadowPowerManager.getLatestWakeLock();
        final int before = Shadows.shadowOf(lock).getTimesHeld();

        TimerSignalService.renew();
        TimerSignalService.renew();

        assertTrue(lock.isHeld());
        assertEquals(before + 2, Shadows.shadowOf(lock).getTimesHeld());
        controller.destroy();
    }

    @Test
    public void renewDoesNothingWhileTheServiceIsNotRunning() {
        TimerSignalService.stop(mContext);
        // No service, no lock: must not throw or keep the phone awake.
        TimerSignalService.renew();
    }
}
