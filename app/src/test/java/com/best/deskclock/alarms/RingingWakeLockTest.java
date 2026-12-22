// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.alarms;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.Application;
import android.content.ContentResolver;
import android.content.Intent;
import android.os.Looper;
import android.os.PowerManager;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.Timer;
import com.best.deskclock.provider.Alarm;
import com.best.deskclock.provider.AlarmInstance;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowPowerManager;

import java.util.Calendar;
import java.util.concurrent.TimeUnit;

/** Issue #127: the phone stays awake as long as an alarm or a timer rings, in every order. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class RingingWakeLockTest {

    private final Application mContext = ApplicationProvider.getApplicationContext();
    private final ContentResolver mCr = mContext.getContentResolver();
    private ServiceController<AlarmService> mController;
    private int mTimerId = -1;

    @Before
    public void setUp() {
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
        mController = Robolectric.buildService(AlarmService.class).create();
    }

    @After
    public void tearDown() throws Exception {
        final Timer timer = DataModel.getDataModel().getTimer(mTimerId);
        if (timer != null) {
            DataModel.getDataModel().removeTimer(timer);
        }
        mController.destroy();
        idle();
    }

    private static void idle() throws Exception {
        AlarmService.FIRE_DECISIONS.submit(() -> { }).get(10, TimeUnit.SECONDS);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private AlarmInstance dueInstance() {
        final Calendar now = Calendar.getInstance();
        final Alarm alarm = new Alarm(now.get(Calendar.YEAR), now.get(Calendar.MONTH),
            now.get(Calendar.DAY_OF_MONTH), now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE));
        alarm.enabled = true;
        alarm.addAlarm(mCr);
        final AlarmInstance instance = alarm.createInstanceAfter(Calendar.getInstance());
        instance.setAlarmTime(now);
        instance.addInstance(mCr);
        return instance;
    }

    private void fire(AlarmInstance instance) throws Exception {
        mController.get().onStartCommand(AlarmStateManager.createStateChangeIntent(mContext, "TEST", instance,
            AlarmInstance.FIRED_STATE), 0, 1);
        idle();
    }

    private void stop(AlarmInstance instance) {
        mController.get().onStartCommand(new Intent(mContext, AlarmService.class)
            .setAction(AlarmService.STOP_ALARM_ACTION)
            .setData(AlarmInstance.getContentUri(instance.mId)), 0, 2);
    }

    /** @return the lock that keeps the phone awake for the alarm that starts to ring now */
    private PowerManager.WakeLock ring(AlarmInstance instance) throws Exception {
        fire(instance);
        assertEquals(instance.mId, AlarmService.getRingingInstanceId());
        final PowerManager.WakeLock lock = ShadowPowerManager.getLatestWakeLock();
        assertTrue(lock.isHeld());
        return lock;
    }

    /** @return the lock that keeps the phone awake for the timer that starts to ring now */
    private PowerManager.WakeLock ringTimer() {
        Timer timer = DataModel.getDataModel().addTimer(60_000L, "Tea", "60", false);
        mTimerId = timer.getId();
        DataModel.getDataModel().startTimer(null, timer);
        ShadowPowerManager.reset();
        DataModel.getDataModel().expireTimer(null, DataModel.getDataModel().getTimer(mTimerId));
        final PowerManager.WakeLock lock = ShadowPowerManager.getLatestWakeLock();
        assertTrue("no lock for the timer", lock != null && lock.isHeld());
        return lock;
    }

    private void stopTimer() {
        DataModel.getDataModel().resetOrDeleteTimer(DataModel.getDataModel().getTimer(mTimerId), 0);
    }

    @Test
    public void aSkippedSecondAlarmLeavesTheFirstOneAwake() throws Exception {
        final AlarmInstance first = dueInstance();
        final PowerManager.WakeLock lock = ring(first);

        // Gone before it rings, like an alarm kept quiet away from its Wi-Fi.
        final AlarmInstance skipped = dueInstance();
        AlarmInstance.deleteInstance(mCr, skipped.mId);
        fire(skipped);

        assertEquals(first.mId, AlarmService.getRingingInstanceId());
        assertTrue("the phone may sleep while the alarm rings", lock.isHeld());

        stop(first);
        assertFalse("still held with nothing ringing", lock.isHeld());
    }

    @Test
    public void aQueuedAlarmIsAwakeToo() throws Exception {
        final AlarmInstance first = dueInstance();
        final PowerManager.WakeLock lock = ring(first);
        final AlarmInstance second = dueInstance();
        fire(second);
        assertTrue(lock.isHeld());

        stop(first);
        assertEquals(second.mId, AlarmService.getRingingInstanceId());
        final PowerManager.WakeLock next = ShadowPowerManager.getLatestWakeLock();
        assertTrue(next.isHeld());
        stop(second);
        assertFalse(lock.isHeld());
        assertFalse(next.isHeld());
    }

    @Test
    public void aStoppedTimerLeavesTheAlarmAwake() throws Exception {
        final AlarmInstance alarm = dueInstance();
        final PowerManager.WakeLock alarmLock = ring(alarm);
        final PowerManager.WakeLock timerLock = ringTimer();
        assertNotSame(alarmLock, timerLock);

        stopTimer();
        assertFalse(timerLock.isHeld());
        assertTrue("the phone may sleep while the alarm rings", alarmLock.isHeld());
        stop(alarm);
        assertFalse(alarmLock.isHeld());
    }

    @Test
    public void aStoppedAlarmLeavesTheTimerAwake() throws Exception {
        final PowerManager.WakeLock timerLock = ringTimer();
        final AlarmInstance alarm = dueInstance();
        final PowerManager.WakeLock alarmLock = ring(alarm);

        stop(alarm);
        assertFalse(alarmLock.isHeld());
        assertTrue("the phone may sleep while the timer rings", timerLock.isHeld());
        stopTimer();
        assertFalse(timerLock.isHeld());
    }
}
