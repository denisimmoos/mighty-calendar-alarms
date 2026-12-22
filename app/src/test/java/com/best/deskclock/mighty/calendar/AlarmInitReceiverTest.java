// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Application;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.CalendarContract;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.alarms.AlarmInitReceiver;
import com.best.deskclock.alarms.PowerOffAlarmReceiver;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.base.PackageReplacedReceiver;
import com.best.deskclock.data.SettingsDAO;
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
import org.robolectric.shadows.ShadowPowerManager;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * After a restart, an app update, a change of time or of time zone, Android has dropped or
 * shifted the app's wake-ups: {@link AlarmInitReceiver} and {@link PackageReplacedReceiver}
 * set every waiting alarm again in AlarmManager and let the phone sleep afterwards. The
 * power-off alarm status broadcast dismisses or snoozes the matching instance.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class AlarmInitReceiverTest {

    private static final String UPDATE_ALARM = "org.codeaurora.poweroffalarm.action.UPDATE_ALARM";
    private static final String POWER_OFF_PERMISSION = "org.codeaurora.permission.POWER_OFF_ALARM";

    private Application mContext;
    private ContentResolver mCr;
    private ShadowAlarmManager mAlarms;

    @Before
    public void setUp() throws Exception {
        mContext = ApplicationProvider.getApplicationContext();
        mCr = mContext.getContentResolver();
        mAlarms = Shadows.shadowOf(mContext.getSystemService(AlarmManager.class));
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.READ_CALENDAR);
        Robolectric.setupContentProvider(CalendarAlarmSyncTest.FakeCalendarProvider.class, CalendarContract.AUTHORITY);

        final CalendarProfile profile = new CalendarProfile();
        profile.name = "Work";
        profile.calendarId = 7;
        profile.calendarName = "Calendar 7";
        profile.accountName = "someone@example.com";
        profile.titleRegex = "^Alarm:";
        profile.ringAtStart = true;
        profile.addProfile(mCr);

        final Calendar c = Calendar.getInstance();
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        c.add(Calendar.HOUR_OF_DAY, 2);
        CalendarAlarmSyncTest.clearEvents();
        CalendarAlarmSyncTest.addEvent(1, 7, c.getTimeInMillis(), "Alarm: Meeting");
        c.add(Calendar.HOUR_OF_DAY, 1);
        CalendarAlarmSyncTest.addEvent(2, 7, c.getTimeInMillis(), "Alarm: Train");
        CalendarAlarmSync.syncAll(mContext);
        drain();
    }

    @After
    public void tearDown() throws Exception {
        drain();
    }

    private static void drain() throws Exception {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
        AppExecutors.getDiskIO().submit(() -> { }).get();
        CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
    }

    /** What a restart or an update does to the app's alarms. */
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

    private void send(Intent intent) throws Exception {
        mContext.sendBroadcast(intent.setPackage(mContext.getPackageName()));
        drain();
    }

    /** As the system's power-off alarm app sends it: with the permission the receiver demands. */
    private void sendAsPowerOffAlarm(Intent intent) throws Exception {
        mContext.sendBroadcast(intent.setPackage(mContext.getPackageName()), POWER_OFF_PERMISSION);
        drain();
    }

    private void assertAlarmsSetAgainAfter(String action) throws Exception {
        final List<AlarmInstance> waiting = AlarmInstance.getInstances(mCr, null);
        assertEquals(2, waiting.size());
        deleteAllAlarms();

        send(new Intent(action));

        final List<AlarmInstance> after = AlarmInstance.getInstances(mCr, null);
        assertEquals(2, after.size());
        for (AlarmInstance instance : after) {
            assertTrue(action + ": no wake-up for " + instance.mId,
                hasWakeUpAt(instance.getNotificationTime(mContext).getTimeInMillis()));
        }
        final PowerManager.WakeLock wl = ShadowPowerManager.getLatestWakeLock();
        assertNotNull(wl);
        assertFalse(action + ": wake lock still held", wl.isHeld());
    }

    @Test
    public void lockedBootSetsTheAlarmsAgain() throws Exception {
        assertAlarmsSetAgainAfter(Intent.ACTION_LOCKED_BOOT_COMPLETED);
    }

    @Test
    public void bootSetsTheAlarmsAgain() throws Exception {
        assertAlarmsSetAgainAfter(Intent.ACTION_BOOT_COMPLETED);
    }

    @Test
    public void timeSetSetsTheAlarmsAgain() throws Exception {
        assertAlarmsSetAgainAfter(Intent.ACTION_TIME_CHANGED);
    }

    @Test
    public void timeZoneChangeSetsTheAlarmsAgain() throws Exception {
        assertAlarmsSetAgainAfter(Intent.ACTION_TIMEZONE_CHANGED);
    }

    @Test
    public void localeChangeSetsTheAlarmsAgain() throws Exception {
        assertAlarmsSetAgainAfter(Intent.ACTION_LOCALE_CHANGED);
    }

    @Test
    public void appUpdateSetsTheAlarmsAgain() throws Exception {
        assertAlarmsSetAgainAfter(Intent.ACTION_MY_PACKAGE_REPLACED);
    }

    private int globalId() {
        return SettingsDAO.getGlobalIntentId(DeskClockApplication.getDefaultSharedPreferences(mContext));
    }

    /** #128: the receiver is exported, so an explicit broadcast can bring any action, or none. */
    @Test
    public void otherActionsChangeNothing() throws Exception {
        deleteAllAlarms();
        final int before = globalId();
        for (String action : new String[]{Intent.ACTION_TIME_TICK, "com.example.ANYTHING", null}) {
            send(new Intent(action).setClass(mContext, AlarmInitReceiver.class));
        }
        assertEquals(before, globalId());
        assertTrue(mAlarms.getScheduledAlarms().isEmpty());
    }

    /**
     * #128: the wake-ups already set stay valid until the repair that sets them again has its
     * turn, also if the background thread is busy.
     */
    @Test
    public void alarmsStayValidUntilTheRepairRuns() throws Exception {
        final int before = globalId();
        final CountDownLatch release = new CountDownLatch(1);
        AppExecutors.getDiskIO().execute(() -> {
            try {
                release.await(30, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        try {
            mContext.sendBroadcast(new Intent(Intent.ACTION_TIME_CHANGED).setPackage(mContext.getPackageName()));
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(before, globalId());
        } finally {
            release.countDown();
        }
        drain();
        assertEquals(before + 1, globalId());
        for (AlarmInstance instance : AlarmInstance.getInstances(mCr, null)) {
            assertTrue(hasWakeUpAt(instance.getNotificationTime(mContext).getTimeInMillis()));
        }
    }

    @Test
    public void packageReplacedReceiverIgnoresOtherActions() throws Exception {
        deleteAllAlarms();
        new PackageReplacedReceiver().onReceive(mContext, new Intent(Intent.ACTION_TIME_TICK));
        drain();
        assertTrue(mAlarms.getScheduledAlarms().isEmpty());
    }

    @Test
    public void powerOffAlarmDismissEndsTheMatchingInstance() throws Exception {
        final AlarmInstance first = AlarmInstance.getInstances(mCr, null).get(0);
        sendAsPowerOffAlarm(new Intent(UPDATE_ALARM)
            .putExtra("time", first.getAlarmTime().getTimeInMillis())
            .putExtra("status", 3));

        final AlarmInstance after = AlarmInstance.getInstance(mCr, first.mId);
        assertTrue("instance still waiting", after == null
            || after.mAlarmState == AlarmInstance.DISMISSED_STATE
            || after.mAlarmState == AlarmInstance.PREDISMISSED_STATE);
    }

    @Test
    public void powerOffAlarmSnoozeMovesTheInstanceToTheSnoozeTime() throws Exception {
        final AlarmInstance first = AlarmInstance.getInstances(mCr, null).get(0);
        final Calendar snooze = Calendar.getInstance();
        snooze.set(Calendar.SECOND, 0);
        snooze.set(Calendar.MILLISECOND, 0);
        snooze.add(Calendar.MINUTE, 30);
        sendAsPowerOffAlarm(new Intent(UPDATE_ALARM)
            .putExtra("time", first.getAlarmTime().getTimeInMillis())
            .putExtra("status", 2)
            .putExtra("snooze_time", snooze.getTimeInMillis()));

        final AlarmInstance after = AlarmInstance.getInstance(mCr, first.mId);
        assertEquals(AlarmInstance.SNOOZE_STATE, after.mAlarmState);
        assertEquals(snooze.getTimeInMillis(), after.getAlarmTime().getTimeInMillis());
    }

    @Test
    public void powerOffAlarmSnoozeInThePastChangesNothing() throws Exception {
        final AlarmInstance first = AlarmInstance.getInstances(mCr, null).get(0);
        final long before = first.getAlarmTime().getTimeInMillis();
        sendAsPowerOffAlarm(new Intent(UPDATE_ALARM)
            .putExtra("time", before)
            .putExtra("status", 2)
            .putExtra("snooze_time", System.currentTimeMillis() - 60_000L));

        final AlarmInstance after = AlarmInstance.getInstance(mCr, first.mId);
        assertEquals(first.mAlarmState, after.mAlarmState);
        assertEquals(before, after.getAlarmTime().getTimeInMillis());
    }

    @Test
    public void powerOffAlarmForAnUnknownTimeChangesNothing() throws Exception {
        final List<AlarmInstance> before = AlarmInstance.getInstances(mCr, null);
        sendAsPowerOffAlarm(new Intent(UPDATE_ALARM).putExtra("time", 12345L).putExtra("status", 3));
        final List<AlarmInstance> after = AlarmInstance.getInstances(mCr, null);
        assertEquals(before.size(), after.size());
        for (int i = 0; i < before.size(); i++) {
            assertEquals(before.get(i).mAlarmState, after.get(i).mAlarmState);
        }
    }

    /** Android, not the receiver, keeps other apps out: Robolectric doesn't check this. */
    @Test
    public void powerOffAlarmReceiverNeedsThePowerOffAlarmPermission() throws Exception {
        final ActivityInfo info = mContext.getPackageManager().getReceiverInfo(
            new ComponentName(mContext, PowerOffAlarmReceiver.class), 0);
        assertEquals(POWER_OFF_PERMISSION, info.permission);
        assertTrue(info.exported);
    }
}
