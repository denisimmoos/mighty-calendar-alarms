// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Application;
import android.content.ContentResolver;
import android.content.Intent;
import android.provider.CalendarContract;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.alarms.AlarmStateManager;
import com.best.deskclock.alarms.ExactAlarmPermissionReceiver;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.utils.PermissionUtils;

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

    /**
     * The moment it rings starts AlarmService as a foreground service: with a plain service
     * start Android refused it with battery optimization on, and the alarm was lost. (That it is
     * an alarm clock as well is checked on the emulator: Robolectric's AlarmManager keeps the
     * alarm clock info only for the app's next-alarm indicator.)
     */
    @Test
    public void ringingMomentStartsAForegroundService() throws Exception {
        final AlarmInstance instance = instances().get(0);
        AlarmStateManager.setNotificationState(mContext, instance);
        final long ring = instance.getAlarmTime().getTimeInMillis();
        int foreground = 0;
        int plain = 0;
        for (ShadowAlarmManager.ScheduledAlarm alarm : mAlarms.getScheduledAlarms()) {
            if (alarm.getTriggerAtMs() == ring && alarm.operation != null) {
                foreground += Shadows.shadowOf(alarm.operation).isForegroundServiceIntent() ? 1 : 0;
                plain += Shadows.shadowOf(alarm.operation).isServiceIntent() ? 1 : 0;
            }
        }
        assertEquals("foreground service starts at the ringing moment", 1, foreground);
        assertEquals("plain service starts at the ringing moment", 0, plain);
    }

    @Test
    public void ringingAlarmIsLeftAlone() throws Exception {
        final List<AlarmInstance> waiting = instances();
        AlarmStateManager.setFiredState(mContext, waiting.get(0));
        final int stateBefore = AlarmInstance.getInstance(mCr, waiting.get(0).mId).mAlarmState;
        deleteAllAlarms();

        AlarmStateManager.rescheduleWaitingInstances(mContext);

        assertEquals(stateBefore, AlarmInstance.getInstance(mCr, waiting.get(0).mId).mAlarmState);
        assertFalse(hasWakeUpAt(notificationTime(waiting.get(0))));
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

    @Test
    @Config(sdk = 31)
    public void android12WithoutExactAlarmsSetsAlarmsInexactlyAndWarns() throws Exception {
        ShadowAlarmManager.setCanScheduleExactAlarms(false);
        try {
            final List<AlarmInstance> waiting = instances();
            deleteAllAlarms();
            assertFalse(PermissionUtils.canScheduleExactAlarms(mContext));
            assertTrue(PermissionUtils.isExactAlarmPermissionRevocable());
            assertTrue(PermissionUtils.areEssentialPermissionsNotGranted(mContext));

            // Must not throw, and must not lose the alarms.
            AlarmStateManager.rescheduleWaitingInstances(mContext);

            for (AlarmInstance instance : waiting) {
                assertTrue(hasWakeUpAt(notificationTime(instance)));
            }
        } finally {
            ShadowAlarmManager.setCanScheduleExactAlarms(true);
        }
    }

    @Test
    @Config(sdk = 31)
    public void android12AllowedAgainSetsTheDeletedAlarmsAgain() throws Exception {
        ShadowAlarmManager.setCanScheduleExactAlarms(true);
        final List<AlarmInstance> waiting = instances();
        deleteAllAlarms();

        new ExactAlarmPermissionReceiver().onReceive(mContext,
            new Intent(AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED));
        AppExecutors.getDiskIO().submit(() -> { }).get();

        for (AlarmInstance instance : waiting) {
            assertTrue(hasWakeUpAt(notificationTime(instance)));
        }
    }

    @Test
    public void fromAndroid13TheExactAlarmEntryIsNotShown() {
        assertFalse(PermissionUtils.isExactAlarmPermissionRevocable());
    }
}
