// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.alarms;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.hardware.SensorEventListener;
import android.hardware.SensorManager;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.settings.PreferencesKeys;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowSensorManager;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Flip and shake follow the setting at the time the alarm rings, not when the service started. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class FlipShakeSettingsTest {

    private static Object call(AlarmService service, String name) throws Exception {
        final Method method = AlarmService.class.getDeclaredMethod(name);
        method.setAccessible(true);
        return method.invoke(service);
    }

    private static SensorEventListener listener(AlarmService service, String name) throws Exception {
        final Field field = AlarmService.class.getDeclaredField(name);
        field.setAccessible(true);
        return (SensorEventListener) field.get(service);
    }

    @Test
    public void flipAndShakeChangedAfterTheServiceStartedCount() throws Exception {
        final android.content.Context context = ApplicationProvider.getApplicationContext();
        DeskClockApplication.getDefaultSharedPreferences(context).edit()
            .putString(PreferencesKeys.KEY_FLIP_ACTION, "0")
            .putString(PreferencesKeys.KEY_SHAKE_ACTION, "0").commit();
        final AlarmService service = Robolectric.buildService(AlarmService.class).create().get();
        final ShadowSensorManager sensors = Shadows.shadowOf(context.getSystemService(SensorManager.class));

        // Changed later, for example after the alarm was planned.
        DeskClockApplication.getDefaultSharedPreferences(context).edit()
            .putString(PreferencesKeys.KEY_FLIP_ACTION, "1")
            .putString(PreferencesKeys.KEY_SHAKE_ACTION, "2").commit();
        call(service, "attachListeners");
        assertTrue(sensors.hasListener(listener(service, "mFlipListener")));
        assertTrue(sensors.hasListener(listener(service, "mShakeListener")));

        call(service, "detachListeners");
        DeskClockApplication.getDefaultSharedPreferences(context).edit()
            .putString(PreferencesKeys.KEY_FLIP_ACTION, "0").commit();
        call(service, "attachListeners");
        assertFalse(sensors.hasListener(listener(service, "mFlipListener")));
        assertTrue(sensors.hasListener(listener(service, "mShakeListener")));
    }
}
