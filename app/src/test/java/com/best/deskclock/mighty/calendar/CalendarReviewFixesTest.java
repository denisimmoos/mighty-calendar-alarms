// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Application;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.SharedPreferences;
import android.net.Uri;
import android.provider.CalendarContract;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.alarms.AlarmStateManager;
import com.best.deskclock.data.CustomRingtone;
import com.best.deskclock.data.CustomRingtoneDAO;
import com.best.deskclock.provider.Alarm;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.utils.BackupAndRestoreUtils;
import com.best.deskclock.utils.Utils;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlarmManager;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;
import java.util.concurrent.TimeUnit;

/**
 * Reproduces the findings of the code review of 0.9.11-beta, one test or more per finding, and
 * checks that they are fixed.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class CalendarReviewFixesTest {

    private static final long CALENDAR_ID = 7;
    private static final int RING_SECONDS = 10 * 60;

    private Application mContext;
    private ContentResolver mCr;
    private CalendarProfile mProfile;
    private TimeZone mZone;

    @Before
    public void setUp() {
        mZone = TimeZone.getDefault();
        mContext = ApplicationProvider.getApplicationContext();
        mCr = mContext.getContentResolver();
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.READ_CALENDAR);
        Robolectric.setupContentProvider(CalendarAlarmSyncTest.FakeCalendarProvider.class, CalendarContract.AUTHORITY);
        CalendarAlarmSyncTest.clearEvents();

        mProfile = new CalendarProfile();
        mProfile.name = "Work";
        mProfile.calendarId = CALENDAR_ID;
        mProfile.calendarName = "Calendar 7";
        mProfile.accountName = "someone@example.com";
        mProfile.titleRegex = "^Alarm:";
        mProfile.autoSilenceDuration = RING_SECONDS;
        mProfile.addProfile(mCr);
    }

    @After
    public void tearDown() throws Exception {
        TimeZone.setDefault(mZone);
        CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
        com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
    }

    private static long minuteIn(int minutes) {
        final Calendar c = Calendar.getInstance();
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        c.add(Calendar.MINUTE, minutes);
        return c.getTimeInMillis();
    }

    private List<CalendarAlarmEvent> rows() {
        return CalendarAlarmEvent.getEventsForProfile(mCr, mProfile.id);
    }

    private CalendarAlarmEvent row() {
        return rows().get(0);
    }

    private AlarmInstance instanceOf(long alarmId) {
        final List<AlarmInstance> instances = AlarmInstance.getInstancesByAlarmId(mCr, alarmId);
        assertEquals(1, instances.size());
        return instances.get(0);
    }

    private boolean scheduledNear(long time) {
        final ShadowAlarmManager alarms = Shadows.shadowOf(mContext.getSystemService(AlarmManager.class));
        for (ShadowAlarmManager.ScheduledAlarm alarm : alarms.getScheduledAlarms()) {
            if (Math.abs(alarm.getTriggerAtMs() - time) < TimeUnit.SECONDS.toMillis(5)) {
                return true;
            }
        }
        return false;
    }

    private List<CalendarAlarmLog.Entry> log() {
        return CalendarAlarmLog.getEntries(mContext, mProfile.id);
    }

    private long countOf(String type) {
        return log().stream().filter(e -> type.equals(e.type)).count();
    }

    /** Makes the profile look checked a while ago, as on a phone that has been running. */
    private void lastCheckedMinutesAgo(int minutes) {
        com.best.deskclock.DeskClockApplication.getDeviceSharedPreferences(mContext, "calendar_alarm_sync_state").edit()
            .putLong("p" + mProfile.id, System.currentTimeMillis() - TimeUnit.MINUTES.toMillis(minutes)).commit();
    }

    // -----------------------------------------------------------------------------------------
    // 1) Two alarms in the same minute

    @Test
    public void alarmQueuedBehindAnotherKeepsItsFullRingTime() {
        final long begin = minuteIn(120);
        CalendarAlarmSyncTest.addEvent(1, CALENDAR_ID, begin, "Alarm: Second");
        CalendarAlarmSync.syncAll(mContext);
        final AlarmInstance instance = instanceOf(row().alarmId);
        AlarmStateManager.setFiredState(mContext, AlarmInstance.getInstance(mCr, instance.mId));
        final long normalEnd = begin + TimeUnit.SECONDS.toMillis(RING_SECONDS);
        assertTrue(scheduledNear(normalEnd));
        assertEquals(1, countOf(CalendarAlarmLog.RANG));

        // Another alarm is ringing: this one waits, silently. Before, its maximum ring time ran
        // while it waited, and the log said it rang.
        AlarmStateManager.onQueuedBehindAnotherAlarm(mContext, AlarmInstance.getInstance(mCr, instance.mId));
        assertFalse(scheduledNear(normalEnd));
        assertEquals(0, countOf(CalendarAlarmLog.RANG));

        // The other alarm is dismissed: this one rings now, for its full ring time.
        final long start = System.currentTimeMillis();
        AlarmStateManager.onQueuedAlarmStarts(mContext, AlarmInstance.getInstance(mCr, instance.mId));
        final long end = start + TimeUnit.SECONDS.toMillis(RING_SECONDS);
        assertTrue(scheduledNear(end));
        final Calendar ringEnd = CalendarAlarmTimes.getRingEnd(mContext, instance.mId);
        assertNotNull(ringEnd);
        assertTrue(Math.abs(ringEnd.getTimeInMillis() - end) < 5000);
        assertEquals(1, countOf(CalendarAlarmLog.RANG));
        final CalendarAlarmLog.Entry rang = log().get(0);
        assertEquals(CalendarAlarmLog.RANG_AFTER_OTHER, rang.details);
        assertEquals("Rang after another alarm", CalendarAlarmLog.describeOutcome(mContext, rang));
    }

    // -----------------------------------------------------------------------------------------
    // 2) Change of time zone

    @Test
    public void timeZoneChangeToTheEastKeepsTheAlarmAtItsRealMoment() {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin"));
        final long begin = minuteIn(180);
        CalendarAlarmSyncTest.addEvent(1, CALENDAR_ID, begin, "Alarm: Flight");
        CalendarAlarmSync.syncAll(mContext);
        final long alarmId = row().alarmId;
        final long instanceId = instanceOf(alarmId).mId;

        // Flown to Tokyo, 8 hours ahead: the same clock time is a moment long past.
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"));
        assertTrue(AlarmInstance.getInstance(mCr, instanceId).getAlarmTime().getTimeInMillis()
            < System.currentTimeMillis());

        // What the app does on the time zone broadcast.
        assertEquals(1, CalendarAlarmTimes.restoreAfterZoneChange(mContext));
        AlarmStateManager.fixAlarmInstances(mContext);
        final AlarmInstance after = AlarmInstance.getInstance(mCr, instanceId);
        assertNotNull("the alarm counted as missed and was removed", after);
        assertTrue(after.mAlarmState < AlarmInstance.FIRED_STATE);
        assertEquals(begin, after.getAlarmTime().getTimeInMillis());

        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent event = row();
        assertTrue("the alarm was used up", event.alarmId >= 0);
        assertEquals(begin, instanceOf(event.alarmId).getAlarmTime().getTimeInMillis());
        assertEquals(0, countOf(CalendarAlarmLog.MISSED));
    }

    @Test
    public void timeZoneChangeToTheWestDoesNotRingHoursLate() {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin"));
        final long begin = minuteIn(180);
        CalendarAlarmSyncTest.addEvent(1, CALENDAR_ID, begin, "Alarm: Call");
        CalendarAlarmSync.syncAll(mContext);
        final long instanceId = instanceOf(row().alarmId).mId;

        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"));
        assertEquals(1, CalendarAlarmTimes.restoreAfterZoneChange(mContext));
        AlarmStateManager.fixAlarmInstances(mContext);
        assertEquals(begin, AlarmInstance.getInstance(mCr, instanceId).getAlarmTime().getTimeInMillis());
    }

    // -----------------------------------------------------------------------------------------
    // 3) Event that arrives after its start

    @Test
    public void eventThatArrivesJustAfterItsStartStillRings() {
        CalendarAlarmSync.syncAll(mContext);
        lastCheckedMinutesAgo(5);
        // Made on another device for right now, synced to this phone two minutes late.
        CalendarAlarmSyncTest.addEvent(1, CALENDAR_ID, minuteIn(-2), "Alarm: Now");
        CalendarAlarmSync.syncAll(mContext);

        final CalendarAlarmEvent event = row();
        assertTrue("no alarm for the late event", event.alarmId >= 0);
        final long rings = instanceOf(event.alarmId).getAlarmTime().getTimeInMillis();
        assertTrue(rings > System.currentTimeMillis());
        assertTrue(rings <= System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(1));

        // Only once: the next check leaves it as it is.
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(event.alarmId, row().alarmId);
    }

    @Test
    public void eventThatArrivesLongAfterItsStartIsLogged() {
        CalendarAlarmSync.syncAll(mContext);
        lastCheckedMinutesAgo(40);
        CalendarAlarmSyncTest.addEvent(1, CALENDAR_ID, minuteIn(-30), "Alarm: Too late");
        CalendarAlarmSync.syncAll(mContext);

        assertTrue(row().alarmId < 0);
        assertEquals(1, countOf(CalendarAlarmLog.SKIPPED));
        final CalendarAlarmLog.Entry skipped = log().get(0);
        assertEquals(CalendarAlarmLog.SKIP_ARRIVED_LATE, skipped.details);
        assertEquals("Skipped: the event arrived after its start",
            CalendarAlarmLog.describeOutcome(mContext, skipped));
        // Once.
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(1, countOf(CalendarAlarmLog.SKIPPED));
    }

    @Test
    public void pastEventsOfANewProfileDoNotRing() {
        // No earlier check: a new profile, a new phone or the first start after an update.
        CalendarAlarmSyncTest.addEvent(1, CALENDAR_ID, minuteIn(-2), "Alarm: Earlier");
        CalendarAlarmSync.syncAll(mContext);
        assertTrue(rows().isEmpty() || row().alarmId < 0);
        assertEquals(0, countOf(CalendarAlarmLog.SKIPPED));
    }

    @Test
    public void eventSeenBeforeItsStartIsNotLate() {
        lastCheckedMinutesAgo(5);
        CalendarAlarmSyncTest.addEvent(1, CALENDAR_ID, minuteIn(-10), "Alarm: Known");
        CalendarAlarmSync.syncAll(mContext);
        // It started before the last check, so that check saw it already: nothing new.
        assertTrue(rows().isEmpty() || row().alarmId < 0);
        assertEquals(0, countOf(CalendarAlarmLog.SKIPPED));
    }

    // -----------------------------------------------------------------------------------------
    // 4) The repeated hour when the clock goes back

    /** The two moments of 02:30 on 31 October 2027 in Berlin: summer time, then winter time. */
    private static long[] repeatedHalfPastTwo() {
        final Calendar utc = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        utc.clear();
        utc.set(2027, Calendar.OCTOBER, 31, 0, 30, 0);
        final long first = utc.getTimeInMillis();
        return new long[]{first, first + TimeUnit.HOURS.toMillis(1)};
    }

    private AlarmInstance instanceAt(long moment) {
        final Calendar local = Calendar.getInstance();
        local.setTimeInMillis(moment);
        final Alarm alarm = new Alarm(local.get(Calendar.YEAR), local.get(Calendar.MONTH),
            local.get(Calendar.DAY_OF_MONTH), local.get(Calendar.HOUR_OF_DAY), local.get(Calendar.MINUTE));
        alarm.enabled = true;
        alarm.addAlarm(mCr);
        final AlarmInstance instance = alarm.createInstanceAfter(Calendar.getInstance());
        instance.addInstance(mCr);
        CalendarAlarmTimes.setRealTime(mContext, instance.mId, moment);
        return instance;
    }

    @Test
    public void bothMomentsOfTheRepeatedHourAreKept() {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin"));
        final long[] moments = repeatedHalfPastTwo();
        final AlarmInstance first = instanceAt(moments[0]);
        final AlarmInstance second = instanceAt(moments[1]);
        // The clock time alone is the same for both.
        assertEquals(first.getAlarmTime().getTimeInMillis(), second.getAlarmTime().getTimeInMillis());
        assertEquals(moments[0], CalendarAlarmTimes.alarmTimeOf(mContext, first).getTimeInMillis());
        assertEquals(moments[1], CalendarAlarmTimes.alarmTimeOf(mContext, second).getTimeInMillis());

        // Android is asked to ring at the real moment, not at the clock time.
        AlarmInstance.deleteInstance(mCr, first.mId);
        AlarmStateManager.registerInstance(mContext, second, true);
        final AlarmManager.AlarmClockInfo next = mContext.getSystemService(AlarmManager.class).getNextAlarmClock();
        assertNotNull(next);
        assertEquals(moments[1], next.getTriggerTime());
    }

    @Test
    public void alarmFiredAtTheFirstHalfPastTwoWaitsForTheSecond() {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin"));
        final long[] moments = repeatedHalfPastTwo();
        final Calendar firstAsClock = Calendar.getInstance();
        firstAsClock.setTimeInMillis(moments[0]);
        final Calendar real = Calendar.getInstance();
        real.setTimeInMillis(moments[1]);
        // At the first 02:30 an alarm for the second one, whose clock time reads as the first.
        assertTrue(AlarmStateManager.firesBeforeRealTime(firstAsClock, real, moments[0] + 5000));
        // At the second 02:30 it rings.
        assertFalse(AlarmStateManager.firesBeforeRealTime(firstAsClock, real, moments[1]));
        // A normal alarm, or one without a known real moment, rings at its time.
        assertFalse(AlarmStateManager.firesBeforeRealTime(real, real, moments[1]));
        assertFalse(AlarmStateManager.firesBeforeRealTime(firstAsClock, null, moments[0]));
    }

    @Test
    public void syncStoresTheRealMomentOfEveryAlarm() {
        final long begin = minuteIn(90);
        CalendarAlarmSyncTest.addEvent(1, CALENDAR_ID, begin, "Alarm: Real");
        CalendarAlarmSync.syncAll(mContext);
        final AlarmInstance instance = instanceOf(row().alarmId);
        final Calendar real = CalendarAlarmTimes.getRealTime(mContext, instance);
        assertNotNull(real);
        assertEquals(begin, real.getTimeInMillis());
    }

    // -----------------------------------------------------------------------------------------
    // 5) Wi-Fi scan refused by Android

    @Test
    public void refusedWifiScanIsNamedWhenTheAlarmStaysQuiet() {
        CalendarAlarmSyncTest.addEvent(1, CALENDAR_ID, minuteIn(60), "Alarm: Office");
        CalendarAlarmSync.syncAll(mContext);
        final AlarmInstance instance = instanceOf(row().alarmId);

        CalendarWifiPrescan.recordScanResult(mContext, false, System.currentTimeMillis());
        CalendarWifiGate.notifySkipped(mContext, instance, CalendarWifi.Result.NOT_NEAR);
        CalendarAlarmLog.Entry entry = log().get(0);
        assertEquals(CalendarAlarmLog.SKIP_WIFI_NO_SCAN, entry.details);
        assertTrue(CalendarAlarmLog.describeOutcome(mContext, entry).contains("refused"));

        // A scan that worked, or one refused long ago, is the normal "not near".
        CalendarWifiPrescan.recordScanResult(mContext, true, System.currentTimeMillis());
        assertFalse(CalendarWifiPrescan.scanWasRefused(mContext, System.currentTimeMillis()));
        CalendarWifiPrescan.recordScanResult(mContext, false, System.currentTimeMillis() - TimeUnit.MINUTES.toMillis(30));
        assertFalse(CalendarWifiPrescan.scanWasRefused(mContext, System.currentTimeMillis()));
        // Wi-Fi off says so, refused scan or not.
        CalendarWifiPrescan.recordScanResult(mContext, false, System.currentTimeMillis());
        CalendarWifiGate.notifySkipped(mContext, instance, CalendarWifi.Result.WIFI_OFF);
        entry = log().get(0);
        assertEquals(CalendarAlarmLog.SKIP_WIFI_OFF, entry.details);
    }

    // -----------------------------------------------------------------------------------------
    // 6) Delete event from the widget menu

    @Test
    public void widgetMenuDeletesTheRightOccurrenceOfARepeatingAllDayEvent() {
        mProfile.allDayMinutes = 8 * 60;
        mProfile.updateProfile(mCr);
        final Calendar utc = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        utc.setTimeInMillis(System.currentTimeMillis() + TimeUnit.DAYS.toMillis(2));
        utc.set(Calendar.HOUR_OF_DAY, 0);
        utc.set(Calendar.MINUTE, 0);
        utc.set(Calendar.SECOND, 0);
        utc.set(Calendar.MILLISECOND, 0);
        final long midnightUtc = utc.getTimeInMillis();
        CalendarAlarmSyncTest.RECURRING.add(1L);
        CalendarAlarmSyncTest.addAllDayEvent(1, CALENDAR_ID, midnightUtc, "Alarm: Holiday");
        CalendarAlarmSyncTest.addAllDayEvent(1, CALENDAR_ID, midnightUtc + TimeUnit.DAYS.toMillis(1), "Alarm: Holiday");
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent event = NextAlarmMenuActivity.loadTarget(mContext).event;
        // The app's begin is the time it rings, 08:00 local, not the calendar's midnight UTC.
        assertTrue(event.begin != midnightUtc);

        assertTrue(NextAlarmMenuActivity.deleteFromCalendar(mContext, event, true));
        assertEquals(1, CalendarAlarmSyncTest.CHANGES.size());
        final String change = CalendarAlarmSyncTest.CHANGES.get(0);
        assertTrue(change, change.contains(CalendarContract.Events.ORIGINAL_INSTANCE_TIME + "=" + midnightUtc));
        assertTrue(change, change.contains(CalendarContract.Events.ORIGINAL_ALL_DAY + "=1"));
        assertTrue(change, change.contains(CalendarContract.Events.STATUS + "=" + CalendarContract.Events.STATUS_CANCELED));
    }

    @Test
    public void widgetMenuCancelsAChangedOccurrenceInsteadOfDeletingIt() {
        CalendarAlarmSyncTest.addEvent(99, CALENDAR_ID, minuteIn(120), "Alarm: Moved once");
        CalendarAlarmSyncTest.CHANGED_OCCURRENCES.add(99L);
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent event = NextAlarmMenuActivity.loadTarget(mContext).event;
        assertFalse(NextAlarmMenuActivity.isRecurring(mCr, event.eventId));

        assertTrue(NextAlarmMenuActivity.deleteFromCalendar(mContext, event, false));
        // Deleting it would bring the occurrence back at its old time.
        assertEquals(1, CalendarAlarmSyncTest.CHANGES.size());
        final String change = CalendarAlarmSyncTest.CHANGES.get(0);
        assertTrue(change, change.startsWith(CalendarContract.Events.CONTENT_URI + "/99 "));
        assertTrue(change, change.contains(CalendarContract.Events.STATUS + "=" + CalendarContract.Events.STATUS_CANCELED));
    }

    // -----------------------------------------------------------------------------------------
    // 7) Alarm dismissed while a calendar check runs

    @Test
    public void checkDoesNotBringBackAnAlarmDismissedWhileItRan() {
        CalendarAlarmSyncTest.addEvent(1, CALENDAR_ID, minuteIn(120), "Alarm: Race");
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent event = row();
        final ContentValues before = event.createContentValues();
        final long oldAlarmId = event.alarmId;

        // Meanwhile the user dismisses it: the row in the table is used up.
        final CalendarAlarmEvent stored = row();
        stored.alarmId = CalendarAlarmEvent.ALARM_CONSUMED;
        stored.save(mCr);

        // The check's copy changed something else (the title) and is written back.
        event.title = "Alarm: Race (renamed)";
        CalendarAlarmSync.keepConsumedFromDatabase(mCr, event, before);
        assertEquals(CalendarAlarmEvent.ALARM_CONSUMED, event.alarmId);

        // A new alarm id set by the check itself wins.
        final CalendarAlarmEvent changed = row();
        changed.alarmId = oldAlarmId + 100;
        CalendarAlarmSync.keepConsumedFromDatabase(mCr, changed, before);
        assertEquals(oldAlarmId + 100, changed.alarmId);
    }

    // -----------------------------------------------------------------------------------------
    // 8) Kept ringing after a snooze press, then registered again

    @Test
    public void keptRingingEndSurvivesARegistration() {
        mProfile.snoozeDuration = CalendarProfile.SNOOZE_DISABLED;
        mProfile.updateProfile(mCr);
        CalendarAlarmSyncTest.addEvent(1, CALENDAR_ID, minuteIn(120), "Alarm: Keep");
        CalendarAlarmSync.syncAll(mContext);
        final long instanceId = instanceOf(row().alarmId).mId;
        AlarmStateManager.setFiredState(mContext, AlarmInstance.getInstance(mCr, instanceId));
        final long normalEnd = AlarmInstance.getInstance(mCr, instanceId).getTimeout(mContext).getTimeInMillis();
        AlarmStateManager.setSnoozeState(mContext, AlarmInstance.getInstance(mCr, instanceId), true);
        // Snoozing off: the press lets it ring 5 minutes longer.
        final long keptEnd = normalEnd + TimeUnit.MINUTES.toMillis(CalendarProfile.DEFAULT_SNOOZE_MINUTES);
        assertTrue(scheduledNear(keptEnd));

        // A change of time or language registers every alarm again.
        AlarmStateManager.registerInstance(mContext, AlarmInstance.getInstance(mCr, instanceId), false);
        assertTrue("fell back to the old end", scheduledNear(keptEnd));
        assertEquals(AlarmInstance.FIRED_STATE, AlarmInstance.getInstance(mCr, instanceId).mAlarmState);
    }

    // -----------------------------------------------------------------------------------------
    // 9) Extend on snooze keeps the history of a repeating event's occurrence together

    @Test
    public void logEntriesFollowAnOccurrenceThatGetsItsOwnEventId() {
        CalendarAlarmSyncTest.addEvent(1, CALENDAR_ID, minuteIn(120), "Alarm: Weekly");
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent event = row();
        final AlarmInstance instance = instanceOf(event.alarmId);
        AlarmStateManager.setFiredState(mContext, AlarmInstance.getInstance(mCr, instance.mId));
        assertEquals(event.eventKey, log().get(0).eventKey);

        final String newKey = CalendarAlarmEvent.buildKey(99, event.begin);
        CalendarAlarmLog.renameEventKey(mCr, mProfile.id, event.eventKey, newKey);
        for (CalendarAlarmLog.Entry entry : log()) {
            assertEquals(newKey, entry.eventKey);
        }
    }

    // -----------------------------------------------------------------------------------------
    // 10) Reset of the app

    @Test
    public void resetClearsTheLogSoNewProfilesStartEmpty() {
        CalendarAlarmSyncTest.addEvent(1, CALENDAR_ID, minuteIn(120), "Alarm: Old");
        CalendarAlarmSync.syncAll(mContext);
        AlarmStateManager.setFiredState(mContext, instanceOf(row().alarmId));
        assertFalse(log().isEmpty());

        CalendarAlarmSync.deleteAllProfiles(mContext);
        CalendarAlarmLog.clearAll(mContext);
        final CalendarProfile fresh = new CalendarProfile();
        fresh.name = "New";
        fresh.addProfile(mCr);
        assertTrue(CalendarAlarmLog.getEntries(mContext, fresh.id).isEmpty());
        assertTrue(CalendarAlarmLog.getEntries(mContext, CalendarProfile.INVALID_ID).isEmpty());
    }

    // -----------------------------------------------------------------------------------------
    // 11) Overdue interval check

    @Test
    public void overdueIntervalCheckRunsSoon() {
        final SharedPreferences prefs = DeskClockApplication.getDefaultSharedPreferences(mContext);
        // Planned two hours ago, and Android forgot it (a restart).
        prefs.edit().putLong(CalendarAlarmWakeReceiver.KEY_NEXT_CHECK,
            System.currentTimeMillis() - TimeUnit.HOURS.toMillis(2)).commit();
        final long now = System.currentTimeMillis();
        CalendarAlarmWakeReceiver.schedule(mContext);
        final long next = prefs.getLong(CalendarAlarmWakeReceiver.KEY_NEXT_CHECK, 0);
        assertTrue("pushed back a whole interval", next - now <= TimeUnit.MINUTES.toMillis(2));
        assertTrue(next > now);
    }

    // -----------------------------------------------------------------------------------------
    // 12) Calendar change during a check started by a change

    @Test
    public void changeDuringACheckRunsTheCheckAgain() {
        CalendarAlarmSyncTest.addEvent(1, CALENDAR_ID, minuteIn(120), "Alarm: Changing");
        CalendarAlarmSyncTest.CHANGES_DURING_QUERY = 1;
        CalendarAlarmWorker.syncWhileWatching(mContext, CalendarAlarmLog.TRIGGER_CHANGE, true);
        assertEquals(2, CalendarAlarmSyncTest.INSTANCE_QUERIES);

        // Without a change, one check; and never more than the limit.
        CalendarAlarmSyncTest.INSTANCE_QUERIES = 0;
        CalendarAlarmWorker.syncWhileWatching(mContext, CalendarAlarmLog.TRIGGER_CHANGE, true);
        assertEquals(1, CalendarAlarmSyncTest.INSTANCE_QUERIES);
        CalendarAlarmSyncTest.INSTANCE_QUERIES = 0;
        CalendarAlarmSyncTest.CHANGES_DURING_QUERY = 10;
        CalendarAlarmWorker.syncWhileWatching(mContext, CalendarAlarmLog.TRIGGER_CHANGE, true);
        assertEquals(1 + CalendarAlarmWorker.MAX_REPEATS, CalendarAlarmSyncTest.INSTANCE_QUERIES);
    }

    // -----------------------------------------------------------------------------------------
    // 13) Custom sounds in the backup

    @Test(timeout = 120000)
    public void customSoundsComeBackOnANewPhone() throws Exception {
        final SharedPreferences prefs = DeskClockApplication.getDefaultSharedPreferences(mContext);
        final File soundDir = Utils.getSafeStorageContext(mContext).getFilesDir();
        final File sound = new File(soundDir, "Wake_up_1234");
        try (FileOutputStream out = new FileOutputStream(sound)) {
            out.write("not really audio".getBytes(StandardCharsets.UTF_8));
        }
        final Uri oldUri = Uri.fromFile(sound);
        CustomRingtoneDAO.addRestoredRingtone(prefs, oldUri, "Wake up");
        prefs.edit().putString(com.best.deskclock.settings.PreferencesKeys.KEY_DEFAULT_ALARM_RINGTONE,
            oldUri.toString()).commit();
        mProfile.ringtone = oldUri;
        mProfile.updateProfile(mCr);

        final ByteArrayOutputStream backup = new ByteArrayOutputStream();
        BackupAndRestoreUtils.writeFullBackup(mContext, prefs, backup);

        // A new phone: no custom sounds, no files.
        for (CustomRingtone ringtone : CustomRingtoneDAO.getCustomRingtonesForBackup(prefs)) {
            prefs.edit().remove(CustomRingtoneDAO.RINGTONE_URI + ringtone.getId())
                .remove(CustomRingtoneDAO.RINGTONE_TITLE + ringtone.getId()).commit();
        }
        prefs.edit().remove(CustomRingtoneDAO.RINGTONE_IDS).remove(CustomRingtoneDAO.NEXT_RINGTONE_ID).commit();
        assertTrue(sound.delete());

        restoreLikeTheSettingsScreen(prefs, backup.toByteArray());

        final List<CustomRingtone> ringtones = CustomRingtoneDAO.getCustomRingtonesForBackup(prefs);
        assertEquals(1, ringtones.size());
        assertEquals("Wake up", ringtones.get(0).getTitle());
        final Uri newUri = ringtones.get(0).getUri();
        assertEquals("not really audio", new String(java.nio.file.Files.readAllBytes(
            new File(newUri.getPath()).toPath()), StandardCharsets.UTF_8));
        assertEquals(newUri.toString(),
            prefs.getString(com.best.deskclock.settings.PreferencesKeys.KEY_DEFAULT_ALARM_RINGTONE, null));
        final CalendarProfile restored = CalendarProfile.getProfiles(mCr).get(0);
        assertEquals(newUri, restored.ringtone);
        // The copy from the archive is cleaned up.
        assertFalse(new File(mContext.getFilesDir(), BackupAndRestoreUtils.RINGTONES_ZIP_DIR).exists());
    }

    /** Like SettingsActivity: files go to the app's folder, the settings to readJson. */
    private void restoreLikeTheSettingsScreen(SharedPreferences prefs, byte[] zipBytes) throws Exception {
        try (java.util.zip.ZipInputStream zip = new java.util.zip.ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            java.util.zip.ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.getName().equals(BackupAndRestoreUtils.BACKUP_JSON_FILE_NAME)) {
                    BackupAndRestoreUtils.readJson(mContext, prefs, zip);
                } else {
                    final File out = new File(mContext.getFilesDir(), entry.getName());
                    //noinspection ResultOfMethodCallIgnored
                    out.getParentFile().mkdirs();
                    try (FileOutputStream fos = new FileOutputStream(out)) {
                        final byte[] buffer = new byte[4096];
                        int length;
                        while ((length = zip.read(buffer)) > 0) {
                            fos.write(buffer, 0, length);
                        }
                    }
                }
                zip.closeEntry();
            }
        }
    }

    // -----------------------------------------------------------------------------------------
    // Clean up

    @Test
    public void storedMomentsOfRemovedAlarmsAreForgotten() {
        CalendarAlarmSyncTest.addEvent(1, CALENDAR_ID, minuteIn(120), "Alarm: Gone");
        CalendarAlarmSync.syncAll(mContext);
        final long instanceId = instanceOf(row().alarmId).mId;
        CalendarAlarmSyncTest.clearEvents();
        CalendarAlarmSync.syncAll(mContext);
        assertNull(AlarmInstance.getInstance(mCr, instanceId));
        assertTrue(com.best.deskclock.DeskClockApplication.getDeviceSharedPreferences(mContext, "calendar_alarm_times")
            .getAll().isEmpty());
    }
}
