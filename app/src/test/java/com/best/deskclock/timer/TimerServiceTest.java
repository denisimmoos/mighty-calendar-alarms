// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.timer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Application;
import android.app.NotificationManager;
import android.content.Intent;
import android.os.Looper;
import android.os.SystemClock;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.Timer;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlarmManager;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * A timer through the actions of its notification and of Android: start, pause, add time,
 * expiry, an expired timer that becomes missed after its auto silence time, reset of expired and
 * missed timers, a one-use timer that is deleted, and the updates after a restart or a time
 * change. While a timer runs, its end is set in AlarmManager.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class TimerServiceTest {

    private static final long LENGTH = 5 * 60_000L;

    private final Application mContext = ApplicationProvider.getApplicationContext();
    private final List<Integer> mTimerIds = new ArrayList<>();
    private ServiceController<TimerService> mController;
    private int mStartId;

    @Before
    public void setUp() {
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
        mController = Robolectric.buildService(TimerService.class).create();
    }

    @After
    public void tearDown() {
        for (int id : mTimerIds) {
            final Timer timer = DataModel.getDataModel().getTimer(id);
            if (timer != null) {
                DataModel.getDataModel().removeTimer(timer);
            }
        }
        mController.destroy();
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
    }

    private int add(boolean deleteAfterUse) {
        final Timer timer = DataModel.getDataModel().addTimer(LENGTH, "Tea", "60", deleteAfterUse);
        mTimerIds.add(timer.getId());
        return timer.getId();
    }

    private Timer timer(int id) {
        return DataModel.getDataModel().getTimer(id);
    }

    private void send(String action, int id) {
        mController.get().onStartCommand(new Intent(mContext, TimerService.class)
            .setAction(action).putExtra(TimerService.EXTRA_TIMER_ID, id), 0, ++mStartId);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private void send(Intent intent) {
        mController.get().onStartCommand(intent, 0, ++mStartId);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private static void pass(Duration time) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(time);
    }

    private boolean hasWakeUpAt(long elapsed) {
        final ShadowAlarmManager am = Shadows.shadowOf(mContext.getSystemService(AlarmManager.class));
        for (ShadowAlarmManager.ScheduledAlarm alarm : am.getScheduledAlarms()) {
            if (alarm.getTriggerAtMs() == elapsed) {
                return true;
            }
        }
        return false;
    }

    @Test
    public void startCountsDownPauseHoldsAndTheEndIsSet() {
        final int id = add(false);
        assertTrue(timer(id).isReset());
        assertEquals(LENGTH, timer(id).getRemainingTime());

        send(TimerService.ACTION_START_TIMER, id);
        assertTrue(timer(id).isRunning());
        assertTrue(DataModel.getDataModel().hasRunningTimer());
        final long end = SystemClock.elapsedRealtime() + LENGTH;
        assertTrue("no wake-up at the timer's end", hasWakeUpAt(end));

        pass(Duration.ofMinutes(1));
        assertEquals(LENGTH - 60_000L, timer(id).getRemainingTime());

        send(TimerService.ACTION_PAUSE_TIMER, id);
        assertTrue(timer(id).isPaused());
        assertFalse("wake-up still set while paused", hasWakeUpAt(end));
        pass(Duration.ofMinutes(2));
        assertEquals(LENGTH - 60_000L, timer(id).getRemainingTime());

        send(TimerService.ACTION_START_TIMER, id);
        assertTrue(timer(id).isRunning());
        assertTrue(hasWakeUpAt(SystemClock.elapsedRealtime() + LENGTH - 60_000L));
    }

    @Test
    public void addTimeAddsTheButtonTime() {
        final int id = add(false);
        send(TimerService.ACTION_START_TIMER, id);
        send(TimerService.createAddCustomTimeToTimerIntent(mContext, id));
        assertEquals(LENGTH + 60_000L, timer(id).getRemainingTime());
    }

    @Test
    public void anExpiredTimerKeepsTheServiceUntilItIsReset() {
        final int id = add(false);
        send(TimerService.ACTION_START_TIMER, id);
        pass(Duration.ofMillis(LENGTH));
        send(TimerService.createTimerExpiredIntent(mContext, timer(id)));

        assertTrue(timer(id).isExpired());
        assertEquals(1, DataModel.getDataModel().getExpiredTimers().size());

        // Add time to an expired timer: it starts again with the button time.
        send(TimerService.createAddCustomTimeToTimerIntent(mContext, id));
        assertEquals(60_000L, timer(id).getRemainingTime());

        send(TimerService.createTimerExpiredIntent(mContext, timer(id)));
        send(TimerService.createResetExpiredTimersIntent(mContext));
        assertTrue(timer(id).isReset());
        assertEquals(LENGTH, timer(id).getRemainingTime());
        assertTrue(DataModel.getDataModel().getExpiredTimers().isEmpty());
    }

    @Test
    public void aOneUseTimerIsDeletedWhenReset() {
        final int id = add(true);
        send(TimerService.ACTION_START_TIMER, id);
        send(TimerService.createTimerExpiredIntent(mContext, timer(id)));
        send(TimerService.ACTION_RESET_TIMER, id);
        assertNull(timer(id));
    }

    @Test
    public void anExpiredTimerNobodyStopsBecomesMissedAndCanBeReset() {
        final int id = add(false);
        send(TimerService.ACTION_START_TIMER, id);
        send(TimerService.createTimerExpiredIntent(mContext, timer(id)));
        assertTrue(timer(id).isExpired());

        // The ringing stops after the timer's auto silence time (30 seconds by default).
        pass(Duration.ofSeconds(31));
        assertTrue(timer(id).isMissed());

        send(new Intent(mContext, TimerService.class).setAction(TimerService.ACTION_RESET_MISSED_TIMERS));
        assertTrue(timer(id).isReset());
        assertEquals(LENGTH, timer(id).getRemainingTime());
    }

    @Test
    public void afterARestartPausedAndResetTimersAreUnchangedAndRunningOnesRun() {
        final int running = add(false);
        final int paused = add(false);
        final int reset = add(false);
        send(TimerService.ACTION_START_TIMER, running);
        send(TimerService.ACTION_START_TIMER, paused);
        pass(Duration.ofSeconds(20));
        send(TimerService.ACTION_PAUSE_TIMER, paused);

        DataModel.getDataModel().updateAfterReboot();

        assertTrue(timer(running).isRunning());
        // Only the wall clock counts across a restart; here it barely moved.
        assertTrue(timer(running).getRemainingTime() <= LENGTH);
        assertTrue(timer(paused).isPaused());
        assertEquals(LENGTH - 20_000L, timer(paused).getRemainingTime());
        assertTrue(timer(reset).isReset());
        assertEquals(LENGTH, timer(reset).getRemainingTime());
    }

    @Test
    public void afterATimeChangeTheTimerKeepsItsRemainingTime() {
        final int id = add(false);
        send(TimerService.ACTION_START_TIMER, id);
        pass(Duration.ofSeconds(45));
        DataModel.getDataModel().updateAfterTimeSet();
        assertTrue(timer(id).isRunning());
        assertEquals(LENGTH - 45_000L, timer(id).getRemainingTime());
    }

    @Test
    public void aRunningTimerIsShownInANotification() {
        final int id = add(false);
        send(TimerService.ACTION_START_TIMER, id);
        send(new Intent(mContext, TimerService.class).setAction("com.best.deskclock.action.UPDATE_NOTIFICATION"));
        assertFalse(Shadows.shadowOf(mContext.getSystemService(NotificationManager.class))
            .getAllNotifications().isEmpty());
    }

    /**
     * #97, #108: Android 12+ refuses startForeground from the background. The expired timer is
     * then shown as a normal notification whose full-screen intent opens the timer screen.
     */
    @Test
    public void aRefusedForegroundShowsTheExpiredTimerAsANormalNotification() {
        Shadows.shadowOf(mController.get()).setThrowInStartForeground(
            new android.app.ForegroundServiceStartNotAllowedException("startForeground not allowed"));
        final int id = add(false);
        send(TimerService.ACTION_START_TIMER, id);
        pass(Duration.ofMillis(LENGTH));
        send(TimerService.createTimerExpiredIntent(mContext, timer(id)));

        assertTrue(timer(id).isExpired());
        assertNull(Shadows.shadowOf(mController.get()).getLastForegroundNotification());
        boolean fullScreen = false;
        for (android.service.notification.StatusBarNotification n
                : mContext.getSystemService(NotificationManager.class).getActiveNotifications()) {
            fullScreen |= n.getNotification().fullScreenIntent != null;
        }
        assertTrue("the expired timer is not shown", fullScreen);
    }

    @Test
    public void anUnknownTimerIsIgnored() {
        final int id = add(false);
        send(TimerService.ACTION_START_TIMER, -42);
        assertTrue(timer(id).isReset());
        assertTrue(Shadows.shadowOf(mController.get()).isStoppedBySelf());
    }

    /** Issue #124: a start refused in the background must not crash the app; the timer rings on. */
    @Test
    public void aRefusedStartAfterAFlipKeepsTheTimerRinging() {
        final int id = add(false);
        send(TimerService.ACTION_START_TIMER, id);
        send(TimerService.createTimerExpiredIntent(mContext, timer(id)));
        final TimerService service = mController.get();
        org.robolectric.util.ReflectionHelpers.setField(android.content.ContextWrapper.class, service, "mBase",
            new android.content.ContextWrapper(service.getBaseContext()) {
                @Override
                public android.content.ComponentName startService(Intent intent) {
                    throw new IllegalStateException("app is in background");
                }
            });
        org.robolectric.util.ReflectionHelpers.callInstanceMethod(service, "handleAction",
            org.robolectric.util.ReflectionHelpers.ClassParameter.from(boolean.class, true));
        assertTrue(timer(id).isExpired());
    }
}
