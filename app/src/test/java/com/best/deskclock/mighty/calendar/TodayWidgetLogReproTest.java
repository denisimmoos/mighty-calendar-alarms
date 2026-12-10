// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;

import android.Manifest;
import android.app.Application;
import android.content.ContentResolver;
import android.provider.CalendarContract;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.alarms.AlarmStateManager;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.util.Calendar;
import java.util.List;

/** #73 with the real database: an alarm that rang today stays in the Today widget. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class TodayWidgetLogReproTest {

    /** Lets the widget refreshes started by the alarm states finish before the next test. */
    @org.junit.After
    public void drainBackgroundWork() throws Exception {
        com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
        CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
        org.robolectric.shadows.ShadowLooper.idleMainLooper(700, java.util.concurrent.TimeUnit.MILLISECONDS);
        com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
    }

    @Test
    public void rangAlarmStaysAfterItsEventIsGone() {
        final Application context = ApplicationProvider.getApplicationContext();
        final ContentResolver cr = context.getContentResolver();
        Shadows.shadowOf(context).grantPermissions(Manifest.permission.READ_CALENDAR);
        Robolectric.setupContentProvider(CalendarAlarmSyncTest.FakeCalendarProvider.class, CalendarContract.AUTHORITY);
        final CalendarProfile profile = new CalendarProfile();
        profile.name = "Work";
        profile.calendarId = 7;
        profile.calendarName = "Work";
        profile.accountName = "work@example.com";
        profile.titleRegex = "Alarm:";
        profile.addProfile(cr);
        final Calendar c = Calendar.getInstance();
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        c.add(Calendar.MINUTE, 1);
        CalendarAlarmSyncTest.clearEvents();
        CalendarAlarmSyncTest.CALENDARS.put(7L, "work@example.com");
        CalendarAlarmSyncTest.addEvent(1, 7, c.getTimeInMillis(), "Alarm: Dentist");
        CalendarAlarmSync.syncAll(context);

        final long alarmId = CalendarAlarmEvent.getEventsForProfile(cr, profile.id).get(0).alarmId;
        AlarmInstance instance = AlarmInstance.getInstancesByAlarmId(cr, alarmId).get(0);
        AlarmStateManager.setFiredState(context, instance);
        // Just after the planned ring time, as on the phone.
        final long now = c.getTimeInMillis() + 1000;
        List<TodayAlarms.Item> items = TodayAlarms.forWidget(context, now);
        assertEquals(items.toString(), 1, items.size());
        assertEquals(context.getString(com.best.deskclock.R.string.today_widget_ringing), items.get(0).status());

        instance = AlarmInstance.getInstancesByAlarmId(cr, alarmId).get(0);
        AlarmStateManager.setDismissState(context, instance);
        // The event is gone from the calendar, and the check removes its row.
        CalendarAlarmSyncTest.clearEvents();
        CalendarAlarmSync.syncAll(context);
        CalendarAlarmEvent.deleteEventsForProfile(cr, profile.id);

        items = TodayAlarms.forWidget(context, now);
        assertEquals(items.toString(), 1, items.size());
        assertEquals("Alarm: Dentist", items.get(0).title());
        assertEquals(TodayAlarms.STATE_RANG, items.get(0).state());
        org.junit.Assert.assertFalse(items.get(0).status().isEmpty());
    }
}
