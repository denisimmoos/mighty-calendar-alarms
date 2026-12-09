// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.alarms;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.ContentResolver;
import android.content.Intent;
import android.hardware.Sensor;
import android.hardware.SensorManager;
import android.os.Looper;
import android.os.Vibrator;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.provider.Alarm;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.settings.PreferencesKeys;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.SensorEventBuilder;
import org.robolectric.shadows.ShadowSensor;
import org.robolectric.shadows.ShadowSensorManager;

import java.util.Calendar;
import java.util.concurrent.TimeUnit;

/**
 * What a ringing alarm does with the user's actions outside the alarm screen: the snooze,
 * dismiss and disable broadcasts (notification buttons), a stop with a vibration, a stop meant
 * for another alarm, and flip or shake set to snooze or dismiss.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class AlarmServiceActionsTest {

    private final Application mContext = ApplicationProvider.getApplicationContext();
    private final ContentResolver mCr = mContext.getContentResolver();
    private ServiceController<AlarmService> mController;
    private AlarmInstance mInstance;

    @After
    public void tearDown() {
        if (mController != null) {
            mController.destroy();
        }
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

    private static void idle() throws Exception {
        AlarmService.FIRE_DECISIONS.submit(() -> { }).get(10, TimeUnit.SECONDS);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    /** An alarm that rings in the service. */
    private AlarmService ring() throws Exception {
        mInstance = dueInstance();
        mController = Robolectric.buildService(AlarmService.class).create();
        mController.get().onStartCommand(AlarmStateManager.createStateChangeIntent(mContext, "TEST", mInstance,
            AlarmInstance.FIRED_STATE), 0, 1);
        idle();
        assertEquals(AlarmInstance.FIRED_STATE, state());
        return mController.get();
    }

    private int state() {
        final AlarmInstance now = AlarmInstance.getInstance(mCr, mInstance.mId);
        return now == null ? -1 : now.mAlarmState;
    }

    private void broadcast(String action) throws Exception {
        mContext.sendBroadcast(new Intent(action).setPackage(mContext.getPackageName()));
        idle();
    }

    @Test
    public void snoozeButtonSnoozesTheRingingAlarm() throws Exception {
        ring();
        broadcast(AlarmService.ALARM_SNOOZE_ACTION);
        assertEquals(AlarmInstance.SNOOZE_STATE, state());
    }

    @Test
    public void dismissButtonEndsTheRingingAlarm() throws Exception {
        ring();
        broadcast(AlarmService.ALARM_DISMISS_ACTION);
        // A one-time alarm: its instance is gone (or dismissed) and nothing rings or snoozes.
        assertTrue(state() == -1 || state() == AlarmInstance.DISMISSED_STATE);
    }

    @Test
    public void disableButtonTurnsTheAlarmOff() throws Exception {
        ring();
        broadcast(AlarmService.ALARM_DISABLE_ACTION);
        assertTrue(state() != AlarmInstance.FIRED_STATE);
        final Alarm alarm = Alarm.getAlarm(mCr, mInstance.mAlarmId);
        assertTrue(alarm == null || !alarm.enabled);
    }

    @Test
    public void aButtonWhileNothingRingsChangesNothing() throws Exception {
        mInstance = dueInstance();
        mController = Robolectric.buildService(AlarmService.class).create();
        broadcast(AlarmService.ALARM_SNOOZE_ACTION);
        assertEquals(mInstance.mAlarmState, state());
    }

    @Test
    public void aButtonWhileTheAlarmScreenIsBoundIsLeftToTheScreen() throws Exception {
        final AlarmService service = ring();
        service.onBind(new Intent());
        broadcast(AlarmService.ALARM_SNOOZE_ACTION);
        assertEquals(AlarmInstance.FIRED_STATE, state());
        service.onUnbind(new Intent());
    }

    private Intent nextStartedService() {
        return Shadows.shadowOf(mContext).getNextStartedService();
    }

    private void clearStartedServices() {
        while (nextStartedService() != null) {
            // drop
        }
    }

    @Test
    public void stopWithAVibrationStopsTheServiceAndVibrates() throws Exception {
        final AlarmService service = ring();
        clearStartedServices();
        AlarmService.stopAlarmWithSingleVibration(mContext, mInstance);
        service.onStartCommand(nextStartedService(), 0, 2);
        assertTrue(Shadows.shadowOf(mContext.getSystemService(Vibrator.class)).isVibrating());
        assertTrue(Shadows.shadowOf(service).isStoppedBySelf());
    }

    @Test
    public void stopWithADoubleVibrationStopsTheService() throws Exception {
        final AlarmService service = ring();
        clearStartedServices();
        AlarmService.stopAlarmWithDoubleVibration(mContext, mInstance);
        service.onStartCommand(nextStartedService(), 0, 2);
        assertTrue(Shadows.shadowOf(service).isStoppedBySelf());
    }

    @Test
    public void aStopForAnotherAlarmKeepsThisOneRinging() throws Exception {
        final AlarmService service = ring();
        final AlarmInstance other = dueInstance();
        clearStartedServices();
        AlarmService.stopAlarmWithSingleVibration(mContext, other);
        service.onStartCommand(nextStartedService(), 0, 2);
        AlarmService.stopAlarmWithDoubleVibration(mContext, other);
        service.onStartCommand(nextStartedService(), 0, 3);
        service.onStartCommand(new Intent(mContext, AlarmService.class)
            .setAction(AlarmService.STOP_ALARM_ACTION)
            .setData(AlarmInstance.getContentUri(other.mId)), 0, 4);
        assertFalse(Shadows.shadowOf(service).isStoppedBySelf());
        assertEquals(AlarmInstance.FIRED_STATE, state());
        assertEquals(android.app.Service.START_NOT_STICKY, service.onStartCommand(null, 0, 5));
    }

    /** @return the state the service asked for after a flip or shake, or -1 for none. */
    private int requestedState() {
        Intent intent;
        int requested = -1;
        while ((intent = nextStartedService()) != null) {
            if (AlarmStateManager.CHANGE_STATE_ACTION.equals(intent.getAction())) {
                requested = intent.getIntExtra(AlarmStateManager.ALARM_STATE_EXTRA, -1);
            }
        }
        return requested;
    }

    private ShadowSensorManager accelerometer() {
        final SensorManager sm = mContext.getSystemService(SensorManager.class);
        final ShadowSensorManager shadow = Shadows.shadowOf(sm);
        shadow.addSensor(ShadowSensor.newInstance(Sensor.TYPE_ACCELEROMETER));
        return shadow;
    }

    private void feed(ShadowSensorManager sm, float x, float z) {
        sm.sendSensorEventToListeners(SensorEventBuilder.newBuilder()
            .setSensor(mContext.getSystemService(SensorManager.class).getDefaultSensor(Sensor.TYPE_ACCELEROMETER))
            .setValues(new float[] {x, 0f, z})
            .build());
    }

    @Test
    public void flipSetToSnoozeSnoozesWhenTurnedFaceDown() throws Exception {
        DeskClockApplication.getDefaultSharedPreferences(mContext).edit()
            .putString(PreferencesKeys.KEY_FLIP_ACTION, "1").commit();
        final ShadowSensorManager sm = accelerometer();
        ring();
        clearStartedServices();

        // Face down without being face up first does nothing.
        for (int i = 0; i < 3; i++) {
            feed(sm, 0f, -SensorManager.STANDARD_GRAVITY);
        }
        assertEquals(-1, requestedState());
        for (int i = 0; i < 3; i++) {
            feed(sm, 0f, SensorManager.STANDARD_GRAVITY);
        }
        for (int i = 0; i < 3; i++) {
            feed(sm, 0f, -SensorManager.STANDARD_GRAVITY);
        }
        assertEquals(AlarmInstance.SNOOZE_STATE, requestedState());
        // Only once per ring.
        feed(sm, 0f, -SensorManager.STANDARD_GRAVITY);
        assertEquals(-1, requestedState());
    }

    @Test
    public void shakeSetToDismissDismissesAStrongShake() throws Exception {
        DeskClockApplication.getDefaultSharedPreferences(mContext).edit()
            .putString(PreferencesKeys.KEY_SHAKE_ACTION, "2").commit();
        final ShadowSensorManager sm = accelerometer();
        ring();
        clearStartedServices();

        feed(sm, 0f, SensorManager.STANDARD_GRAVITY);
        for (int i = 0; i < 8; i++) {
            feed(sm, i % 2 == 0 ? 60f : -60f, SensorManager.STANDARD_GRAVITY);
        }
        assertEquals(AlarmInstance.DISMISSED_STATE, requestedState());
    }

    @Test
    public void shakeSetToDisableTurnsOffAOneTimeAlarmByDismissingIt() throws Exception {
        DeskClockApplication.getDefaultSharedPreferences(mContext).edit()
            .putString(PreferencesKeys.KEY_SHAKE_ACTION, "3").commit();
        final ShadowSensorManager sm = accelerometer();
        ring();
        clearStartedServices();

        feed(sm, 0f, SensorManager.STANDARD_GRAVITY);
        for (int i = 0; i < 8; i++) {
            feed(sm, i % 2 == 0 ? 60f : -60f, SensorManager.STANDARD_GRAVITY);
        }
        assertEquals(AlarmInstance.DISMISSED_STATE, requestedState());
    }

    @Test
    public void aGentleMoveDoesNotCountAsShake() throws Exception {
        DeskClockApplication.getDefaultSharedPreferences(mContext).edit()
            .putString(PreferencesKeys.KEY_SHAKE_ACTION, "2").commit();
        final ShadowSensorManager sm = accelerometer();
        ring();
        clearStartedServices();

        for (int i = 0; i < 12; i++) {
            feed(sm, 0.01f * i, SensorManager.STANDARD_GRAVITY);
        }
        assertEquals(-1, requestedState());
        assertNotNull(AlarmInstance.getInstance(mCr, mInstance.mId));
    }
}
