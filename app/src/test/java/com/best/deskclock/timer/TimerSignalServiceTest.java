// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.timer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.ComponentName;
import android.content.Context;
import android.content.ContextWrapper;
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
import org.robolectric.shadows.ShadowApplication;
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

    /**
     * #108: Android 12+ refuses the foreground start from the background. The timer goes on
     * without crashing, and the next start tries again instead of thinking the service runs.
     */
    @Test
    public void aRefusedStartDoesNotCrashAndTheNextStartTriesAgain() {
        TimerSignalService.stop(mContext);
        final ContextWrapper refusing = new ContextWrapper(mContext) {
            @Override
            public ComponentName startForegroundService(Intent service) {
                // What Android 12+ throws: ForegroundServiceStartNotAllowedException.
                throw new IllegalStateException("not allowed");
            }
        };
        final ShadowApplication app = Shadows.shadowOf((Application) mContext);
        app.clearStartedServices();
        try {
            TimerSignalService.start(refusing);
            assertNull("nothing started", app.getNextStartedService());

            TimerSignalService.start(mContext);
            final Intent started = app.getNextStartedService();
            assertNotNull("the next start was skipped after the refusal", started);
            assertEquals(TimerSignalService.class.getName(), started.getComponent().getClassName());
        } finally {
            TimerSignalService.stop(mContext);
        }
    }

    /** A service whose foreground start Android refuses, as from the background on 12+. */
    public static class RefusedTimerSignalService extends TimerSignalService {
        @Override
        void enterForeground() {
            // What Android 12+ throws: ForegroundServiceStartNotAllowedException.
            throw new IllegalStateException("not allowed");
        }
    }

    /**
     * #108: the service started, but Android refuses its foreground start. It stops without
     * crashing, keeps no wake lock, and the next timer starts it again.
     */
    @Test
    public void aRefusedForegroundStopsTheServiceWithoutCrashing() {
        final ShadowApplication app = Shadows.shadowOf((Application) mContext);
        TimerSignalService.start(mContext);
        final ServiceController<RefusedTimerSignalService> controller =
            Robolectric.buildService(RefusedTimerSignalService.class).create();
        try {
            assertEquals(android.app.Service.START_NOT_STICKY,
                controller.get().onStartCommand(new Intent(), 0, 1));
            assertTrue(Shadows.shadowOf(controller.get()).isStoppedBySelf());
            TimerSignalService.renew();
            final PowerManager.WakeLock lock = ShadowPowerManager.getLatestWakeLock();
            assertTrue("a wake lock is held after the refusal", lock == null || !lock.isHeld());

            app.clearStartedServices();
            TimerSignalService.start(mContext);
            assertNotNull("the next timer did not start the service again", app.getNextStartedService());
        } finally {
            controller.destroy();
            TimerSignalService.stop(mContext);
        }
    }

    @Test
    public void renewDoesNothingWhileTheServiceIsNotRunning() {
        TimerSignalService.stop(mContext);
        // No service, no lock: must not throw or keep the phone awake.
        TimerSignalService.renew();
    }
}
