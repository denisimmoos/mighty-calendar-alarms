// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.Application;
import android.content.ContentResolver;
import android.content.Intent;
import android.provider.CalendarContract;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.alarms.AlarmStateManager;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.mighty.mute.GlobalMuteController;
import com.best.deskclock.mighty.tasker.CalendarTasker;
import com.best.deskclock.mighty.tasker.TaskerBridgeTest;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * The Tasker task of a profile (#77) in the real alarm flow: it starts when the alarm rings, on
 * snooze and on the ring after a snooze if switched on, and never for an alarm that stays quiet.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class CalendarTaskerRunTest {

    private static final String ACTION_TASK = "net.dinglisch.android.tasker.ACTION_TASK";

    private Application mContext;
    private ContentResolver mCr;
    private CalendarProfile mProfile;

    @Before
    public void setUp() {
        mContext = ApplicationProvider.getApplicationContext();
        mCr = mContext.getContentResolver();
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.READ_CALENDAR);
        Robolectric.setupContentProvider(CalendarAlarmSyncTest.FakeCalendarProvider.class, CalendarContract.AUTHORITY);

        mProfile = new CalendarProfile();
        mProfile.name = "Work";
        mProfile.calendarId = 7;
        mProfile.calendarName = "Calendar 7";
        mProfile.accountName = "someone@example.com";
        mProfile.titleRegex = "^Alarm:";
        mProfile.snoozeDuration = 5;
        mProfile.ringAtStart = true;
        mProfile.taskerEnabled = true;
        mProfile.taskerTask = "Lights on";
        mProfile.taskerWhen = CalendarTasker.WHEN_START;
        mProfile.addProfile(mCr);

        final Calendar c = Calendar.getInstance();
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        c.add(Calendar.HOUR_OF_DAY, 2);
        CalendarAlarmSyncTest.clearEvents();
        CalendarAlarmSyncTest.addEvent(1, 7, c.getTimeInMillis(), "Alarm: Meeting");
        CalendarAlarmSync.syncAll(mContext);
    }

    @After
    public void drain() throws Exception {
        CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
        AppExecutors.getDiskIO().submit(() -> { }).get();
    }

    private AlarmInstance instance() {
        final CalendarAlarmEvent event = CalendarAlarmEvent.getEventsForProfile(mCr, mProfile.id).get(0);
        return AlarmInstance.getInstancesByAlarmId(mCr, event.alarmId).get(0);
    }

    /** @return %mca_trigger of every task sent to Tasker so far */
    private List<String> sentTriggers() throws Exception {
        AppExecutors.getDiskIO().submit(() -> { }).get();
        final List<String> triggers = new ArrayList<>();
        for (Intent intent : Shadows.shadowOf(mContext).getBroadcastIntents()) {
            if (ACTION_TASK.equals(intent.getAction())) {
                assertEquals("Lights on", intent.getStringExtra("task_name"));
                final List<String> names = intent.getStringArrayListExtra("varNames");
                triggers.add(intent.getStringArrayListExtra("varValues").get(names.indexOf("%mca_trigger")));
            }
        }
        return triggers;
    }

    private void saveProfile() {
        mProfile.updateProfile(mCr);
    }

    @Test
    public void theTaskStartsWhenTheAlarmRings() throws Exception {
        TaskerBridgeTest.installTasker(mContext, true);
        AlarmStateManager.setFiredState(mContext, instance());
        assertEquals(List.of("start"), sentTriggers());
        // The alarm log says so.
        final List<CalendarAlarmLog.Entry> entries = CalendarAlarmLog.getEntries(mContext, mProfile.id);
        boolean logged = false;
        for (CalendarAlarmLog.Entry entry : entries) {
            if (CalendarAlarmLog.TASKER.equals(entry.type)) {
                logged = true;
                assertEquals("OK;start;Lights on", entry.details);
                assertTrue(!CalendarAlarmLog.isProblem(entry));
            }
        }
        assertTrue(logged);
    }

    @Test
    public void snoozeAndTheRingAfterItStartTheTaskWhenSwitchedOn() throws Exception {
        TaskerBridgeTest.installTasker(mContext, true);
        mProfile.taskerOnSnooze = true;
        mProfile.taskerOnSnoozeRing = true;
        saveProfile();
        final AlarmInstance instance = instance();
        AlarmStateManager.setFiredState(mContext, instance);
        AlarmStateManager.setSnoozeState(mContext, AlarmInstance.getInstance(mCr, instance.mId), false);
        AlarmStateManager.setFiredState(mContext, AlarmInstance.getInstance(mCr, instance.mId));
        assertEquals(List.of("start", "snooze", "snooze_ring"), sentTriggers());
    }

    @Test
    public void withoutTheSnoozeSwitchesOnlyTheRingStartsIt() throws Exception {
        TaskerBridgeTest.installTasker(mContext, true);
        final AlarmInstance instance = instance();
        AlarmStateManager.setFiredState(mContext, instance);
        AlarmStateManager.setSnoozeState(mContext, AlarmInstance.getInstance(mCr, instance.mId), false);
        AlarmStateManager.setFiredState(mContext, AlarmInstance.getInstance(mCr, instance.mId));
        assertEquals(List.of("start"), sentTriggers());
    }

    @Test
    public void onlyTheChosenAlarmOfTheEventStartsTheTask() throws Exception {
        TaskerBridgeTest.installTasker(mContext, true);
        mProfile.ringAtEnd = true;
        mProfile.taskerWhen = CalendarTasker.WHEN_END;
        saveProfile();
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent event = CalendarAlarmEvent.getEventsForProfile(mCr, mProfile.id).get(0);
        AlarmStateManager.setFiredState(mContext, AlarmInstance.getInstancesByAlarmId(mCr, event.alarmId).get(0));
        assertTrue(sentTriggers().isEmpty());
        AlarmStateManager.setFiredState(mContext, AlarmInstance.getInstancesByAlarmId(mCr, event.endAlarmId).get(0));
        assertEquals(List.of("end"), sentTriggers());
    }

    @Test
    public void anOffUntilThatIsOverStartsTheTaskAgain() throws Exception {
        TaskerBridgeTest.installTasker(mContext, true);
        mProfile.taskerEnabled = false;
        mProfile.taskerOffUntil = System.currentTimeMillis() - 60_000L;
        saveProfile();
        AlarmStateManager.setFiredState(mContext, instance());
        assertEquals(List.of("start"), sentTriggers());
    }

    @Test
    public void aProfileTestStartsTheTask() throws Exception {
        TaskerBridgeTest.installTasker(mContext, true);
        final AlarmInstance test = CalendarProfileTester.create(mContext, mProfile.id, System.currentTimeMillis());
        AlarmStateManager.setFiredState(mContext, test);
        assertEquals(List.of("test"), sentTriggers());
    }

    @Test
    public void anAlarmThatStaysQuietStartsNothing() throws Exception {
        TaskerBridgeTest.installTasker(mContext, true);
        GlobalMuteController.offUntil(mContext, System.currentTimeMillis() + 3_600_000L);
        AlarmStateManager.setFiredState(mContext, instance());
        assertTrue(sentTriggers().isEmpty());
    }

    @Test
    public void theTaskerSwitchOffStartsNothing() throws Exception {
        TaskerBridgeTest.installTasker(mContext, true);
        mProfile.taskerEnabled = false;
        saveProfile();
        AlarmStateManager.setFiredState(mContext, instance());
        assertTrue(sentTriggers().isEmpty());
    }

    @Test
    public void withoutTaskerTheAlarmRingsAndTheLogSaysWhy() throws Exception {
        final AlarmInstance instance = instance();
        AlarmStateManager.setFiredState(mContext, instance);
        assertEquals(AlarmInstance.FIRED_STATE, AlarmInstance.getInstance(mCr, instance.mId).mAlarmState);
        assertTrue(sentTriggers().isEmpty());
        boolean logged = false;
        for (CalendarAlarmLog.Entry entry : CalendarAlarmLog.getEntries(mContext, mProfile.id)) {
            if (CalendarAlarmLog.TASKER.equals(entry.type)) {
                logged = true;
                assertEquals("NOT_INSTALLED;start;Lights on", entry.details);
                assertTrue(CalendarAlarmLog.isProblem(entry));
                assertEquals(mContext.getString(com.best.deskclock.R.string.alarm_log_tasker_not_started,
                        "Lights on", mContext.getString(com.best.deskclock.R.string.tasker_when_start),
                        mContext.getString(com.best.deskclock.R.string.tasker_status_not_installed)),
                    CalendarAlarmLog.describeOutcome(mContext, entry));
            }
        }
        assertTrue(logged);
    }
}
