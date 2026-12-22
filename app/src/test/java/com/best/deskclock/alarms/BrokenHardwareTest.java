// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.alarms;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.Application;
import android.content.ContentResolver;
import android.content.Intent;
import android.hardware.camera2.CameraManager;
import android.os.Looper;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.Timer;
import com.best.deskclock.provider.Alarm;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.settings.PreferencesKeys;
import com.best.deskclock.timer.TimerService;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowCameraManager;
import org.robolectric.util.ReflectionHelpers;

import java.util.Calendar;
import java.util.concurrent.TimeUnit;

/** Issue #141: an error of the flash or the motion sensor doesn't stop an alarm or a timer. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, shadows = BrokenHardwareTest.BrokenCamera.class)
public class BrokenHardwareTest {

    /** Some phones throw this instead of a CameraAccessException. */
    @Implements(CameraManager.class)
    public static class BrokenCamera extends ShadowCameraManager {
        @Override
        @Implementation
        protected String[] getCameraIdList() {
            throw new IllegalArgumentException("camera service");
        }
    }

    private final Application mContext = ApplicationProvider.getApplicationContext();
    private final ContentResolver mCr = mContext.getContentResolver();

    @Before
    public void setUp() {
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
        DeskClockApplication.getDefaultSharedPreferences(mContext).edit()
            .putString(PreferencesKeys.KEY_FLIP_ACTION, "1")
            .putString(PreferencesKeys.KEY_SHAKE_ACTION, "2")
            .putBoolean(PreferencesKeys.KEY_TIMER_FLIP_ACTION, true)
            .putBoolean(PreferencesKeys.KEY_TIMER_SHAKE_ACTION, true).commit();
    }

    private static void idle() throws Exception {
        AlarmService.FIRE_DECISIONS.submit(() -> { }).get(10, TimeUnit.SECONDS);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    @Test
    public void theAlarmRingsAndStops() throws Exception {
        final Calendar now = Calendar.getInstance();
        final Alarm alarm = new Alarm(now.get(Calendar.YEAR), now.get(Calendar.MONTH),
            now.get(Calendar.DAY_OF_MONTH), now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE));
        alarm.enabled = true;
        alarm.flash = true;
        alarm.addAlarm(mCr);
        final AlarmInstance instance = alarm.createInstanceAfter(Calendar.getInstance());
        instance.setAlarmTime(now);
        instance.addInstance(mCr);

        final ServiceController<AlarmService> controller = Robolectric.buildService(AlarmService.class).create();
        // Every call to the sensors fails.
        ReflectionHelpers.setField(controller.get(), "mSensorManager", null);
        controller.get().onStartCommand(AlarmStateManager.createStateChangeIntent(mContext, "TEST", instance,
            AlarmInstance.FIRED_STATE), 0, 1);
        idle();
        assertEquals(instance.mId, AlarmService.getRingingInstanceId());

        controller.get().onStartCommand(new Intent(mContext, AlarmService.class)
            .setAction(AlarmService.STOP_ALARM_ACTION)
            .setData(AlarmInstance.getContentUri(instance.mId)), 0, 2);
        assertEquals(-1, AlarmService.getRingingInstanceId());
        controller.destroy();
        idle();
    }

    @Test
    public void theTimerRings() throws Exception {
        final Timer timer = DataModel.getDataModel().addTimer(60_000L, "Tea", "60", false);
        DataModel.getDataModel().startTimer(null, timer);
        final ServiceController<TimerService> controller = Robolectric.buildService(TimerService.class).create();
        // Every call to the sensors fails.
        ReflectionHelpers.setField(controller.get(), "mSensorManager", null);
        controller.get().onStartCommand(TimerService.createTimerExpiredIntent(mContext, timer), 0, 1);
        assertTrue(DataModel.getDataModel().getTimer(timer.getId()).isExpired());

        DataModel.getDataModel().removeTimer(DataModel.getDataModel().getTimer(timer.getId()));
        controller.destroy();
        idle();
    }
}
