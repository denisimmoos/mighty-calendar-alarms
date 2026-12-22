// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.alarms;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.ContentResolver;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Looper;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.provider.Alarm;
import com.best.deskclock.provider.AlarmInstance;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowApplication;

import java.util.Arrays;
import java.util.Calendar;
import java.util.concurrent.TimeUnit;

/**
 * Issue #126: below Android 13 there is no "not exported" flag for a receiver. The receivers of
 * the ringing alarm then ask the sender for a permission that only this app has, so no other app
 * can stop the alarm; the app's own broadcasts still arrive.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {26, 31})
public class PrivateReceiversTest {

    private final Application mContext = ApplicationProvider.getApplicationContext();
    private final ContentResolver mCr = mContext.getContentResolver();

    private AlarmInstance dueInstance(int state) {
        final Calendar now = Calendar.getInstance();
        final Alarm alarm = new Alarm(now.get(Calendar.YEAR), now.get(Calendar.MONTH),
            now.get(Calendar.DAY_OF_MONTH), now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE));
        alarm.enabled = true;
        alarm.addAlarm(mCr);
        final AlarmInstance instance = alarm.createInstanceAfter(Calendar.getInstance());
        instance.setAlarmTime(now);
        instance.mAlarmState = state;
        instance.addInstance(mCr);
        return instance;
    }

    private static void idle() throws Exception {
        AlarmService.FIRE_DECISIONS.submit(() -> { }).get(10, TimeUnit.SECONDS);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    /** Every receiver of the action is private, and this app may send to it. */
    private void assertPrivate(String action) throws Exception {
        int found = 0;
        for (ShadowApplication.Wrapper wrapper : Shadows.shadowOf(mContext).getRegisteredReceivers()) {
            if (wrapper.intentFilter.hasAction(action)) {
                found++;
                assertNotNull("open to other apps: " + action, wrapper.broadcastPermission);
                assertTrue("not in the manifest: " + wrapper.broadcastPermission,
                    Arrays.asList(mContext.getPackageManager()
                        .getPackageInfo(mContext.getPackageName(), PackageManager.GET_PERMISSIONS)
                        .requestedPermissions).contains(wrapper.broadcastPermission));
            }
        }
        assertTrue("no receiver for " + action, found > 0);
    }

    @Test
    public void theServiceHearsOnlyThisApp() throws Exception {
        final AlarmInstance instance = dueInstance(AlarmInstance.SILENT_STATE);
        final ServiceController<AlarmService> controller = Robolectric.buildService(AlarmService.class).create();
        controller.get().onStartCommand(AlarmStateManager.createStateChangeIntent(mContext, "TEST", instance,
            AlarmInstance.FIRED_STATE), 0, 1);
        idle();
        assertPrivate(AlarmService.ALARM_SNOOZE_ACTION);
        assertPrivate(AlarmService.ALARM_DISMISS_ACTION);
        assertPrivate(AlarmService.ALARM_DISABLE_ACTION);

        mContext.sendBroadcast(new Intent(AlarmService.ALARM_SNOOZE_ACTION).setPackage(mContext.getPackageName()));
        idle();
        assertEquals(AlarmInstance.SNOOZE_STATE, AlarmInstance.getInstance(mCr, instance.mId).mAlarmState);
        controller.destroy();
        idle();
    }

    @Test
    public void theAlarmScreenHearsOnlyThisApp() throws Exception {
        final AlarmInstance instance = dueInstance(AlarmInstance.FIRED_STATE);
        final ActivityController<AlarmActivity> controller = Robolectric.buildActivity(AlarmActivity.class,
            new Intent(mContext, AlarmActivity.class).setData(AlarmInstance.getContentUri(instance.mId))).setup();
        assertPrivate(AlarmService.ALARM_DISMISS_ACTION);
        assertPrivate(AlarmService.ALARM_DONE_ACTION);

        // The service's "alarm done" still closes the screen.
        mContext.sendBroadcast(new Intent(AlarmService.ALARM_DONE_ACTION).setPackage(mContext.getPackageName()));
        idle();
        assertTrue(controller.get().isFinishing());
        controller.pause().stop().destroy();
        idle();
    }
}
