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
import android.provider.CalendarContract;
import android.view.View;

import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.provider.Alarm;
import com.best.deskclock.provider.CalendarProfile;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlarmManager;
import org.robolectric.shadows.ShadowLooper;

import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;
import java.util.concurrent.TimeUnit;

/** "Off until": switching a profile off until a set time and back on. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class CalendarProfilePauseTest {

    private static final long CALENDAR_ID = 7;
    private static final long HOUR = TimeUnit.HOURS.toMillis(1);
    private static final long DAY = TimeUnit.DAYS.toMillis(1);

    private Application mContext;
    private ContentResolver mCr;
    private CalendarProfile mProfile;
    private TimeZone mZone;

    @Before
    public void setUp() {
        mZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Zurich"));
        CalendarAlarmSyncTest.clearEvents();
        mContext = ApplicationProvider.getApplicationContext();
        mCr = mContext.getContentResolver();
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.READ_CALENDAR);
        Robolectric.setupContentProvider(CalendarAlarmSyncTest.FakeCalendarProvider.class, CalendarContract.AUTHORITY);
        mProfile = new CalendarProfile();
        mProfile.name = "Work";
        mProfile.calendarId = CALENDAR_ID;
        mProfile.calendarName = "Work";
        mProfile.accountName = "someone@example.com";
        mProfile.titleRegex = "^Alarm:";
        mProfile.addProfile(mCr);
    }

    @After
    public void tearDown() throws Exception {
        drain();
        TimeZone.setDefault(mZone);
    }

    private static void drain() throws Exception {
        for (int i = 0; i < 3; i++) {
            CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
            com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
            ShadowLooper.idleMainLooper();
        }
    }

    private static long at(int year, int month, int day, int hour, int minute) {
        final Calendar c = Calendar.getInstance();
        c.clear();
        c.set(year, month - 1, day, hour, minute);
        return c.getTimeInMillis();
    }

    private CalendarProfile reload() {
        return CalendarProfile.getProfile(mCr, mProfile.id);
    }

    private List<CalendarAlarmLog.Entry> log(String type) {
        final List<CalendarAlarmLog.Entry> entries = new java.util.ArrayList<>();
        for (CalendarAlarmLog.Entry entry : CalendarAlarmLog.getEntries(mContext, mProfile.id)) {
            if (type.equals(entry.type)) {
                entries.add(entry);
            }
        }
        return entries;
    }

    // Times

    @Test
    public void presetsEnd() {
        final long wednesday = at(2026, 12, 2, 10, 0);
        assertEquals(at(2026, 12, 2, 11, 0), CalendarProfilePause.hoursFromNow(wednesday, 1));
        assertEquals(at(2026, 12, 3, 0, 0), CalendarProfilePause.untilTomorrow(wednesday));
        assertEquals(at(2026, 12, 9, 10, 0), CalendarProfilePause.weeksFromNow(wednesday, 1));
        assertEquals(at(2026, 12, 16, 10, 0), CalendarProfilePause.weeksFromNow(wednesday, 2));
        assertEquals(at(2027, 1, 1, 0, 0), CalendarProfilePause.untilEndOfMonth(wednesday));
        assertEquals(at(2026, 3, 1, 0, 0), CalendarProfilePause.untilEndOfMonth(at(2026, 2, 28, 23, 0)));
        // Late in the evening: "Until tomorrow" is still the coming midnight.
        assertEquals(at(2026, 12, 3, 0, 0), CalendarProfilePause.untilTomorrow(at(2026, 12, 2, 23, 59)));
        // Same time of day across the clock change (29 March 2026 in Europe).
        assertEquals(at(2026, 4, 4, 7, 0), CalendarProfilePause.weeksFromNow(at(2026, 3, 28, 7, 0), 1));
        // The sheet: no preset means "Until tomorrow".
        assertEquals(at(2026, 12, 3, 0, 0), CalendarPauseSheet.presetEnd(wednesday, 0));
        assertEquals(at(2026, 12, 7, 0, 0), CalendarPauseSheet.presetEnd(wednesday, CalendarPauseSheet.PRESET_SUNDAY));
    }

    @Test
    public void untilSundayIncludesSunday() {
        // Wednesday, Saturday and Sunday: back on the coming Monday at 00:00.
        assertEquals(at(2026, 12, 7, 0, 0), CalendarProfilePause.untilSunday(at(2026, 12, 2, 10, 0)));
        assertEquals(at(2026, 12, 7, 0, 0), CalendarProfilePause.untilSunday(at(2026, 12, 5, 23, 0)));
        assertEquals(at(2026, 12, 7, 0, 0), CalendarProfilePause.untilSunday(at(2026, 12, 6, 8, 0)));
        // Monday: the whole week.
        assertEquals(at(2026, 12, 14, 0, 0), CalendarProfilePause.untilSunday(at(2026, 12, 7, 0, 30)));
    }

    @Test
    public void workWeeksEndOnFridayNight() {
        // Wednesday: rest of this work week, back on Saturday 00:00; 2 work weeks one week later.
        final long wednesday = at(2026, 12, 2, 10, 0);
        assertEquals(at(2026, 12, 5, 0, 0), CalendarProfilePause.workWeeks(wednesday, 1));
        assertEquals(at(2026, 12, 12, 0, 0), CalendarProfilePause.workWeeks(wednesday, 2));
        // Friday evening: still this week.
        assertEquals(at(2026, 12, 5, 0, 0), CalendarProfilePause.workWeeks(at(2026, 12, 4, 20, 0), 1));
        // Saturday and Sunday: the coming work week.
        assertEquals(at(2026, 12, 12, 0, 0), CalendarProfilePause.workWeeks(at(2026, 12, 5, 9, 0), 1));
        assertEquals(at(2026, 12, 12, 0, 0), CalendarProfilePause.workWeeks(at(2026, 12, 6, 9, 0), 1));
        assertEquals(at(2026, 12, 19, 0, 0), CalendarProfilePause.workWeeks(at(2026, 12, 6, 9, 0), 2));
    }

    @Test
    public void weeksEndAtMidnightAcrossAClockChange() {
        // Zurich switches to summer time in the night to Sunday 29 March 2026.
        final long saturday = at(2026, 3, 28, 7, 0);
        assertEquals(at(2026, 3, 30, 0, 0), CalendarProfilePause.untilSunday(saturday));
        assertEquals(at(2026, 4, 4, 0, 0), CalendarProfilePause.workWeeks(saturday, 1));
    }

    @Test
    public void endsStayInRange() {
        final long now = at(2026, 12, 2, 10, 0);
        assertEquals(now + CalendarProfilePause.MAX_PAUSE_MS, CalendarProfilePause.clampEnd(now + 400 * DAY, now));
        assertEquals(now + TimeUnit.MINUTES.toMillis(1), CalendarProfilePause.clampEnd(now - HOUR, now));
        // A time already past today means tomorrow.
        assertEquals(at(2026, 12, 3, 9, 30), CalendarPauseSheet.withTime(now, 9, 30, now));
        assertEquals(at(2026, 12, 2, 18, 15), CalendarPauseSheet.withTime(now, 18, 15, now));
        assertEquals(at(2026, 12, 9, 18, 15), CalendarPauseSheet.withTime(at(2026, 12, 9, 0, 0), 18, 15, now));
    }

    @Test
    public void chipEndsAndDurations() {
        final long now = at(2026, 12, 2, 10, 0);
        assertEquals(at(2026, 12, 7, 0, 0), CalendarPauseSheet.endFor(now, 0));
        assertEquals(at(2026, 12, 5, 0, 0), CalendarPauseSheet.endFor(now, 1));
        // 5 work weeks from a Wednesday: this one and four more.
        assertEquals(at(2027, 1, 2, 0, 0), CalendarPauseSheet.endFor(now, 5));
        assertEquals("1 day, 2 h", CalendarPauseSheet.formatDuration(mContext, DAY + 2 * HOUR));
        assertEquals("2 h, 30 min", CalendarPauseSheet.formatDuration(mContext, 150 * 60_000L));
        assertEquals("6 days, 14 h", CalendarPauseSheet.formatDuration(mContext, 6 * DAY + 14 * HOUR + 20 * 60_000L));
    }

    // Pausing and resuming

    @Test
    public void pauseSwitchesOffStoresTheEndAndPlansTheWakeUp() throws Exception {
        final long end = System.currentTimeMillis() + 3 * HOUR;
        CalendarProfilePause.pause(mContext, mProfile.id, end);
        drain();
        final CalendarProfile paused = reload();
        assertFalse(paused.enabled);
        assertTrue(paused.isPaused());
        assertEquals(CalendarProfilePause.clampEnd(end, System.currentTimeMillis()), paused.offUntil);
        final List<CalendarAlarmLog.Entry> entries = log(CalendarAlarmLog.PAUSED);
        assertEquals(1, entries.size());
        assertEquals(String.valueOf(paused.offUntil), entries.get(0).details);
        assertTrue(CalendarAlarmLog.describeOutcome(mContext, entries.get(0)).startsWith("Turned off until "));

        final ShadowAlarmManager alarms = Shadows.shadowOf(mContext.getSystemService(AlarmManager.class));
        boolean planned = false;
        for (ShadowAlarmManager.ScheduledAlarm alarm : alarms.getScheduledAlarms()) {
            if (alarm.getTriggerAtMs() == paused.offUntil) {
                planned = true;
            }
        }
        assertTrue("wakes up when the pause ends", planned);
    }

    @Test
    public void pausedProfileHasNoAlarmsAndGetsThemBackWhenThePauseEnds() throws Exception {
        CalendarAlarmSyncTest.addEvent(1, CALENDAR_ID, System.currentTimeMillis() + 2 * HOUR, "Alarm: during pause");
        CalendarAlarmSyncTest.addEvent(2, CALENDAR_ID, System.currentTimeMillis() + 2 * DAY, "Alarm: after pause");
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(2, Alarm.getAlarms(mCr, null).size());

        CalendarProfilePause.pause(mContext, mProfile.id, System.currentTimeMillis() + DAY);
        drain();
        assertTrue(Alarm.getAlarms(mCr, null).isEmpty());

        // The end has come (here: the stored end is moved into the past).
        final CalendarProfile paused = reload();
        paused.offUntil = System.currentTimeMillis() - 1000;
        paused.updateProfile(mCr);
        new CalendarProfilePause.ResumeReceiver().onReceive(mContext, new android.content.Intent());
        drain();

        final CalendarProfile resumed = reload();
        assertTrue(resumed.enabled);
        assertEquals(0, resumed.offUntil);
        assertFalse(resumed.isPaused());
        assertEquals(2, Alarm.getAlarms(mCr, null).size());
        final List<CalendarAlarmLog.Entry> entries = log(CalendarAlarmLog.RESUMED);
        assertEquals(1, entries.size());
        assertEquals(CalendarAlarmLog.RESUMED_AUTO, entries.get(0).details);
    }

    /**
     * An event added during the pause that started shortly before the pause ended is not an event
     * that "arrived late": it must not ring when the profile comes back on.
     */
    @Test
    public void eventsFromDuringThePauseDontRingLateWhenItEnds() throws Exception {
        // Checked while on: the profile remembers when.
        CalendarAlarmSync.syncAll(mContext);
        CalendarProfilePause.pause(mContext, mProfile.id, System.currentTimeMillis() + DAY);
        drain();
        // The last check while on was long ago (here: an hour).
        com.best.deskclock.DeskClockApplication.getDeviceSharedPreferences(mContext, "calendar_alarm_sync_state")
            .edit().putLong("p" + mProfile.id, System.currentTimeMillis() - HOUR).commit();
        // Added during the pause, started 5 minutes ago; no check ran since.
        CalendarAlarmSyncTest.addEvent(5, CALENDAR_ID, System.currentTimeMillis() - 5 * 60_000L, "Alarm: during pause");
        final CalendarProfile paused = reload();
        paused.offUntil = System.currentTimeMillis() - 1000;
        paused.updateProfile(mCr);
        new CalendarProfilePause.ResumeReceiver().onReceive(mContext, new android.content.Intent());
        drain();
        assertTrue(reload().enabled);
        assertTrue("no late alarm", Alarm.getAlarms(mCr, null).isEmpty());
        assertTrue("not logged as arrived late", log(CalendarAlarmLog.SKIPPED).isEmpty());
    }

    /**
     * Review 2026-11-30: the same after a plain switch off (no end). No calendar check runs while
     * every profile is off, so an event added meanwhile that started a few minutes ago rang right
     * away when the profile was switched on again.
     */
    @Test
    public void eventsFromWhileSwitchedOffDontRingLateWhenSwitchedOn() throws Exception {
        CalendarAlarmSync.syncAll(mContext);
        NextAlarmMenuActivity.setProfileEnabled(mContext, mProfile.id, false);
        drain();
        com.best.deskclock.DeskClockApplication.getDeviceSharedPreferences(mContext, "calendar_alarm_sync_state")
            .edit().putLong("p" + mProfile.id, System.currentTimeMillis() - HOUR).commit();
        CalendarAlarmSyncTest.addEvent(5, CALENDAR_ID, System.currentTimeMillis() - 5 * 60_000L, "Alarm: while off");
        NextAlarmMenuActivity.setProfileEnabled(mContext, mProfile.id, true);
        drain();
        assertTrue(reload().enabled);
        assertTrue("no late alarm", Alarm.getAlarms(mCr, null).isEmpty());
        // Not a pause: nothing about one in the log.
        assertTrue(log(CalendarAlarmLog.RESUMED).isEmpty());
    }

    /** An event that really arrives late, while the profile is on, still rings. */
    @Test
    public void anEventArrivingLateWhileOnStillRings() throws Exception {
        CalendarAlarmSync.syncAll(mContext);
        com.best.deskclock.DeskClockApplication.getDeviceSharedPreferences(mContext, "calendar_alarm_sync_state")
            .edit().putLong("p" + mProfile.id, System.currentTimeMillis() - HOUR).commit();
        CalendarAlarmSyncTest.addEvent(5, CALENDAR_ID, System.currentTimeMillis() - 5 * 60_000L, "Alarm: late");
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(1, Alarm.getAlarms(mCr, null).size());
    }

    /** A restored profile counts as checked at the restore: nothing rings as "arrived late". */
    @Test
    public void aRestoreDoesntRingEventsLate() throws Exception {
        CalendarAlarmSync.syncAll(mContext);
        final org.json.JSONArray backup = CalendarProfileRestore.exportProfiles(mCr);
        com.best.deskclock.DeskClockApplication.getDeviceSharedPreferences(mContext, "calendar_alarm_sync_state")
            .edit().putLong("p" + mProfile.id, System.currentTimeMillis() - HOUR).commit();
        CalendarAlarmSyncTest.addEvent(5, CALENDAR_ID, System.currentTimeMillis() - 5 * 60_000L, "Alarm: before restore");
        CalendarProfileRestore.replaceAll(mContext, backup);
        drain();
        assertTrue("no late alarm", Alarm.getAlarms(mCr, null).isEmpty());
    }

    @Test
    public void anyCalendarCheckEndsAPauseThatIsOver() {
        // For example the check after a restart, when the wake-up was lost.
        mProfile.enabled = false;
        mProfile.offUntil = System.currentTimeMillis() - HOUR;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext, CalendarAlarmLog.TRIGGER_BOOT);
        assertTrue(reload().enabled);
        assertEquals(1, log(CalendarAlarmLog.RESUMED).size());
    }

    @Test
    public void aPauseNotOverYetStaysAfterACheck() {
        mProfile.enabled = false;
        mProfile.offUntil = System.currentTimeMillis() + HOUR;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);
        assertTrue(reload().isPaused());
        assertTrue(log(CalendarAlarmLog.RESUMED).isEmpty());
    }

    @Test
    public void switchingOnByHandClearsTheDate() {
        mProfile.enabled = false;
        mProfile.offUntil = System.currentTimeMillis() + DAY;
        mProfile.updateProfile(mCr);
        NextAlarmMenuActivity.setProfileEnabled(mContext, mProfile.id, true);
        final CalendarProfile on = reload();
        assertTrue(on.enabled);
        assertEquals(0, on.offUntil);
        final List<CalendarAlarmLog.Entry> entries = log(CalendarAlarmLog.RESUMED);
        assertEquals(1, entries.size());
        assertEquals(CalendarAlarmLog.RESUMED_MANUAL, entries.get(0).details);
        // Switched off again by a tap: off without an end.
        NextAlarmMenuActivity.setProfileEnabled(mContext, mProfile.id, false);
        assertFalse(reload().enabled);
        assertFalse(reload().isPaused());
    }

    @Test
    public void anOnProfileNeverKeepsADate() {
        mProfile.enabled = true;
        mProfile.offUntil = System.currentTimeMillis() + DAY;
        mProfile.updateProfile(mCr);
        assertEquals(0, reload().offUntil);
    }

    @Test
    public void backupKeepsThePause() throws Exception {
        final long end = System.currentTimeMillis() + 2 * DAY;
        mProfile.enabled = false;
        mProfile.offUntil = end;
        mProfile.updateProfile(mCr);
        final org.json.JSONArray backup = CalendarProfileRestore.exportProfiles(mCr);
        assertEquals(end, backup.getJSONObject(0).getLong("off_until"));

        CalendarProfileRestore.replaceAll(mContext, backup);
        final List<CalendarProfile> restored = CalendarProfile.getProfiles(mCr);
        assertEquals(1, restored.size());
        assertFalse(restored.get(0).enabled);
        assertEquals(end, restored.get(0).offUntil);

        // A backup from before this version has no date: the profile is just on or off.
        backup.getJSONObject(0).remove("off_until");
        CalendarProfileRestore.replaceAll(mContext, backup);
        assertEquals(0, CalendarProfile.getProfiles(mCr).get(0).offUntil);
    }

    @Test
    public void restoringAPauseThatIsOverSwitchesTheProfileOn() throws Exception {
        mProfile.enabled = false;
        mProfile.offUntil = System.currentTimeMillis() + DAY;
        mProfile.updateProfile(mCr);
        final org.json.JSONArray backup = CalendarProfileRestore.exportProfiles(mCr);
        backup.getJSONObject(0).put("off_until", System.currentTimeMillis() - HOUR);
        CalendarProfileRestore.replaceAll(mContext, backup);
        final CalendarProfile restored = CalendarProfile.getProfiles(mCr).get(0);
        assertTrue(restored.enabled);
        assertEquals(0, restored.offUntil);
    }

    // The picker in the Calendar tab

    private static void layout(View view) {
        view.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 1080, 1920);
    }

    @Test
    public void longPressOnTheSwitchOpensThePickerNotCloneTest() throws Exception {
        try (ActivityController<androidx.appcompat.app.AppCompatActivity> controller =
                 Robolectric.buildActivity(androidx.appcompat.app.AppCompatActivity.class)) {
            controller.get().setTheme(R.style.Theme_DeskClock);
            controller.setup();
            final CalendarAlarmFragment fragment = new CalendarAlarmFragment();
            controller.get().getSupportFragmentManager().beginTransaction()
                .add(android.R.id.content, fragment).commitNow();
            drain();
            final RecyclerView list = fragment.requireView().findViewById(R.id.profiles_list);
            layout(list);
            final View row = list.getChildAt(0);
            final View toggle = row.findViewById(R.id.profile_switch);
            assertTrue(toggle.performLongClick());
            ShadowLooper.idleMainLooper();
            assertFalse("no Clone/Test bubbles", fragment.isShowingProfileActions());
            final CalendarPauseSheet sheet = fragment.getPauseSheet();
            assertNotNull("the picker is open", sheet);
            assertTrue("the long press doesn't switch the profile off", reload().enabled);

            // The row's own long press still opens Clone/Test.
            sheet.getDialog().dismiss();
            assertTrue(row.performLongClick());
            assertTrue(fragment.isShowingProfileActions());
            assertNull(fragment.getPauseSheet());
        }
    }

    private static Chip chip(ChipGroup group, int index) {
        return (Chip) group.getChildAt(index);
    }

    @Test
    public void workWeeksAddUpAndItCanAlwaysBeSaved() throws Exception {
        try (ActivityController<androidx.appcompat.app.AppCompatActivity> controller =
                 Robolectric.buildActivity(androidx.appcompat.app.AppCompatActivity.class)) {
            controller.get().setTheme(R.style.Theme_DeskClock);
            controller.setup();
            final CalendarPauseSheet sheet = CalendarPauseSheet.show(controller.get(),
                controller.get().getSupportFragmentManager(), reload());
            final var b = sheet.getBinding();
            assertEquals(3, b.pauseWeeks.getChildCount());
            assertEquals(3, b.pausePresetsMore.getChildCount());
            assertEquals(5, b.pauseWorkWeeks.getChildCount());
            final Chip tomorrow = chip(b.pauseWeeks, 1);
            final Chip sunday = chip(b.pauseWeeks, 2);
            // Opens with "Until tomorrow", ready to save (no alarm in the range needed).
            assertTrue(tomorrow.isChecked());
            assertEquals(CalendarProfilePause.untilTomorrow(System.currentTimeMillis()), sheet.getEnd());
            assertTrue(b.pauseConfirm.isEnabled());
            assertFalse(b.pauseReset.isEnabled());

            // Presets: one at a time.
            sunday.performClick();
            assertFalse(tomorrow.isChecked());
            assertEquals(CalendarProfilePause.untilSunday(System.currentTimeMillis()), sheet.getEnd());
            assertTrue(b.pauseReset.isEnabled());
            chip(b.pausePresetsMore, 2).performClick();
            assertFalse(sunday.isChecked());
            assertEquals(CalendarProfilePause.untilEndOfMonth(System.currentTimeMillis()), sheet.getEnd());
            chip(b.pauseWeeks, 0).performClick();
            assertTrue(Math.abs(sheet.getEnd() - System.currentTimeMillis() - 3_600_000L) < 120_000L);
            chip(b.pausePresetsMore, 1).performClick();
            assertFalse(chip(b.pauseWeeks, 0).isChecked());
            assertTrue(Math.abs(sheet.getEnd() - System.currentTimeMillis() - 14 * 86_400_000L) < 2 * 3_600_000L);
            // Unchecking the preset brings back "Until tomorrow".
            chip(b.pausePresetsMore, 1).performClick();
            assertTrue(tomorrow.isChecked());

            // Work weeks add up to 5 and replace the preset.
            chip(b.pauseWorkWeeks, 0).performClick();
            chip(b.pauseWorkWeeks, 2).performClick();
            assertFalse(tomorrow.isChecked());
            assertEquals(CalendarProfilePause.workWeeks(System.currentTimeMillis(), 4), sheet.getEnd());
            assertTrue(chip(b.pauseWorkWeeks, 0).isEnabled());
            assertFalse("4 + 2 > 5", chip(b.pauseWorkWeeks, 1).isEnabled());
            assertFalse("4 + 5 > 5", chip(b.pauseWorkWeeks, 4).isEnabled());
            assertTrue(b.pauseReset.isEnabled());

            // Unchecking the last work week brings back "Until tomorrow".
            chip(b.pauseWorkWeeks, 0).performClick();
            chip(b.pauseWorkWeeks, 2).performClick();
            assertTrue(tomorrow.isChecked());
            // A preset replaces the work weeks.
            chip(b.pauseWorkWeeks, 4).performClick();
            assertEquals(CalendarProfilePause.workWeeks(System.currentTimeMillis(), 5), sheet.getEnd());
            sunday.performClick();
            assertFalse(chip(b.pauseWorkWeeks, 4).isChecked());
            assertEquals(CalendarProfilePause.untilSunday(System.currentTimeMillis()), sheet.getEnd());

            // Reset goes back to "Until tomorrow".
            chip(b.pauseWorkWeeks, 1).performClick();
            b.pauseReset.performClick();
            assertTrue(tomorrow.isChecked());
            assertFalse(sunday.isChecked());
            assertFalse(chip(b.pauseWorkWeeks, 1).isChecked());

            // No alarm in the range (none at all here): saving works.
            chip(b.pauseWorkWeeks, 1).performClick();
            final long end = sheet.getEnd();
            b.pauseConfirm.performClick();
            drain();
            assertFalse(sheet.getDialog().isShowing());
            final CalendarProfile paused = reload();
            assertTrue(paused.isPaused());
            assertEquals(end, paused.offUntil);
        }
    }

    @Test
    public void aPausedProfileOpensWithItsEnd() throws Exception {
        mProfile.enabled = false;
        mProfile.offUntil = System.currentTimeMillis() + 5 * HOUR;
        mProfile.updateProfile(mCr);
        try (ActivityController<androidx.appcompat.app.AppCompatActivity> controller =
                 Robolectric.buildActivity(androidx.appcompat.app.AppCompatActivity.class)) {
            controller.get().setTheme(R.style.Theme_DeskClock);
            controller.setup();
            final CalendarPauseSheet sheet = CalendarPauseSheet.show(controller.get(),
                controller.get().getSupportFragmentManager(), reload());
            assertEquals(mProfile.offUntil, sheet.getEnd());
        }
    }
}
