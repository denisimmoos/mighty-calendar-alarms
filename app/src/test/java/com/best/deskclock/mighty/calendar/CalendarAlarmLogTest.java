// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.Application;
import android.content.ContentResolver;
import android.content.SharedPreferences;
import android.provider.CalendarContract;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.alarms.AlarmStateManager;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.utils.BackupAndRestoreUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * The alarm log: one log for all profiles, filtered for a profile's history, kept for the set
 * number of days, part of the backup.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class CalendarAlarmLogTest {

    private Application mContext;
    private ContentResolver mCr;
    private CalendarProfile mProfile;
    private CalendarProfile mOther;

    @Before
    public void setUp() {
        mContext = ApplicationProvider.getApplicationContext();
        mCr = mContext.getContentResolver();
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.READ_CALENDAR);
        Robolectric.setupContentProvider(CalendarAlarmSyncTest.FakeCalendarProvider.class, CalendarContract.AUTHORITY);

        mProfile = profile("Work", 7);
        mOther = profile("Home", 8);

        final Calendar c = Calendar.getInstance();
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        c.add(Calendar.HOUR_OF_DAY, 2);
        CalendarAlarmSyncTest.clearEvents();
        CalendarAlarmSyncTest.addEvent(1, 7, c.getTimeInMillis(), "Alarm: Meeting");
        CalendarAlarmSyncTest.addEvent(2, 8, c.getTimeInMillis(), "Alarm: Dentist");
        CalendarAlarmSync.syncAll(mContext);
    }

    private CalendarProfile profile(String name, long calendarId) {
        final CalendarProfile profile = new CalendarProfile();
        profile.name = name;
        profile.calendarId = calendarId;
        profile.calendarName = "Calendar " + calendarId;
        profile.accountName = "someone@example.com";
        profile.titleRegex = "^Alarm:";
        profile.snoozeDuration = 5;
        profile.addProfile(mContext.getContentResolver());
        return profile;
    }

    @After
    public void drain() throws Exception {
        CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
        com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
    }

    private AlarmInstance instanceOf(CalendarProfile profile) {
        final CalendarAlarmEvent event = CalendarAlarmEvent.getEventsForProfile(mCr, profile.id).get(0);
        return AlarmInstance.getInstancesByAlarmId(mCr, event.alarmId).get(0);
    }

    private static String types(List<CalendarAlarmLog.Entry> entries) {
        final StringBuilder sb = new StringBuilder();
        for (CalendarAlarmLog.Entry entry : entries) {
            sb.append(entry.type).append(entry.minutes > 0 ? "(" + entry.minutes + ")" : "").append(' ');
        }
        return sb.toString().trim();
    }

    private void ringSnoozeRingDismiss(CalendarProfile profile) {
        final AlarmInstance instance = instanceOf(profile);
        AlarmStateManager.setFiredState(mContext, instance);
        AlarmStateManager.setSnoozeState(mContext, AlarmInstance.getInstance(mCr, instance.mId), false);
        AlarmStateManager.setFiredState(mContext, AlarmInstance.getInstance(mCr, instance.mId));
        AlarmStateManager.deleteInstanceAndUpdateParent(mContext, AlarmInstance.getInstance(mCr, instance.mId), false);
    }

    /** Review 2026-12-06: the ring-mode note after "rang" must not hide how long it rang. */
    @Test(timeout = 120000)
    public void ringModeNoteKeepsTheRingTime() {
        final AlarmInstance instance = instanceOf(mProfile);
        AlarmStateManager.setFiredState(mContext, instance);
        final AlarmInstance fired = AlarmInstance.getInstance(mCr, instance.mId);
        CalendarAlarmLog.record(mContext, fired, CalendarAlarmLog.RING_MODE, 0, CalendarRingMode.REASON_SILENCED);
        final CalendarAlarmLog.Entry rang = CalendarAlarmLog.getEntries(mContext, mProfile.id).get(1);
        assertEquals(CalendarAlarmLog.RANG, rang.type);
        final CalendarAlarmLog.Entry later = new CalendarAlarmLog.Entry();
        later.profileId = mProfile.id;
        later.eventKey = rang.eventKey;
        later.slot = rang.slot;
        later.time = rang.time + 40_000;
        assertEquals(40, CalendarAlarmLog.secondsRinging(mCr, later));
    }

    @Test(timeout = 120000)
    public void ringSnoozeAndDismissAreLoggedPerProfile() {
        ringSnoozeRingDismiss(mProfile);

        final List<CalendarAlarmLog.Entry> work = CalendarAlarmLog.getEntries(mContext, mProfile.id);
        // Newest first.
        assertEquals("CAL_DISMISSED CAL_RANG CAL_SNOOZED(5) CAL_RANG", types(work));
        assertEquals("Alarm: Meeting", work.get(0).title);
        assertEquals("Work", work.get(0).profileName);
        assertEquals(CalendarAlarmLog.SLOT_EARLY, work.get(0).slot);

        assertEquals(0, CalendarAlarmLog.getEntries(mContext, mOther.id).size());
        assertEquals(4, alarmEntries().size());

        // Removing the alarm after it was dismissed adds nothing more.
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(4, alarmEntries().size());
    }

    @Test(timeout = 120000)
    public void dismissedAndSnoozedSayHowLongItRangAndHowOftenItWasSnoozed() {
        ringSnoozeRingDismiss(mProfile);
        final List<CalendarAlarmLog.Entry> work = CalendarAlarmLog.getEntries(mContext, mProfile.id);
        final CalendarAlarmLog.Entry dismissed = work.get(0);
        final CalendarAlarmLog.Entry snoozed = work.get(2);
        assertEquals(1, dismissed.snoozeCount);
        assertTrue(dismissed.rangSeconds >= 1);
        assertTrue(snoozed.rangSeconds >= 1);
        assertEquals(0, snoozed.snoozeCount);

        // When the ringing started is found from the last "rang" entry of the same alarm.
        final CalendarAlarmLog.Entry later = new CalendarAlarmLog.Entry();
        later.profileId = mProfile.id;
        later.eventKey = dismissed.eventKey;
        later.slot = dismissed.slot;
        later.time = work.get(1).time + 83_000;
        // The newest entry of the alarm is the dismiss itself, not a "rang": not ringing any more.
        assertEquals(0, CalendarAlarmLog.secondsRinging(mCr, later));

        // The real snooze was 5 min, found in the log, and the total runs from the first ring.
        assertEquals("5:1", dismissed.snoozes);
        assertTrue(dismissed.totalSeconds >= dismissed.rangSeconds);

        dismissed.slot = CalendarAlarmLog.SLOT_UNKNOWN;
        dismissed.rangSeconds = 83;
        dismissed.totalSeconds = 72 * 60 + 5;
        dismissed.snoozeCount = 7;
        dismissed.snoozes = "5:3,10:2,30:2";
        assertEquals("Dismissed after 1 min 23 s of ringing · 1 h 12 min in total"
                + " · snoozed 7 times (3× 5 min, 2× 10 min, 2× 30 min)",
            CalendarAlarmLog.describeOutcome(mContext, dismissed));
        // Dismissed from the notification while snoozed: no ringing time.
        dismissed.rangSeconds = 0;
        dismissed.totalSeconds = 0;
        dismissed.snoozeCount = 1;
        dismissed.snoozes = null;
        assertEquals("Dismissed · snoozed once", CalendarAlarmLog.describeOutcome(mContext, dismissed));
        // Old entries have none of it.
        dismissed.snoozeCount = 0;
        assertEquals("Dismissed", CalendarAlarmLog.describeOutcome(mContext, dismissed));
        // Stopped by the profile's maximum ring time.
        final CalendarAlarmLog.Entry timeout = new CalendarAlarmLog.Entry();
        timeout.type = CalendarAlarmLog.NOT_ANSWERED;
        timeout.rangSeconds = 180;
        timeout.totalSeconds = 25 * 60;
        timeout.snoozeCount = 2;
        timeout.snoozes = "10:2";
        assertEquals("Silenced by timeout after 3 min of ringing · 25 min in total · snoozed 2 times (2× 10 min)",
            CalendarAlarmLog.describeOutcome(mContext, timeout));
        assertTrue(CalendarAlarmLog.isProblem(timeout));
        timeout.rangSeconds = 0;
        timeout.snoozeCount = 0;
        assertEquals("Silenced by timeout (maximum ring time reached)", CalendarAlarmLog.describeOutcome(mContext, timeout));
        snoozed.rangSeconds = 45;
        snoozed.slot = CalendarAlarmLog.SLOT_UNKNOWN;
        assertEquals("Snoozed for 5 min after 45 s of ringing", CalendarAlarmLog.describeOutcome(mContext, snoozed));
        snoozed.rangSeconds = 120;
        assertEquals("Snoozed for 5 min after 2 min of ringing", CalendarAlarmLog.describeOutcome(mContext, snoozed));
    }

    @Test(timeout = 120000)
    public void theLogSaysHowAnAlarmWasSnoozedOrDismissed() {
        final AlarmInstance instance = instanceOf(mProfile);
        AlarmStateManager.setFiredState(mContext, instance);
        // A snooze bubble in the notification.
        final android.content.Intent snooze = AlarmStateManager.createStateChangeIntent(mContext,
            AlarmStateManager.ALARM_SNOOZE_TAG, AlarmInstance.getInstance(mCr, instance.mId), AlarmInstance.SNOOZE_STATE);
        snooze.putExtra(AlarmStateManager.SNOOZE_MINUTES_EXTRA, 10);
        snooze.putExtra(AlarmStateManager.FROM_NOTIFICATION_EXTRA, true);
        AlarmStateManager.handleIntent(mContext, snooze);
        // The volume button on the alarm screen.
        AlarmStateManager.setFiredState(mContext, AlarmInstance.getInstance(mCr, instance.mId));
        CalendarAlarmLog.withSource(CalendarAlarmLog.SOURCE_VOLUME, () ->
            AlarmStateManager.setSnoozeState(mContext, AlarmInstance.getInstance(mCr, instance.mId), false));
        // Flipping the phone.
        AlarmStateManager.setFiredState(mContext, AlarmInstance.getInstance(mCr, instance.mId));
        final android.content.Intent flip = AlarmStateManager.createStateChangeIntent(mContext,
            AlarmStateManager.ALARM_DISMISS_TAG, AlarmInstance.getInstance(mCr, instance.mId),
            AlarmInstance.DISMISSED_STATE);
        flip.putExtra(AlarmStateManager.SOURCE_EXTRA, CalendarAlarmLog.SOURCE_FLIP);
        AlarmStateManager.handleIntent(mContext, flip);

        final List<CalendarAlarmLog.Entry> work = CalendarAlarmLog.getEntries(mContext, mProfile.id);
        assertEquals("CAL_DISMISSED CAL_RANG CAL_SNOOZED(5) CAL_RANG CAL_SNOOZED(10) CAL_RANG", types(work));
        assertEquals(CalendarAlarmLog.SOURCE_FLIP, work.get(0).details);
        assertEquals(CalendarAlarmLog.SOURCE_VOLUME, work.get(2).details);
        assertEquals(CalendarAlarmLog.SOURCE_NOTIFICATION, work.get(4).details);

        final CalendarAlarmLog.Entry snoozed = work.get(4);
        snoozed.slot = CalendarAlarmLog.SLOT_UNKNOWN;
        snoozed.rangSeconds = 45;
        assertEquals("Snoozed for 10 min after 45 s of ringing from the notification",
            CalendarAlarmLog.describeOutcome(mContext, snoozed));
        final CalendarAlarmLog.Entry dismissed = work.get(0);
        dismissed.slot = CalendarAlarmLog.SLOT_UNKNOWN;
        dismissed.rangSeconds = 0;
        dismissed.snoozeCount = 2;
        dismissed.totalSeconds = 0;
        dismissed.snoozes = null;
        assertEquals("Dismissed by flipping the phone · snoozed 2 times",
            CalendarAlarmLog.describeOutcome(mContext, dismissed));
        // Older entries have no source.
        dismissed.details = CalendarAlarmLog.DISMISSED_BY_USER;
        assertEquals("Dismissed · snoozed 2 times", CalendarAlarmLog.describeOutcome(mContext, dismissed));
        // A snooze limit is not a source.
        dismissed.details = CalendarAlarmLog.DISMISSED_SNOOZE_LIMIT;
        dismissed.snoozeCount = 0;
        assertEquals("Dismissed: snooze limit reached", CalendarAlarmLog.describeOutcome(mContext, dismissed));
    }

    @Test(timeout = 120000)
    public void timeoutAfterTheMaximumRingTimeSaysHowLongItRang() {
        final AlarmInstance instance = instanceOf(mProfile);
        AlarmStateManager.setFiredState(mContext, instance);
        AlarmStateManager.setSnoozeState(mContext, AlarmInstance.getInstance(mCr, instance.mId), false);
        AlarmStateManager.setFiredState(mContext, AlarmInstance.getInstance(mCr, instance.mId));
        // A profile with a maximum ring time of 3 min.
        final AlarmInstance ringing = AlarmInstance.getInstance(mCr, instance.mId);
        ringing.mAutoSilenceDuration = 3;
        ringing.mMissedAlarmRepeatLimit = 0;
        AlarmStateManager.setMissedState(mContext, ringing);
        final CalendarAlarmLog.Entry timeout = CalendarAlarmLog.getEntries(mContext, mProfile.id).get(0);
        assertEquals(CalendarAlarmLog.NOT_ANSWERED, timeout.type);
        assertTrue(timeout.rangSeconds >= 1);
        assertEquals(1, timeout.snoozeCount);
        assertEquals("5:1", timeout.snoozes);
        assertTrue(timeout.totalSeconds >= timeout.rangSeconds);
    }

    @Test(timeout = 120000)
    public void howLongItRangIsInTheBackup() throws Exception {
        ringSnoozeRingDismiss(mProfile);
        final org.json.JSONArray backup = CalendarAlarmLog.export(mContext);
        CalendarAlarmLog.restore(mContext, backup, java.util.Collections.singletonMap(mProfile.id, mProfile.id));
        final CalendarAlarmLog.Entry dismissed = CalendarAlarmLog.getEntries(mContext, mProfile.id).get(0);
        assertEquals(CalendarAlarmLog.DISMISSED, dismissed.type);
        assertEquals(1, dismissed.snoozeCount);
        assertEquals("5:1", dismissed.snoozes);
        assertTrue(dismissed.rangSeconds >= 1);
    }

    @Test(timeout = 120000)
    public void dismissingBeforeItRingsIsLoggedOnce() {
        final AlarmInstance instance = instanceOf(mProfile);
        AlarmStateManager.setPreDismissState(mContext, instance, false);
        assertEquals("CAL_DISMISSED_EARLY", types(CalendarAlarmLog.getEntries(mContext, mProfile.id)));
    }

    @Test(timeout = 120000)
    public void renamingAProfileKeepsItsHistory() {
        ringSnoozeRingDismiss(mProfile);
        mProfile.name = "Office";
        mProfile.updateProfile(mCr);

        final List<CalendarAlarmLog.Entry> history = CalendarAlarmLog.getEntries(mContext, mProfile.id);
        assertEquals(4, history.size());
        assertEquals("Office", CalendarAlarmLog.profileLabel(mContext, history.get(0),
            CalendarAlarmLog.currentProfileNames(mCr)));
    }

    @Test(timeout = 120000)
    public void deletedProfileEntriesStayWithItsName() {
        ringSnoozeRingDismiss(mProfile);
        CalendarAlarmSync.deleteProfile(mContext, mProfile.id, false);

        final List<CalendarAlarmLog.Entry> all = alarmEntries();
        assertEquals(4, all.size());
        assertEquals(CalendarProfile.INVALID_ID, all.get(0).profileId);
        assertEquals("Work (deleted)", CalendarAlarmLog.profileLabel(mContext, all.get(0),
            CalendarAlarmLog.currentProfileNames(mCr)));
        // A new profile that gets the same id starts with an empty history.
        assertEquals(0, CalendarAlarmLog.getEntries(mContext, mProfile.id).size());
    }

    @Test(timeout = 120000)
    public void switchedOffAlarmIsLoggedAsSkippedWhenItsTimeHasPassed() {
        final CalendarAlarmEvent event = CalendarAlarmEvent.getEventsForProfile(mCr, mProfile.id).get(0);
        CalendarAlarmSync.setEventEnabled(mContext, event.id, false);
        assertEquals(0, CalendarAlarmLog.getEntries(mContext, mProfile.id).size());

        // The event has started: the calendar no longer lists it as upcoming.
        final CalendarAlarmEvent off = CalendarAlarmEvent.getEvent(mCr, event.id);
        off.begin = System.currentTimeMillis() - TimeUnit.MINUTES.toMillis(1);
        off.save(mCr);
        CalendarAlarmSyncTest.clearEvents();
        CalendarAlarmSync.syncAll(mContext);
        CalendarAlarmSync.syncAll(mContext);

        final List<CalendarAlarmLog.Entry> history = CalendarAlarmLog.getEntries(mContext, mProfile.id);
        assertEquals("CAL_SKIPPED", types(history));
        assertEquals(CalendarAlarmLog.SKIP_ALARM_OFF, history.get(0).details);
    }

    @Test(timeout = 120000)
    public void lateAlarmIsLoggedAsLate() {
        final AlarmInstance instance = instanceOf(mProfile);
        final Calendar past = Calendar.getInstance();
        past.add(Calendar.MINUTE, -7);
        instance.setAlarmTime(past);
        instance.updateInstance(mCr);
        AlarmStateManager.setFiredState(mContext, AlarmInstance.getInstance(mCr, instance.mId));
        final CalendarAlarmLog.Entry entry = CalendarAlarmLog.getEntries(mContext, mProfile.id).get(0);
        assertEquals(CalendarAlarmLog.RANG, entry.type);
        assertTrue("late minutes " + entry.minutes, entry.minutes >= 6 && entry.minutes <= 7);
        assertTrue(CalendarAlarmLog.isProblem(entry));
    }

    @Test(timeout = 120000)
    public void oldEntriesAreRemovedAfterTheKeepTime() throws Exception {
        final JSONObject old = new JSONObject()
            .put("time", System.currentTimeMillis() - TimeUnit.DAYS.toMillis(40))
            .put("type", CalendarAlarmLog.RANG).put("title", "Old").put("profile_id", 99);
        final JSONObject recent = new JSONObject()
            .put("time", System.currentTimeMillis() - TimeUnit.DAYS.toMillis(20))
            .put("type", CalendarAlarmLog.RANG).put("title", "Recent").put("profile_id", 99);
        final HashMap<Long, Long> ids = new HashMap<>();
        ids.put(99L, mProfile.id);
        CalendarAlarmLog.restore(mContext, new JSONArray().put(old).put(recent), ids);

        // Default 30 days.
        List<CalendarAlarmLog.Entry> entries = CalendarAlarmLog.getEntries(mContext, mProfile.id);
        assertEquals(1, entries.size());
        assertEquals("Recent", entries.get(0).title);

        DeskClockApplication.getDefaultSharedPreferences(mContext).edit()
            .putInt(CalendarAlarmLog.KEY_KEEP_DAYS, 10).commit();
        CalendarAlarmLog.prune(mContext);
        assertEquals(0, CalendarAlarmLog.getEntries(mContext, CalendarProfile.INVALID_ID).size());
        assertEquals(10, CalendarAlarmLog.getKeepDays(mContext));
        DeskClockApplication.getDefaultSharedPreferences(mContext).edit()
            .putInt(CalendarAlarmLog.KEY_KEEP_DAYS, 1000).commit();
        assertEquals(CalendarAlarmLog.MAX_KEEP_DAYS, CalendarAlarmLog.getKeepDays(mContext));
    }

    @Test(timeout = 120000)
    public void logAndKeepTimeAreBackedUpAndRestoredWithTheirProfiles() throws Exception {
        final SharedPreferences prefs = DeskClockApplication.getDefaultSharedPreferences(mContext);
        prefs.edit().putInt(CalendarAlarmLog.KEY_KEEP_DAYS, 90).commit();
        ringSnoozeRingDismiss(mProfile);

        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        BackupAndRestoreUtils.settingsToJsonStream(mContext, prefs, prefs.getAll(), out);

        // Changed before restoring.
        prefs.edit().putInt(CalendarAlarmLog.KEY_KEEP_DAYS, 5).commit();
        ringSnoozeRingDismiss(mOther);

        BackupAndRestoreUtils.readJson(mContext, prefs, new ByteArrayInputStream(out.toByteArray()));

        assertEquals(90, CalendarAlarmLog.getKeepDays(mContext));
        CalendarProfile work = null;
        for (CalendarProfile profile : CalendarProfile.getProfiles(mCr)) {
            if (profile.name.equals("Work")) {
                work = profile;
            }
        }
        // The restored profile has a new id, and its history moved with it.
        assertEquals(4, CalendarAlarmLog.getEntries(mContext, work.id).size());
        assertEquals(4, alarmEntries().size());
    }

    @Test(timeout = 120000)
    public void backupWithoutLogKeepsTheLogOnThePhone() throws Exception {
        final SharedPreferences prefs = DeskClockApplication.getDefaultSharedPreferences(mContext);
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        BackupAndRestoreUtils.settingsToJsonStream(mContext, prefs, prefs.getAll(), out);
        final JSONObject json = new JSONObject(out.toString("UTF-8"));
        json.remove("Calendar alarm log");
        json.remove("Integer settings");
        json.put("Integer settings", new JSONObject());

        ringSnoozeRingDismiss(mProfile);
        BackupAndRestoreUtils.readJson(mContext, prefs, new ByteArrayInputStream(json.toString().getBytes("UTF-8")));

        assertEquals(CalendarAlarmLog.DEFAULT_KEEP_DAYS, CalendarAlarmLog.getKeepDays(mContext));
        CalendarProfile work = null;
        for (CalendarProfile profile : CalendarProfile.getProfiles(mCr)) {
            if (profile.name.equals("Work")) {
                work = profile;
            }
        }
        assertEquals(4, CalendarAlarmLog.getEntries(mContext, work.id).size());
    }

    /** All entries except calendar checks. */
    private List<CalendarAlarmLog.Entry> alarmEntries() {
        final List<CalendarAlarmLog.Entry> entries = new java.util.ArrayList<>();
        for (CalendarAlarmLog.Entry entry : CalendarAlarmLog.getEntries(mContext, CalendarProfile.INVALID_ID)) {
            if (!CalendarAlarmLog.isCheck(entry)) {
                entries.add(entry);
            }
        }
        return entries;
    }

    private List<CalendarAlarmLog.Entry> checks() {
        final List<CalendarAlarmLog.Entry> checks = new java.util.ArrayList<>();
        for (CalendarAlarmLog.Entry entry : CalendarAlarmLog.getEntries(mContext, CalendarProfile.INVALID_ID)) {
            if (CalendarAlarmLog.isCheck(entry)) {
                checks.add(entry);
            }
        }
        return checks;
    }

    @Test(timeout = 120000)
    public void calendarChecksAreLoggedOnlyWhenTheyChangeSomething() {
        // The first check in setUp added both alarms.
        assertEquals(1, checks().size());
        assertEquals("other;2;0;0;0", checks().get(0).details);
        assertEquals(0, CalendarAlarmLog.getEntries(mContext, mProfile.id).size());

        // Nothing new: not logged.
        CalendarAlarmSync.syncAll(mContext, CalendarAlarmLog.TRIGGER_INTERVAL);
        assertEquals(1, checks().size());

        // A new event.
        final Calendar c = Calendar.getInstance();
        c.add(Calendar.HOUR_OF_DAY, 5);
        CalendarAlarmSyncTest.addEvent(3, 7, c.getTimeInMillis() - c.getTimeInMillis() % 60000, "Alarm: Lunch");
        CalendarAlarmSync.syncAll(mContext, CalendarAlarmLog.TRIGGER_CHANGE);
        assertEquals(2, checks().size());
        assertEquals("change;1;0;0;0", checks().get(0).details);
        assertEquals("Calendar changed · 1 alarm added",
            CalendarAlarmLog.describeLine(mContext, checks().get(0), new HashMap<>(), true)
                .replaceFirst("^.*? · Calendar", "Calendar"));

        // Synced by the user: always logged.
        CalendarAlarmSync.syncAll(mContext, CalendarAlarmLog.TRIGGER_MANUAL);
        assertEquals(3, checks().size());

        // Every check, if switched on.
        DeskClockApplication.getDefaultSharedPreferences(mContext).edit()
            .putBoolean(CalendarAlarmLog.KEY_LOG_ALL_CHECKS, true).commit();
        CalendarAlarmSync.syncAll(mContext, CalendarAlarmLog.TRIGGER_INTERVAL);
        assertEquals(4, checks().size());
        DeskClockApplication.getDefaultSharedPreferences(mContext).edit()
            .remove(CalendarAlarmLog.KEY_LOG_ALL_CHECKS).commit();
    }

    @Test(timeout = 120000)
    public void unreadableCalendarsAreLoggedOnce() {
        Shadows.shadowOf(mContext).denyPermissions(Manifest.permission.READ_CALENDAR);
        CalendarAlarmSync.syncAll(mContext, CalendarAlarmLog.TRIGGER_INTERVAL);
        CalendarAlarmSync.syncAll(mContext, CalendarAlarmLog.TRIGGER_INTERVAL);
        assertEquals(2, checks().size());
        assertTrue(CalendarAlarmLog.isProblem(checks().get(0)));
    }
    // ---- Settings > Deleted profiles (Denis 2026-11-30) ----

    private void addLaterWorkEvent() {
        final Calendar c = Calendar.getInstance();
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        c.add(Calendar.HOUR_OF_DAY, 5);
        CalendarAlarmSyncTest.addEvent(3, 7, c.getTimeInMillis(), "Alarm: Review");
        CalendarAlarmSync.syncAll(mContext);
    }

    @Test(timeout = 120000)
    public void deletedProfileKeepsItsHistoryAndRingsNoMore() {
        ringSnoozeRingDismiss(mProfile);
        addLaterWorkEvent();
        assertFalse(CalendarAlarmEvent.getEventsForProfile(mCr, mProfile.id).isEmpty());

        CalendarAlarmSync.moveToDeleted(mContext, mProfile.id);

        assertTrue(CalendarAlarmEvent.getEventsForProfile(mCr, mProfile.id).isEmpty());
        assertNull(CalendarProfile.getProfile(mCr, mProfile.id));
        assertEquals(1, CalendarProfile.getProfiles(mCr).size());
        final List<CalendarProfile> deleted = CalendarProfile.getDeletedProfiles(mCr);
        assertEquals(1, deleted.size());
        assertEquals("Work", deleted.get(0).name);
        assertFalse(deleted.get(0).enabled);
        // Its history stays with it, shown as deleted in the log.
        final List<CalendarAlarmLog.Entry> history = CalendarAlarmLog.getEntries(mContext, mProfile.id);
        assertEquals(4, history.size());
        assertEquals("Work (deleted)", CalendarAlarmLog.profileLabel(mContext, history.get(0),
            CalendarAlarmLog.currentProfileNames(mCr)));
        // A later check doesn't bring its alarms back.
        CalendarAlarmSync.syncAll(mContext);
        assertTrue(CalendarAlarmEvent.getEventsForProfile(mCr, mProfile.id).isEmpty());
    }

    @Test(timeout = 120000)
    public void restoredProfileComesBackSwitchedOffAtTheEndWithItsHistory() {
        ringSnoozeRingDismiss(mProfile);
        CalendarAlarmSync.moveToDeleted(mContext, mProfile.id);
        CalendarAlarmSync.restoreDeleted(mContext, mProfile.id);

        final List<CalendarProfile> profiles = CalendarProfile.getProfiles(mCr);
        assertEquals(2, profiles.size());
        assertEquals("Home", profiles.get(0).name);
        assertEquals("Work", profiles.get(1).name);
        assertFalse(profiles.get(1).enabled);
        assertTrue(CalendarProfile.getDeletedProfiles(mCr).isEmpty());
        assertEquals(4, CalendarAlarmLog.getEntries(mContext, mProfile.id).size());
        assertEquals("Work", CalendarAlarmLog.profileLabel(mContext, CalendarAlarmLog.getEntries(mContext, mProfile.id).get(0),
            CalendarAlarmLog.currentProfileNames(mCr)));
    }

    @Test(timeout = 120000)
    public void deletingPermanentlyRemovesTheProfileAndItsEntries() {
        ringSnoozeRingDismiss(mProfile);
        ringSnoozeRingDismiss(mOther);
        // Only a deleted profile can be deleted permanently.
        CalendarAlarmSync.deletePermanently(mContext, mProfile.id);
        assertNotNull(CalendarProfile.getProfile(mCr, mProfile.id));

        CalendarAlarmSync.moveToDeleted(mContext, mProfile.id);
        CalendarAlarmSync.deletePermanently(mContext, mProfile.id);

        assertNull(CalendarProfile.getProfileOrDeleted(mCr, mProfile.id));
        assertEquals(0, CalendarAlarmLog.getEntries(mContext, mProfile.id).size());
        assertEquals(4, CalendarAlarmLog.getEntries(mContext, mOther.id).size());
    }

    @Test(timeout = 120000)
    public void cleanUpDeletesAllDeletedProfiles() {
        CalendarAlarmSync.moveToDeleted(mContext, mProfile.id);
        CalendarAlarmSync.moveToDeleted(mContext, mOther.id);
        CalendarAlarmSync.deleteAllPermanently(mContext);
        assertTrue(CalendarProfile.getProfilesAndDeleted(mCr).isEmpty());
    }

    @Test(timeout = 120000)
    public void onlyTheSetNumberOfDeletedProfilesIsKept() {
        final long now = System.currentTimeMillis();
        for (int i = 0; i < 4; i++) {
            final CalendarProfile p = profile("Old " + i, 9);
            // "Old 0" was deleted longest ago.
            CalendarProfile.markDeleted(mCr, p.id, now - (10 - i) * 60_000L);
        }
        DeletedProfiles.setKeep(mContext, 2);
        DeletedProfiles.trim(mContext);

        final List<CalendarProfile> deleted = CalendarProfile.getDeletedProfiles(mCr);
        assertEquals(2, deleted.size());
        assertEquals("Old 3", deleted.get(0).name);
        assertEquals("Old 2", deleted.get(1).name);
        // The limit is 50 by default, at most 100.
        DeletedProfiles.setKeep(mContext, 500);
        assertEquals(100, DeletedProfiles.getKeep(mContext));
    }

    /** Review 2026-12-01: marking a deleted profile again moved its deletion time. */
    @Test(timeout = 120000)
    public void markingAgainKeepsTheFirstDeletionTime() {
        final CalendarProfile p = profile("Twice", 9);
        CalendarProfile.markDeleted(mCr, p.id, 1_000_000L);
        CalendarProfile.markDeleted(mCr, p.id, 2_000_000L);
        assertEquals(1_000_000L, CalendarProfile.getProfileOrDeleted(mCr, p.id).deletedAt);
    }

    @Test(timeout = 120000)
    public void deletingOverTheLimitDropsTheOldest() {
        final CalendarProfile old = profile("Old", 9);
        CalendarProfile.markDeleted(mCr, old.id, System.currentTimeMillis() - 60_000L);
        DeletedProfiles.setKeep(mContext, 1);
        CalendarAlarmSync.moveToDeleted(mContext, mProfile.id);
        final List<CalendarProfile> deleted = CalendarProfile.getDeletedProfiles(mCr);
        assertEquals(1, deleted.size());
        assertEquals("Work", deleted.get(0).name);
    }

    @Test(timeout = 120000)
    public void aProfileReadBeforeItWasDeletedCantBringItBack() {
        final CalendarProfile stale = CalendarProfile.getProfile(mCr, mProfile.id);
        CalendarAlarmSync.moveToDeleted(mContext, mProfile.id);
        stale.enabled = true;
        stale.updateProfile(mCr);
        assertNull(CalendarProfile.getProfile(mCr, mProfile.id));
        assertEquals(1, CalendarProfile.getDeletedProfiles(mCr).size());
    }

    @Test(timeout = 120000)
    public void backupKeepsDeletedProfilesWithTheirHistory() throws Exception {
        ringSnoozeRingDismiss(mProfile);
        CalendarAlarmSync.moveToDeleted(mContext, mProfile.id);
        final org.json.JSONArray profiles = CalendarProfileRestore.exportProfiles(mCr);
        final org.json.JSONArray log = CalendarAlarmLog.export(mContext);

        CalendarProfileRestore.replaceAll(mContext, profiles, log);

        assertEquals(1, CalendarProfile.getProfiles(mCr).size());
        final List<CalendarProfile> deleted = CalendarProfile.getDeletedProfiles(mCr);
        assertEquals(1, deleted.size());
        assertEquals("Work", deleted.get(0).name);
        assertEquals(4, CalendarAlarmLog.getEntries(mContext, deleted.get(0).id).size());
        assertTrue(CalendarAlarmEvent.getEventsForProfile(mCr, deleted.get(0).id).isEmpty());
    }

    /** Dismiss in the "Upcoming alarm" notification stops every alarm of the event (Denis, 2026-12-05). */
    @Test(timeout = 120000)
    public void dismissFromUpcomingNotificationStopsAllAlarmsOfTheEvent() {
        mProfile.offsetEnabled = true;
        mProfile.offsetMinutes = 10;
        mProfile.ringAtStart = true;
        mProfile.ringAtEnd = true;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);
        CalendarAlarmEvent event = CalendarAlarmEvent.getEventsForProfile(mCr, mProfile.id).get(0);
        assertTrue(event.startAlarmId >= 0);
        final AlarmInstance early = AlarmInstance.getInstancesByAlarmId(mCr, event.alarmId).get(0);

        AlarmStateManager.handleIntent(mContext, AlarmStateManager.createStateChangeIntent(mContext,
            AlarmStateManager.ALARM_DISMISS_TAG, early, AlarmInstance.PREDISMISSED_STATE));

        for (long alarmId : new long[] {event.alarmId, event.startAlarmId, event.endAlarmId}) {
            if (alarmId < 0) {
                continue;
            }
            for (AlarmInstance instance : AlarmInstance.getInstancesByAlarmId(mCr, alarmId)) {
                assertEquals("alarm " + alarmId + " of " + event.alarmId + "/" + event.startAlarmId + "/" + event.endAlarmId, AlarmInstance.PREDISMISSED_STATE, instance.mAlarmState);
            }
        }
        // A calendar check afterwards doesn't bring them back.
        CalendarAlarmSync.syncAll(mContext);
        event = CalendarAlarmEvent.getEventsForProfile(mCr, mProfile.id).get(0);
        // The profile's list shows it as dismissed.
        assertTrue(event.isDismissed());
        for (long alarmId : new long[] {event.alarmId, event.startAlarmId, event.endAlarmId}) {
            if (alarmId < 0) {
                continue;
            }
            for (AlarmInstance instance : AlarmInstance.getInstancesByAlarmId(mCr, alarmId)) {
                assertEquals("alarm " + alarmId + " of " + event.alarmId + "/" + event.startAlarmId + "/" + event.endAlarmId, AlarmInstance.PREDISMISSED_STATE, instance.mAlarmState);
            }
        }
    }
}
