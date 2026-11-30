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
    public void hoursAndDaysAddUpFromNowToTheNextMinute() {
        final long now = at(2026, 12, 2, 10, 17) + 20_000; // Wednesday 10:17:20
        assertEquals(at(2026, 12, 2, 13, 18), CalendarProfilePause.endAfter(now, 0, 3));
        assertEquals(at(2026, 12, 4, 10, 18), CalendarProfilePause.endAfter(now, 2, 0));
        assertEquals(at(2026, 12, 3, 9, 18), CalendarProfilePause.endAfter(now, 0, 23));
        assertEquals(at(2026, 12, 8, 15, 18), CalendarProfilePause.endAfter(now, 6, 5));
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
    public void daysKeepTheTimeOfDayAcrossAClockChange() {
        // Zurich switches to summer time in the night to Sunday 29 March 2026.
        final long saturday = at(2026, 3, 28, 7, 0);
        assertEquals(at(2026, 3, 29, 7, 0), CalendarProfilePause.endAfter(saturday, 1, 0));
        assertEquals(at(2026, 3, 30, 0, 0), CalendarProfilePause.untilSunday(saturday));
    }

    @Test
    public void stepsStayInTheFuture() {
        final long now = at(2026, 12, 2, 10, 0);
        assertEquals(now + 3 * HOUR, CalendarProfilePause.step(now + 2 * HOUR, now, true, 1));
        assertEquals(now + HOUR, CalendarProfilePause.step(now + 2 * HOUR, now, true, -1));
        assertFalse(CalendarProfilePause.canStepDown(now + HOUR, now, true));
        assertTrue(CalendarProfilePause.canStepDown(now + 2 * DAY, now, false));
        assertEquals(now + DAY, CalendarProfilePause.step(now + 2 * DAY, now, false, -1));
        // Never more than a year, never in the past.
        assertEquals(now + CalendarProfilePause.MAX_PAUSE_MS, CalendarProfilePause.clampEnd(now + 400 * DAY, now));
        assertEquals(now + TimeUnit.MINUTES.toMillis(1), CalendarProfilePause.clampEnd(now - HOUR, now));
    }

    @Test
    public void chipEndsAndDurations() {
        final long now = at(2026, 12, 2, 10, 0);
        assertEquals(0, CalendarPauseSheet.endFor(now, 0, 0, false, 0));
        assertEquals(now + 3 * HOUR, CalendarPauseSheet.endFor(now, 0, 3, false, 0));
        assertEquals(at(2026, 12, 7, 0, 0), CalendarPauseSheet.endFor(now, 2, 3, true, 0));
        assertEquals(at(2026, 12, 5, 0, 0), CalendarPauseSheet.endFor(now, 0, 0, false, 1));
        // 5 work weeks from a Wednesday: this one and four more.
        assertEquals(at(2027, 1, 2, 0, 0), CalendarPauseSheet.endFor(now, 0, 0, false, 5));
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
    public void chipsAddUpAndConfirmPauses() throws Exception {
        try (ActivityController<androidx.appcompat.app.AppCompatActivity> controller =
                 Robolectric.buildActivity(androidx.appcompat.app.AppCompatActivity.class)) {
            controller.get().setTheme(R.style.Theme_DeskClock);
            controller.setup();
            final CalendarPauseSheet sheet = CalendarPauseSheet.show(controller.get(),
                controller.get().getSupportFragmentManager(), reload());
            final var b = sheet.getBinding();
            assertEquals(8, b.pauseHours.getChildCount());
            assertEquals(6, b.pauseDays.getChildCount());
            assertEquals(1, b.pauseWeeks.getChildCount());
            assertEquals(5, b.pauseWorkWeeks.getChildCount());
            assertEquals(0, sheet.getEnd());
            assertFalse("nothing chosen yet", b.pauseConfirm.isEnabled());

            // 1 h + 2 h = 3 h.
            long before = System.currentTimeMillis();
            chip(b.pauseHours, 0).performClick();
            chip(b.pauseHours, 1).performClick();
            assertEquals(CalendarProfilePause.endAfter(before, 0, 3), sheet.getEnd(), 60_000);
            assertTrue(b.pauseConfirm.isEnabled());

            // 3 + 8 + 7 + 5 = 23 h: the remaining chips would go past 23 h.
            chip(b.pauseHours, 7).performClick();
            chip(b.pauseHours, 6).performClick();
            chip(b.pauseHours, 4).performClick();
            assertEquals(CalendarProfilePause.endAfter(before, 0, 23), sheet.getEnd(), 60_000);
            for (int i = 0; i < 8; i++) {
                final Chip c = chip(b.pauseHours, i);
                assertEquals("hour chip " + (i + 1), c.isChecked(), c.isEnabled());
            }

            // Days add up as well, up to 6.
            chip(b.pauseDays, 0).performClick();
            chip(b.pauseDays, 1).performClick();
            chip(b.pauseDays, 2).performClick();
            assertFalse(chip(b.pauseDays, 3).isEnabled());
            assertEquals(CalendarProfilePause.endAfter(before, 6, 23), sheet.getEnd(), 60_000);

            // A week chip replaces them.
            chip(b.pauseWeeks, 0).performClick();
            for (int i = 0; i < 8; i++) {
                assertFalse(chip(b.pauseHours, i).isChecked());
                assertTrue(chip(b.pauseHours, i).isEnabled());
            }
            assertEquals(CalendarProfilePause.untilSunday(System.currentTimeMillis()), sheet.getEnd());
            // And hours replace the week chip.
            chip(b.pauseHours, 1).performClick();
            assertFalse(chip(b.pauseWeeks, 0).isChecked());

            // Work weeks add up to 5 and replace hours and days.
            chip(b.pauseWorkWeeks, 0).performClick();
            chip(b.pauseWorkWeeks, 2).performClick();
            assertFalse(chip(b.pauseHours, 1).isChecked());
            assertEquals(CalendarProfilePause.workWeeks(System.currentTimeMillis(), 4), sheet.getEnd());
            assertTrue(chip(b.pauseWorkWeeks, 0).isEnabled());
            assertFalse("4 + 2 > 5", chip(b.pauseWorkWeeks, 1).isEnabled());
            chip(b.pauseWeeks, 0).performClick();
            assertFalse(chip(b.pauseWorkWeeks, 0).isChecked());
            assertEquals(CalendarProfilePause.untilSunday(System.currentTimeMillis()), sheet.getEnd());
            chip(b.pauseHours, 1).performClick();

            // Plus: one hour more, the chips go.
            before = System.currentTimeMillis();
            b.pausePlus.performClick();
            assertEquals(CalendarProfilePause.endAfter(before, 0, 3), sheet.getEnd(), 60_000);
            assertFalse(chip(b.pauseHours, 1).isChecked());

            // Reset.
            b.pauseReset.performClick();
            assertEquals(0, sheet.getEnd());

            chip(b.pauseDays, 1).performClick();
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
