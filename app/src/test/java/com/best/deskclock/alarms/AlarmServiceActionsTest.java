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

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.base.AppExecutors;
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
import org.robolectric.shadows.ShadowApplication;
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
    public void tearDown() throws Exception {
        if (mController != null) {
            mController.destroy();
        }
        // Nothing of this test may still run in the next one.
        idle();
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

    /**
     * Waits for the work the service hands to other threads: the decision before ringing, and the
     * ring count on the shared disk executor. Left running, the ring count wrote to the database
     * while a test checked it, and leftovers of an earlier test could still be queued there.
     */
    private static void idle() throws Exception {
        AlarmService.FIRE_DECISIONS.submit(() -> { }).get(10, TimeUnit.SECONDS);
        AppExecutors.getDiskIO().submit(() -> { }).get(10, TimeUnit.SECONDS);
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

    /** Before Android 13 a receiver is open to every app unless it asks for the app's own permission. */
    @Test
    @Config(sdk = 30)
    public void otherAppsCannotSnoozeOrDismissBeforeAndroid13() throws Exception {
        final String own = mContext.getPackageName() + ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION";
        // Android gives the app its own permission at installation; Robolectric doesn't.
        Shadows.shadowOf(mContext).grantPermissions(own);
        ring();
        int found = 0;
        for (ShadowApplication.Wrapper wrapper : Shadows.shadowOf(mContext).getRegisteredReceivers()) {
            if (wrapper.intentFilter.hasAction(AlarmService.ALARM_DISMISS_ACTION)) {
                assertEquals(own, wrapper.broadcastPermission);
                found++;
            }
        }
        assertEquals(1, found);
        broadcast(AlarmService.ALARM_SNOOZE_ACTION);
        assertEquals(AlarmInstance.SNOOZE_STATE, state());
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
    public void aStopForAnotherAlarmKeepsThisOneRinging() throws Exception {
        final AlarmService service = ring();
        final AlarmInstance other = dueInstance();
        clearStartedServices();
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

    /** Issue #124: a start refused in the background must not crash the app; the alarm rings on. */
    @Test
    public void aRefusedStartAfterAFlipKeepsTheAlarmRinging() throws Exception {
        DeskClockApplication.getDefaultSharedPreferences(mContext).edit()
            .putString(PreferencesKeys.KEY_FLIP_ACTION, "1").commit();
        final ShadowSensorManager sm = accelerometer();
        final AlarmService service = ring();
        org.robolectric.util.ReflectionHelpers.setField(android.content.ContextWrapper.class, service, "mBase",
            new android.content.ContextWrapper(service.getBaseContext()) {
                @Override
                public android.content.ComponentName startService(Intent intent) {
                    throw new IllegalStateException("app is in background");
                }
            });
        for (int i = 0; i < 6; i++) {
            feed(sm, 0f, i < 3 ? SensorManager.STANDARD_GRAVITY : -SensorManager.STANDARD_GRAVITY);
        }
        assertEquals(mInstance.mId, AlarmService.getRingingInstanceId());
        assertEquals(AlarmInstance.FIRED_STATE, state());
    }
}
