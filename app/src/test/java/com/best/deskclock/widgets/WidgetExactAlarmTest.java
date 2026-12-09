// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.widgets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.utils.WidgetUtils;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlarmManager;

/**
 * Issue #50: on Android 12/12L without "Alarms & reminders", the widget updates are set
 * inexactly instead of crashing; with access they stay exact.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 31)
public class WidgetExactAlarmTest {

    private final Context mContext = ApplicationProvider.getApplicationContext();

    private PendingIntent operation() {
        return PendingIntent.getBroadcast(mContext, 0, new Intent(mContext, DailyWidgetUpdateReceiver.class),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    @Test
    public void withoutExactAlarmAccessTheUpdateIsSetInexactly() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false);
        final AlarmManager am = mContext.getSystemService(AlarmManager.class);

        WidgetUtils.setExactIfAllowed(mContext, am, AlarmManager.RTC, 12_345L, operation());

        final ShadowAlarmManager.ScheduledAlarm alarm = Shadows.shadowOf(am).peekNextScheduledAlarm();
        assertNotNull(alarm);
        assertEquals(12_345L, alarm.getTriggerAtMs());
    }

    @Test
    public void withExactAlarmAccessTheUpdateIsSetExactly() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true);
        final AlarmManager am = mContext.getSystemService(AlarmManager.class);

        WidgetUtils.setExactIfAllowed(mContext, am, AlarmManager.RTC, 54_321L, operation());

        assertEquals(54_321L, Shadows.shadowOf(am).peekNextScheduledAlarm().getTriggerAtMs());
    }
}
