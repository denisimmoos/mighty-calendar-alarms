// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.Application;
import android.content.ContentResolver;
import android.content.Intent;
import android.provider.CalendarContract;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.alarms.AlarmStateManager;
import com.best.deskclock.provider.Alarm;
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

import java.util.Calendar;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class CalendarProfileTesterTest {

    private Application mContext;
    private ContentResolver mCr;
    private CalendarProfile mProfile;

    @Before
    public void setUp() {
        mContext = ApplicationProvider.getApplicationContext();
        mCr = mContext.getContentResolver();
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.READ_CALENDAR);
        Robolectric.setupContentProvider(CalendarAlarmSyncTest.FakeCalendarProvider.class, CalendarContract.AUTHORITY);
        CalendarAlarmSyncTest.clearEvents();
        mProfile = new CalendarProfile();
        mProfile.name = "Work";
        mProfile.calendarId = 7;
        mProfile.calendarName = "Calendar 7";
        mProfile.accountName = "someone@example.com";
        mProfile.titleRegex = "^Alarm:";
        mProfile.volumePercent = 40;
        mProfile.vibrate = true;
        mProfile.autoSilenceDuration = 120;
        mProfile.snoozeDuration = 5;
        mProfile.snoozeMinutes2 = 15;
        mProfile.snoozeMinutes3 = 30;
        mProfile.offsetEnabled = true;
        mProfile.offsetMinutes = 10;
        mProfile.addProfile(mCr);
    }

    @After
    public void drain() throws Exception {
        CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
        com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
    }

    private AlarmInstance createTest() {
        final AlarmInstance instance = CalendarProfileTester.create(mContext, mProfile.id, System.currentTimeMillis());
        assertNotNull(instance);
        return instance;
    }

    /** The test plays the profile's sound: the bell and the Wi-Fi sound options don't apply. */
    @Test
    public void aSilencedProfileStillTestsWithSound() {
        mProfile.silentUntil = CalendarProfile.SILENT_FOREVER;
        mProfile.updateProfile(mCr);
        final CalendarRingMode mode = CalendarRingMode.decide(mContext, createTest());
        assertTrue(mode.sound);
        assertNull(mode.reason);
    }

    @Test
    public void ringsNowWithTheProfilesSettings() {
        final AlarmInstance instance = createTest();
        final long now = System.currentTimeMillis();
        final long due = instance.getAlarmTime().getTimeInMillis();
        // Due this minute, so it rings at once and doesn't count as late.
        assertTrue(due <= now && now - due < 60_000);

        final Alarm alarm = Alarm.getAlarm(mCr, instance.mAlarmId);
        assertNotNull(alarm);
        assertEquals("Test: Work", alarm.label);
        assertEquals(40, alarm.alarmVolume);
        assertTrue(alarm.vibrate);
        assertEquals(120, alarm.autoSilenceDuration);
        assertTrue(alarm.deleteAfterUse);

        final CalendarAlarmEvent event = CalendarAlarmEvent.getEventForAlarm(mCr, alarm.id);
        assertNotNull(event);
        assertTrue(event.isTest());
        assertEquals(mProfile.id, event.profileId);
        // The alarm screen shows the profile's three snooze lengths, and it is not the early
        // alarm (no countdown to the event) nor the alarm at the end (no extending).
        assertEquals(mProfile.id, CalendarAlarmRules.getProfileForAlarm(mCr, alarm.id).id);
        assertEquals(alarm.id, event.startAlarmId);
        assertEquals(Alarm.INVALID_ID, event.alarmId);
        assertEquals(Alarm.INVALID_ID, event.endAlarmId);
        assertEquals(CalendarEventExtender.Result.NOT_APPLICABLE,
            CalendarEventExtender.extend(mContext, alarm.id, now + 600_000));
    }

    @Test
    public void isNotListedAsAnEventAndSurvivesCalendarChecks() {
        final AlarmInstance instance = createTest();
        assertTrue(CalendarAlarmEvent.getEventsForProfile(mCr, mProfile.id).isEmpty());
        CalendarAlarmSync.syncAll(mContext);
        assertNotNull(Alarm.getAlarm(mCr, instance.mAlarmId));
        assertEquals(1, CalendarAlarmEvent.getTestEvents(mCr).size());
        // Also when the profile is switched off: a test always rings.
        mProfile.enabled = false;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);
        assertNotNull(AlarmInstance.getInstance(mCr, instance.mId));
    }

    @Test
    public void isLoggedAsTestAndCleanedUpAfterDismiss() {
        final AlarmInstance instance = createTest();
        AlarmStateManager.setFiredState(mContext, instance);
        AlarmStateManager.deleteInstanceAndUpdateParent(mContext, AlarmInstance.getInstance(mCr, instance.mId), true);
        assertNull(Alarm.getAlarm(mCr, instance.mAlarmId));

        final List<CalendarAlarmLog.Entry> entries = CalendarAlarmLog.getEntries(mContext, mProfile.id);
        assertEquals(2, entries.size());
        for (CalendarAlarmLog.Entry entry : entries) {
            assertEquals("Test: Work", entry.title);
            // Not a calendar event: tapping the entry opens nothing.
            assertFalse(CalendarLogEventOpener.canOpen(entry));
        }
        assertEquals(CalendarAlarmLog.DISMISSED, entries.get(0).type);
        assertEquals(CalendarAlarmLog.RANG, entries.get(1).type);
        assertEquals(0, entries.get(1).minutes);

        // The next calendar check removes the row of the finished test.
        CalendarAlarmSync.syncAll(mContext);
        assertTrue(CalendarAlarmEvent.getTestEvents(mCr).isEmpty());
    }

    @Test
    public void snoozeUsesTheChosenLengthAndRingsAgain() {
        final AlarmInstance instance = createTest();
        AlarmStateManager.setFiredState(mContext, instance);
        final Intent snooze = AlarmStateManager.createStateChangeIntent(mContext, "test",
            AlarmInstance.getInstance(mCr, instance.mId), AlarmInstance.SNOOZE_STATE);
        snooze.putExtra(AlarmStateManager.SNOOZE_MINUTES_EXTRA, 15);
        AlarmStateManager.handleIntent(mContext, snooze);
        final AlarmInstance snoozed = AlarmInstance.getInstance(mCr, instance.mId);
        assertEquals(AlarmInstance.SNOOZE_STATE, snoozed.mAlarmState);
        final long inMinutes = (snoozed.getAlarmTime().getTimeInMillis() - System.currentTimeMillis()) / 60_000L;
        assertTrue("snoozed for " + inMinutes, inMinutes >= 13 && inMinutes <= 15);
        // A calendar check leaves the snoozed test alone.
        CalendarAlarmSync.syncAll(mContext);
        assertNotNull(AlarmInstance.getInstance(mCr, instance.mId));
    }

    @Test
    public void aNewTestReplacesTheOldOneAndDeletingTheProfileStopsIt() {
        final AlarmInstance first = createTest();
        AlarmStateManager.setFiredState(mContext, first);
        final AlarmInstance second = createTest();
        // Only the new test is left (the database may reuse the old ids), and it is not ringing yet.
        assertEquals(1, Alarm.getAlarms(mCr, null).size());
        assertEquals(1, AlarmInstance.getInstances(mCr, null).size());
        assertEquals(second.mId, AlarmInstance.getInstances(mCr, null).get(0).mId);
        assertFalse(AlarmInstance.getInstances(mCr, null).get(0).mAlarmState == AlarmInstance.FIRED_STATE);
        assertEquals(1, CalendarAlarmEvent.getTestEvents(mCr).size());

        CalendarAlarmSync.deleteProfile(mContext, mProfile.id);
        assertNull(Alarm.getAlarm(mCr, second.mAlarmId));
        assertTrue(CalendarAlarmEvent.getTestEvents(mCr).isEmpty());
    }

    @Test
    public void aNewProfileStopsRingingAfter20MinutesByDefault() {
        assertEquals(20 * 60, new CalendarProfile().autoSilenceDuration);
    }

    @Test
    public void aDeletedProfileCannotBeTested() {
        final long id = mProfile.id;
        CalendarAlarmSync.deleteProfile(mContext, id);
        assertNull(CalendarProfileTester.create(mContext, id, System.currentTimeMillis()));
        assertTrue(Alarm.getAlarms(mCr, null).isEmpty());
    }

    /** Issue #148: a test that can't ring says so. */
    @Test
    public void aFailedTestIsShown() throws Exception {
        CalendarProfileTester.start(mContext, mProfile.id + 100);
        drain();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();

        final android.widget.Toast toast = org.robolectric.shadows.ShadowToast.getLatestToast();
        assertNotNull("The failed test says nothing", toast);
        assertEquals(mContext.getString(com.best.deskclock.R.string.calendar_alarm_test_failed),
            ((android.widget.TextView) toast.getView().findViewById(com.best.deskclock.R.id.toast_text)).getText().toString());
    }
}
