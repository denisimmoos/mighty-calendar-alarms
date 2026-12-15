// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.timer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Application;
import android.content.ComponentName;
import android.content.ContextWrapper;
import android.content.Intent;
import android.os.Looper;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.Timer;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlarmManager;

import java.time.Duration;

/**
 * #97 ride-along: the timer's fire path has the guards of the alarm path. Without exact alarm
 * access (Android 12/12L) starting a timer sets an inexact expiry alarm instead of throwing, and
 * a refused service start in {@link TimerAlertReceiver} does not crash the app.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 31)
public class TimerFireGuardsTest {

    private final Application mContext = ApplicationProvider.getApplicationContext();
    private Timer mTimer;

    @After
    public void tearDown() {
        if (mTimer != null && DataModel.getDataModel().getTimer(mTimer.getId()) != null) {
            DataModel.getDataModel().removeTimer(DataModel.getDataModel().getTimer(mTimer.getId()));
        }
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
    }

    @Test
    public void withoutExactAlarmAccessATimerStillGetsItsExpiryAlarm() {
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
        ShadowAlarmManager.setCanScheduleExactAlarms(false);
        mTimer = DataModel.getDataModel().addTimer(5 * 60_000L, "Tea", "60", false);

        DataModel.getDataModel().startTimer(null, mTimer);
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        final Timer started = DataModel.getDataModel().getTimer(mTimer.getId());
        boolean found = false;
        for (ShadowAlarmManager.ScheduledAlarm alarm
                : Shadows.shadowOf(mContext.getSystemService(AlarmManager.class)).getScheduledAlarms()) {
            if (alarm.getTriggerAtMs() == started.getExpirationTime()) {
                found = true;
                assertEquals(AlarmManager.ELAPSED_REALTIME_WAKEUP, alarm.getType());
                assertTrue(alarm.isAllowWhileIdle());
                // Exact would throw a SecurityException on a phone without the access.
                assertTrue("set as an exact alarm without exact alarm access", alarm.getWindowLengthMs() != 0);
            }
        }
        assertTrue("no expiry alarm without exact alarm access", found);
    }

    @Test
    public void aRefusedServiceStartDoesNotCrashTheReceiver() {
        final ContextWrapper refusing = new ContextWrapper(mContext) {
            @Override
            public ComponentName startForegroundService(Intent service) {
                // What Android 12+ throws: ForegroundServiceStartNotAllowedException.
                throw new IllegalStateException("not allowed");
            }
        };
        new TimerAlertReceiver().onReceive(refusing, TimerService.createTimerExpiredIntent(mContext, null)
            .setClass(mContext, TimerAlertReceiver.class));
    }
}
