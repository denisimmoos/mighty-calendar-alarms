// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.alarms;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.Application;
import android.app.ForegroundServiceStartNotAllowedException;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.ContentResolver;
import android.os.Looper;
import android.service.notification.StatusBarNotification;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.provider.Alarm;
import com.best.deskclock.provider.AlarmInstance;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;

import java.util.Calendar;
import java.util.concurrent.TimeUnit;

/**
 * #108: Android 12+ refuses startForeground from the background without an exemption. The alarm
 * then still rings: the "checking" notice is skipped, and the ringing notification is posted as a
 * normal notification whose full-screen intent opens the alarm screen.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class AlarmForegroundRefusedTest {

    private final Application mContext = ApplicationProvider.getApplicationContext();
    private final ContentResolver mCr = mContext.getContentResolver();
    private ServiceController<AlarmService> mController;

    @After
    public void tearDown() throws Exception {
        if (mController != null) {
            mController.destroy();
        }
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

    /** Waits for the decision before ringing and for the ring count on the disk executor. */
    private static void idle() throws Exception {
        AlarmService.FIRE_DECISIONS.submit(() -> { }).get(10, TimeUnit.SECONDS);
        AppExecutors.getDiskIO().submit(() -> { }).get(10, TimeUnit.SECONDS);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    /** A service that Android does not let into the foreground. */
    private AlarmService refusingService() {
        mController = Robolectric.buildService(AlarmService.class).create();
        Shadows.shadowOf(mController.get()).setThrowInStartForeground(
            new ForegroundServiceStartNotAllowedException("startForeground not allowed"));
        return mController.get();
    }

    private Notification activeNotification(int id) {
        for (StatusBarNotification n
                : mContext.getSystemService(NotificationManager.class).getActiveNotifications()) {
            if (n.getId() == id) {
                return n.getNotification();
            }
        }
        return null;
    }

    @Test
    public void startForegroundReportsARefusal() {
        final AlarmService service = refusingService();
        final Notification notification = new Notification();
        assertFalse(AlarmNotifications.startForeground(service, notification));
        assertNull(Shadows.shadowOf(service).getLastForegroundNotification());
    }

    @Test
    public void startForegroundReportsSuccess() {
        mController = Robolectric.buildService(AlarmService.class).create();
        final Notification notification = new Notification();
        assertTrue(AlarmNotifications.startForeground(mController.get(), notification));
        assertEquals(AlarmNotifications.ALARM_FIRING_NOTIFICATION_ID,
            Shadows.shadowOf(mController.get()).getLastForegroundNotificationId());
    }

    @Test
    public void aRefusedForegroundStillRingsWithANormalNotification() throws Exception {
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
        final AlarmInstance instance = dueInstance();
        final AlarmService service = refusingService();

        // Both foreground starts are refused: the "checking" notice and the ringing alarm's.
        service.onStartCommand(AlarmStateManager.createStateChangeIntent(mContext, "TEST", instance,
            AlarmInstance.FIRED_STATE), 0, 1);
        assertNull("no checking notice", activeNotification(AlarmService.DECIDING_NOTIFICATION_ID));
        idle();

        assertEquals(AlarmInstance.FIRED_STATE, AlarmInstance.getInstance(mCr, instance.mId).mAlarmState);
        assertEquals("the alarm rings", instance.mId, AlarmService.getRingingInstanceId());
        assertNull(Shadows.shadowOf(service).getLastForegroundNotification());
        final Notification posted = activeNotification(AlarmNotifications.ALARM_FIRING_NOTIFICATION_ID);
        assertNotNull("the ringing notification is posted normally", posted);
        assertNotNull("it opens the alarm screen", posted.fullScreenIntent);
        assertFalse(Shadows.shadowOf(service).isStoppedBySelf());
    }

    @Test
    public void aRefusedForegroundStillRingsWithoutNotificationAccess() throws Exception {
        Shadows.shadowOf(mContext).denyPermissions(Manifest.permission.POST_NOTIFICATIONS);
        final AlarmInstance instance = dueInstance();
        final AlarmService service = refusingService();

        service.onStartCommand(AlarmStateManager.createStateChangeIntent(mContext, "TEST", instance,
            AlarmInstance.FIRED_STATE), 0, 1);
        idle();

        assertEquals(AlarmInstance.FIRED_STATE, AlarmInstance.getInstance(mCr, instance.mId).mAlarmState);
        assertEquals("the alarm rings", instance.mId, AlarmService.getRingingInstanceId());
        assertNull(activeNotification(AlarmNotifications.ALARM_FIRING_NOTIFICATION_ID));
        assertFalse(Shadows.shadowOf(service).isStoppedBySelf());
    }
}
