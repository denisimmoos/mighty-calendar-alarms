// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.alarms;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.Application;
import android.app.NotificationManager;
import android.content.ContentResolver;
import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.provider.Alarm;
import com.best.deskclock.provider.AlarmInstance;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.util.Calendar;

/**
 * Issue #62: the firing notification, posted without a foreground service, is removed under the
 * id it was posted with.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class FiringNotificationClearTest {

    @Test
    public void theFiringNotificationIsClearedWhenTheAlarmStops() {
        final Context context = ApplicationProvider.getApplicationContext();
        Shadows.shadowOf((Application) context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
        final ContentResolver cr = context.getContentResolver();
        final Calendar now = Calendar.getInstance();
        final Alarm alarm = new Alarm(now.get(Calendar.YEAR), now.get(Calendar.MONTH),
            now.get(Calendar.DAY_OF_MONTH), now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE));
        alarm.addAlarm(cr);
        final AlarmInstance instance = alarm.createInstanceAfter(now);
        instance.mAlarmState = AlarmInstance.FIRED_STATE;
        instance.addInstance(cr);
        final NotificationManager nm = context.getSystemService(NotificationManager.class);

        // The application context is not a Service: the plain notify() path.
        AlarmNotifications.showAlarmNotification(context, instance);
        assertTrue(Shadows.shadowOf(nm).getAllNotifications().size() > 0);

        AlarmNotifications.clearNotification(context, instance);
        assertEquals(0, Shadows.shadowOf(nm).getAllNotifications().size());
    }
}
