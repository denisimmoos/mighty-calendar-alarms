// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.timer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Application;
import android.app.PendingIntent;
import android.content.Intent;
import android.os.Looper;
import android.os.SystemClock;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.alarms.AlarmInitReceiver;
import com.best.deskclock.alarms.ExactAlarmPermissionReceiver;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.Timer;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlarmManager;
import org.robolectric.shadows.ShadowSystemClock;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * #97: "Force stop" (and on Android 12/12L turning "Alarms & reminders" off) deletes the expiry
 * alarm of a running timer. A process start, the BOOT_COMPLETED that Android 15+ sends after a
 * stop, and the permission coming back set it again, once; a timer whose time passed meanwhile
 * expires through an alarm for now instead of a refused background service start.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class TimerRearmTest {

    private static final long LENGTH = 5 * 60_000L;

    private final Application mContext = ApplicationProvider.getApplicationContext();
    private final List<Integer> mTimerIds = new ArrayList<>();
    private ShadowAlarmManager mAlarms;

    @Before
    public void setUp() {
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
        mAlarms = Shadows.shadowOf(mContext.getSystemService(AlarmManager.class));
    }

    @After
    public void tearDown() {
        for (int id : mTimerIds) {
            final Timer timer = DataModel.getDataModel().getTimer(id);
            if (timer != null) {
                DataModel.getDataModel().removeTimer(timer);
            }
        }
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
    }

    private Timer startTimer() {
        final Timer timer = DataModel.getDataModel().addTimer(LENGTH, "Tea", "60", false);
        mTimerIds.add(timer.getId());
        DataModel.getDataModel().startTimer(null, timer);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        return DataModel.getDataModel().getTimer(timer.getId());
    }

    private static Intent expiryIntent(Application context) {
        return TimerService.createTimerExpiredIntent(context, null).setClass(context, TimerAlertReceiver.class);
    }

    private PendingIntent expiryPendingIntent() {
        return PendingIntent.getBroadcast(mContext, 0, expiryIntent(mContext),
            PendingIntent.FLAG_ONE_SHOT | PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
    }

    /** What "Force stop" does to the timer: its alarm and its PendingIntent are gone. */
    private void forceStop() {
        final PendingIntent pi = expiryPendingIntent();
        assertNotNull("the running timer has no expiry alarm to lose", pi);
        mContext.getSystemService(AlarmManager.class).cancel(pi);
        pi.cancel();
        assertNull(expiryPendingIntent());
    }

    /** What turning "Alarms & reminders" off does: the alarm is gone, the PendingIntent stays. */
    private void revokeExactAlarms() {
        mContext.getSystemService(AlarmManager.class).cancel(expiryPendingIntent());
    }

    /** The timer expiry alarms that are set, as their trigger times. */
    private List<Long> expiryAlarms() {
        final List<Long> times = new ArrayList<>();
        for (ShadowAlarmManager.ScheduledAlarm alarm : mAlarms.getScheduledAlarms()) {
            if (alarm.operation != null
                && expiryIntent(mContext).filterEquals(Shadows.shadowOf(alarm.operation).getSavedIntent())) {
                times.add(alarm.getTriggerAtMs());
            }
        }
        return times;
    }

    private static void waitForDiskIO() throws Exception {
        AppExecutors.getDiskIO().submit(() -> { }).get();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    @Test
    public void aProcessStartSetsTheLostTimerAlarmAgainOnce() {
        final Timer timer = startTimer();
        assertEquals(List.of(timer.getExpirationTime()), expiryAlarms());

        forceStop();
        assertTrue(expiryAlarms().isEmpty());

        DataModel.getDataModel().rearmTimersIfLost();
        assertEquals(List.of(timer.getExpirationTime()), expiryAlarms());

        // Nothing lost: the next process start leaves it as it is.
        DataModel.getDataModel().rearmTimersIfLost();
        assertEquals(List.of(timer.getExpirationTime()), expiryAlarms());
    }

    /** Seen on the Android 8 and 14 emulators: "Force stop" deletes the alarm, the PendingIntent stays. */
    @Test
    public void aProcessStartSetsTheTimerAlarmAgainAlsoWhenItsPendingIntentSurvivedTheStop() {
        final Timer timer = startTimer();
        revokeExactAlarms();
        assertTrue(expiryAlarms().isEmpty());
        assertNotNull(expiryPendingIntent());

        DataModel.getDataModel().rearmTimersIfLost();

        assertEquals(List.of(timer.getExpirationTime()), expiryAlarms());
    }

    @Test
    public void withoutARunningTimerAProcessStartSetsNoAlarm() {
        final Timer timer = startTimer();
        DataModel.getDataModel().pauseTimer(timer);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertTrue(expiryAlarms().isEmpty());
        assertNull(expiryPendingIntent());
        DataModel.getDataModel().rearmTimersIfLost();
        assertTrue(expiryAlarms().isEmpty());
        assertNull(expiryPendingIntent());
    }
    @Test
    public void bootCompletedAfterAStopSetsTheTimerAlarmAgain() throws Exception {
        final Timer timer = startTimer();
        forceStop();

        mContext.sendBroadcast(new Intent(Intent.ACTION_BOOT_COMPLETED).setClass(mContext, AlarmInitReceiver.class));
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        waitForDiskIO();

        assertEquals(List.of(timer.getExpirationTime()), expiryAlarms());
    }

    @Test
    @Config(sdk = 31)
    public void exactAlarmsAllowedAgainSetTheTimerAlarmAgain() throws Exception {
        ShadowAlarmManager.setCanScheduleExactAlarms(true);
        final Timer timer = startTimer();
        ShadowAlarmManager.setCanScheduleExactAlarms(false);
        revokeExactAlarms();
        assertTrue(expiryAlarms().isEmpty());

        ShadowAlarmManager.setCanScheduleExactAlarms(true);
        mContext.sendBroadcast(new Intent(AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED)
            .setClass(mContext, ExactAlarmPermissionReceiver.class));
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        waitForDiskIO();

        assertEquals(List.of(timer.getExpirationTime()), expiryAlarms());
    }

    @Test
    public void aTimerWhoseTimePassedWhileStoppedExpiresThroughAnAlarmForNow() {
        final Timer timer = startTimer();
        forceStop();
        ShadowSystemClock.advanceBy(Duration.ofMillis(LENGTH + 60_000L));
        assertTrue(DataModel.getDataModel().getTimer(timer.getId()).getRemainingTime() < 0);
        Shadows.shadowOf(mContext).clearStartedServices();

        DataModel.getDataModel().rearmTimersIfLost();

        // No direct service start: Android 12+ refuses that from the background.
        assertNull(Shadows.shadowOf(mContext).getNextStartedService());
        final List<Long> alarms = expiryAlarms();
        assertEquals(1, alarms.size());
        assertTrue("the alarm is not due now", alarms.get(0) <= SystemClock.elapsedRealtime());

        // The alarm fires: the receiver starts the timer service, which expires the timer.
        new TimerAlertReceiver().onReceive(mContext, expiryIntent(mContext).putExtra(TimerService.EXTRA_TIMER_ID, timer.getId()));
        final Intent started = Shadows.shadowOf(mContext).getNextStartedService();
        assertNotNull(started);
        assertEquals(TimerService.class.getName(), started.getComponent().getClassName());
        assertEquals(timer.getId(), started.getIntExtra(TimerService.EXTRA_TIMER_ID, -2));
    }
}
