// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Application;
import android.content.ContentResolver;
import android.provider.CalendarContract;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.alarms.AlarmStateManager;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.provider.CalendarProfile;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlarmManager;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * Issues #23 and #24: after "Force stop", or after "Alarms & reminders" was turned off and on
 * again (Android 12/12L), Android has deleted the app's alarms. The waiting instances are set
 * again; ringing ones are left alone.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class AlarmRescheduleTest {

    private Application mContext;
    private ContentResolver mCr;
    private CalendarProfile mProfile;
    private ShadowAlarmManager mAlarms;

    @Before
    public void setUp() {
        mContext = ApplicationProvider.getApplicationContext();
        mCr = mContext.getContentResolver();
        mAlarms = Shadows.shadowOf(mContext.getSystemService(AlarmManager.class));
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.READ_CALENDAR);
        Robolectric.setupContentProvider(CalendarAlarmSyncTest.FakeCalendarProvider.class, CalendarContract.AUTHORITY);

        mProfile = new CalendarProfile();
        mProfile.name = "Work";
        mProfile.calendarId = 7;
        mProfile.calendarName = "Calendar 7";
        mProfile.accountName = "someone@example.com";
        mProfile.titleRegex = "^Alarm:";
        mProfile.ringAtStart = true;
        mProfile.addProfile(mCr);

        final Calendar c = Calendar.getInstance();
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        c.add(Calendar.HOUR_OF_DAY, 2);
        CalendarAlarmSyncTest.clearEvents();
        CalendarAlarmSyncTest.addEvent(1, 7, c.getTimeInMillis(), "Alarm: Meeting");
        c.add(Calendar.HOUR_OF_DAY, 1);
        CalendarAlarmSyncTest.addEvent(2, 7, c.getTimeInMillis(), "Alarm: Train");
        CalendarAlarmSync.syncAll(mContext);
    }

    @After
    public void drain() throws Exception {
        CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
        AppExecutors.getDiskIO().submit(() -> { }).get();
    }

    private List<AlarmInstance> instances() throws Exception {
        CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
        return AlarmInstance.getInstances(mCr, null);
    }

    /** What "Force stop" does to the app's alarms. */
    private void deleteAllAlarms() {
        final AlarmManager am = mContext.getSystemService(AlarmManager.class);
        for (ShadowAlarmManager.ScheduledAlarm alarm : new ArrayList<>(mAlarms.getScheduledAlarms())) {
            if (alarm.operation != null) {
                am.cancel(alarm.operation);
            }
        }
        assertTrue(mAlarms.getScheduledAlarms().isEmpty());
    }

    private boolean hasWakeUpAt(long time) {
        for (ShadowAlarmManager.ScheduledAlarm alarm : mAlarms.getScheduledAlarms()) {
            if (alarm.getTriggerAtMs() == time) {
                return true;
            }
        }
        return false;
    }

    private long notificationTime(AlarmInstance instance) {
        return instance.getNotificationTime(mContext).getTimeInMillis();
    }

    @Test
    public void forceStopThenProcessStartSetsTheWaitingAlarmsAgain() throws Exception {
        final List<AlarmInstance> waiting = instances();
        assertEquals(2, waiting.size());
        deleteAllAlarms();

        AlarmStateManager.rescheduleWaitingInstances(mContext);

        for (AlarmInstance instance : waiting) {
            assertEquals(AlarmInstance.SILENT_STATE, instance.mAlarmState);
            assertTrue("no wake-up for " + instance.mId, hasWakeUpAt(notificationTime(instance)));
        }
        boolean indicator = false;
        for (ShadowAlarmManager.ScheduledAlarm alarm : mAlarms.getScheduledAlarms()) {
            indicator |= alarm.getAlarmClockInfo() != null;
        }
        assertTrue("next alarm indicator missing", indicator);
    }

    @Test
    public void snoozedAndNotifiedAlarmsGetTheirRingTimeAgain() throws Exception {
        final List<AlarmInstance> waiting = instances();
        AlarmStateManager.setNotificationState(mContext, waiting.get(0));
        deleteAllAlarms();

        AlarmStateManager.rescheduleWaitingInstances(mContext);

        assertTrue(hasWakeUpAt(waiting.get(0).getAlarmTime().getTimeInMillis()));
        assertTrue(hasWakeUpAt(notificationTime(waiting.get(1))));
    }

    @Test
    public void ringingAlarmIsLeftAlone() throws Exception {
        final List<AlarmInstance> waiting = instances();
        AlarmStateManager.setFiredState(mContext, waiting.get(0));
        final int stateBefore = AlarmInstance.getInstance(mCr, waiting.get(0).mId).mAlarmState;
        deleteAllAlarms();

        AlarmStateManager.rescheduleWaitingInstances(mContext);

        assertEquals(stateBefore, AlarmInstance.getInstance(mCr, waiting.get(0).mId).mAlarmState);
        org.junit.Assert.assertFalse(hasWakeUpAt(notificationTime(waiting.get(0))));
        assertTrue(hasWakeUpAt(notificationTime(waiting.get(1))));
    }

    @Test
    public void runningItTwiceKeepsOneWakeUpPerAlarm() throws Exception {
        final List<AlarmInstance> waiting = instances();
        deleteAllAlarms();
        AlarmStateManager.rescheduleWaitingInstances(mContext);
        final int once = mAlarms.getScheduledAlarms().size();
        AlarmStateManager.rescheduleWaitingInstances(mContext);
        assertEquals(once, mAlarms.getScheduledAlarms().size());
        assertTrue(once >= waiting.size());
    }
}
