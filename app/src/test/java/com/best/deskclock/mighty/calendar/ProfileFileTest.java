// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.ContentResolver;
import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.provider.CalendarProfile;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** A profile shared as a .json.mca file and imported again (#115). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class ProfileFileTest {

    private final Context mContext = ApplicationProvider.getApplicationContext();
    private final ContentResolver mCr = mContext.getContentResolver();

    @After
    public void waitForWork() throws Exception {
        CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
        com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
    }

    private CalendarProfile addProfile(String name) {
        final CalendarProfile profile = new CalendarProfile();
        profile.name = name;
        profile.titleRegex = "^Alarm:";
        profile.snoozeDuration = 7;
        profile.snoozeMinutes2 = 12;
        profile.snoozeMinutes3 = 25;
        profile.volumePercent = 60;
        profile.locationRegex = "Room 1";
        profile.wifiNetworks = "[{\"ssid\":\"Home Wi-Fi\"}]";
        profile.wifiCheck = true;
        return profile.addProfile(mCr);
    }

    @Test
    public void fileNamesAreSafe() {
        assertEquals("Work.json.mca", ProfileFile.fileName("Work"));
        assertEquals("Alarm_Dentist.json.mca", ProfileFile.fileName("Alarm: Dentist"));
        assertEquals("Time_Tracking.json.mca", ProfileFile.fileName("\uD83D\uDC30Time Tracking"));
        assertEquals("Fruehstueck_Buero_Strasse.json.mca", ProfileFile.fileName("Frühstück Büro Straße"));
        assertEquals("Cafe.json.mca", ProfileFile.fileName("Café"));
        assertEquals("a_b_c_d_e_f_g_h_i.json.mca", ProfileFile.fileName("a/b\\c:d*e?f\"g<h>i|"));
        assertEquals("hidden.json.mca", ProfileFile.fileName("..hidden."));
        assertEquals("profile.json.mca", ProfileFile.fileName("\uD83D\uDC30 ?"));
        assertEquals("profile.json.mca", ProfileFile.fileName(null));
        final String longName = ProfileFile.fileName("x".repeat(200));
        assertEquals(ProfileFile.MAX_FILE_NAME + ProfileFile.EXTENSION.length(), longName.length());
        assertTrue(longName.matches("[A-Za-z0-9._-]+"));
    }

    @Test
    public void exportedProfileImportsWithTheSameSettings() throws Exception {
        final CalendarProfile source = addProfile("Work");
        final String text = ProfileFile.toText(mContext, source);
        final JSONObject file = new JSONObject(text);
        assertEquals(ProfileFile.FORMAT, file.getString("format"));
        assertEquals(ProfileFile.VERSION, file.getInt("format_version"));
        final JSONObject json = file.getJSONObject("profile");
        assertFalse(json.has("id"));
        assertFalse(json.has(CalendarProfile.SORT_ORDER));
        assertFalse(json.has(CalendarProfile.DELETED_AT));
        assertFalse(json.has(CalendarProfile.OFF_UNTIL));

        final JSONObject parsed = ProfileFile.parse(text);
        final long id = ProfileFile.importProfile(mContext, parsed, "Work (2)", CalendarProfile.INVALID_ID);
        final CalendarProfile copy = CalendarProfile.getProfile(mCr, id);
        assertNotNull(copy);
        assertNotEquals(source.id, copy.id);
        assertEquals("Work (2)", copy.name);
        assertEquals("^Alarm:", copy.titleRegex);
        assertEquals(7, copy.snoozeDuration);
        assertEquals(12, copy.snoozeMinutes2);
        assertEquals(25, copy.snoozeMinutes3);
        assertEquals(60, copy.volumePercent);
        assertEquals("Room 1", copy.locationRegex);
        assertEquals(source.wifiNetworks, copy.wifiNetworks);
        assertTrue(copy.wifiCheck);
        // At the end of the list.
        assertEquals(id, CalendarProfile.getProfiles(mCr).get(1).id);
    }

    /** #122: without calendar permission the file's calendar number is not trusted. */
    @Test
    public void withoutCalendarPermissionTheImportAsksForTheCalendar() throws Exception {
        final CalendarProfile source = addProfile("Work");
        source.calendarId = 3;
        source.updateProfile(mCr);
        final JSONObject parsed = ProfileFile.parse(ProfileFile.toText(mContext, CalendarProfile.getProfile(mCr, source.id)));
        assertEquals(3, parsed.getLong(CalendarProfile.CALENDAR_ID));

        final long id = ProfileFile.importProfile(mContext, parsed, "Work (2)", CalendarProfile.INVALID_ID);
        assertTrue(CalendarProfile.getProfile(mCr, id).calendarId < 0);
    }

    @Test
    public void pausedProfileIsSharedAsOn() throws Exception {
        final CalendarProfile source = addProfile("Paused");
        source.enabled = false;
        source.offUntil = System.currentTimeMillis() + 3_600_000;
        source.updateProfile(mCr);
        final JSONObject parsed = ProfileFile.parse(
            ProfileFile.toText(mContext, CalendarProfile.getProfile(mCr, source.id)));
        assertEquals(1, parsed.getInt(CalendarProfile.ENABLED));
        assertFalse(parsed.has(CalendarProfile.OFF_UNTIL));
    }

    @Test
    public void overwriteKeepsIdAndPlace() throws Exception {
        final CalendarProfile first = addProfile("First");
        final CalendarProfile target = addProfile("Target");
        final JSONObject parsed = ProfileFile.parse(ProfileFile.toText(mContext, first));
        final long id = ProfileFile.importProfile(mContext, parsed, "Target", target.id);
        assertEquals(target.id, id);
        assertEquals(2, CalendarProfile.getProfiles(mCr).size());
        final CalendarProfile written = CalendarProfile.getProfile(mCr, target.id);
        assertEquals("Target", written.name);
        assertEquals(target.sortOrder, written.sortOrder);
        assertEquals(target.id, CalendarProfile.getProfiles(mCr).get(1).id);
    }

    @Test
    public void sameNameIsFoundAndFreeNameCounts() {
        addProfile("Work");
        addProfile("work (2)");
        assertNotNull(ProfileFile.findByName(mCr, " WORK "));
        assertNull(ProfileFile.findByName(mCr, "Home"));
        assertEquals("Work (3)", ProfileFile.freeName(mCr, "Work"));
    }

    /** On another phone the calendar is found by account and name; missing means none (-1). */
    @Test
    public void calendarIsFoundByAccountAndNameOrLeftEmpty() throws Exception {
        org.robolectric.Shadows.shadowOf((android.app.Application) mContext)
            .grantPermissions(android.Manifest.permission.READ_CALENDAR);
        org.robolectric.Robolectric.setupContentProvider(CalendarAlarmSyncTest.FakeCalendarProvider.class,
            android.provider.CalendarContract.AUTHORITY);
        CalendarAlarmSyncTest.clearEvents();
        CalendarAlarmSyncTest.CALENDARS.clear();
        CalendarAlarmSyncTest.CALENDARS.put(7L, "Work account");
        CalendarAlarmSyncTest.CALENDAR_NAMES.put(7L, "Work");
        try {
            final CalendarProfile source = addProfile("Shared");
            source.calendarId = 3;
            source.accountName = "Work account";
            source.calendarName = "Work";
            source.updateProfile(mCr);
            final JSONObject found = ProfileFile.parse(ProfileFile.toText(mContext, source));
            final long foundId = ProfileFile.importProfile(mContext, found, "Found", CalendarProfile.INVALID_ID);
            assertEquals(7, CalendarProfile.getProfile(mCr, foundId).calendarId);

            source.accountName = "Other account";
            source.updateProfile(mCr);
            final JSONObject missing = ProfileFile.parse(ProfileFile.toText(mContext, source));
            final long missingId = ProfileFile.importProfile(mContext, missing, "Missing", CalendarProfile.INVALID_ID);
            assertEquals(-1, CalendarProfile.getProfile(mCr, missingId).calendarId);
        } finally {
            CalendarAlarmSyncTest.CALENDARS.clear();
            CalendarAlarmSyncTest.clearEvents();
        }
    }

    /** Share profile shows only for a saved profile: not for a new one or a clone before saving. */
    @Test
    public void shareButtonOnlyForSavedProfiles() throws Exception {
        final CalendarProfile saved = addProfile("Saved");
        assertEquals(android.view.View.VISIBLE, shareButtonVisibility(
            CalendarProfileEditActivity.createIntent(mContext, saved.id)));
        assertEquals(android.view.View.GONE, shareButtonVisibility(
            CalendarProfileEditActivity.createIntent(mContext, CalendarProfile.INVALID_ID)));
        assertEquals(android.view.View.GONE, shareButtonVisibility(
            CalendarProfileEditActivity.createCloneIntent(mContext, saved.id)));
    }

    private static int shareButtonVisibility(android.content.Intent intent) throws Exception {
        try (org.robolectric.android.controller.ActivityController<CalendarProfileEditActivity> c =
                 org.robolectric.Robolectric.buildActivity(CalendarProfileEditActivity.class, intent)) {
            c.get().setTheme(R.style.Theme_DeskClock);
            c.setup();
            ProfileEditTestUtil.awaitLoaded();
            org.robolectric.shadows.ShadowLooper.idleMainLooper();
            return c.get().findViewById(R.id.share_button).getVisibility();
        }
    }

    @Test
    public void wrongFilesAreRefused() {
        assertRefused(null, R.string.profile_import_not_a_profile);
        assertRefused("hello", R.string.profile_import_not_a_profile);
        assertRefused("{\"name\":\"x\"}", R.string.profile_import_not_a_profile);
        assertRefused("{\"format\":\"" + ProfileFile.FORMAT + "\",\"format_version\":1,\"profile\":{\"name\":\" \"}}",
            R.string.profile_import_not_a_profile);
        assertRefused("{\"format\":\"" + ProfileFile.FORMAT + "\",\"format_version\":2,\"profile\":{\"name\":\"x\"}}",
            R.string.profile_import_newer);
        assertRefused("{\"format\":\"" + ProfileFile.FORMAT + "\",\"format_version\":1,\"profile\":{\"name\":\""
            + "x".repeat(ProfileFile.MAX_BYTES) + "\"}}", R.string.profile_import_not_a_profile);
    }

    private static void assertRefused(String text, int message) {
        try {
            ProfileFile.parse(text);
            fail("accepted: " + text);
        } catch (ProfileFile.InvalidFileException e) {
            assertEquals(message, e.message);
        }
    }

    /** #128: only brackets, small enough to be read, but far too deep for the JSON parser. */
    @Test
    public void deeplyNestedFilesAreRefused() {
        assertRefused("[".repeat(250_000), R.string.profile_import_not_a_profile);
        assertRefused("{\"a\":".repeat(40_000), R.string.profile_import_not_a_profile);
        // The parser also knows '...' as text, in which the check above doesn't see the ".
        assertRefused("['\"'," + "[".repeat(250_000), R.string.profile_import_not_a_profile);
    }

    @Test
    public void bracketsInTextsAreNoNesting() throws Exception {
        final CalendarProfile source = addProfile("[[[[[[[[[[[[[[[[[[[[[[[[[[ \"Work\" {{{");
        assertEquals(source.name, ProfileFile.nameOf(ProfileFile.parse(ProfileFile.toText(mContext, source))));
    }

    private CalendarProfile importWithNumbers(Object number) throws Exception {
        final JSONObject json = ProfileFile.parse(ProfileFile.toText(mContext, addProfile("Work")));
        for (String key : new String[]{CalendarProfile.SNOOZE_DURATION, CalendarProfile.SNOOZE_MINUTES_2,
            CalendarProfile.SNOOZE_MINUTES_3, CalendarProfile.AUTO_SILENCE_DURATION,
            CalendarProfile.MAX_SNOOZE_COUNT, CalendarProfile.ALL_DAY_MINUTES}) {
            final String name = CalendarProfileRestore.backupName(key);
            assertTrue(name, json.has(name));
            json.put(name, number);
        }
        final long id = ProfileFile.importProfile(mContext, json, "Copy " + number, CalendarProfile.INVALID_ID);
        return CalendarProfile.getProfile(mCr, id);
    }

    /** #140: numbers the editor doesn't accept are brought into its limits. */
    @Test
    public void impossibleNumbersAreCorrected() throws Exception {
        for (Object number : new Object[]{1_000_000, Integer.MAX_VALUE, 1L << 32, Long.MAX_VALUE}) {
            final CalendarProfile large = importWithNumbers(number);
            assertEquals(997, large.snoozeDuration);
            assertEquals(999, large.snoozeMinutes2);
            assertEquals(999, large.snoozeMinutes3);
            assertEquals(9999 * 60, large.autoSilenceDuration);
            assertEquals(99, large.maxSnoozeCount);
            assertEquals(23 * 60 + 59, large.allDayMinutes);
            assertEquals("997, 998, 999", java.util.Arrays.stream(large.getSnoozeChoices())
                .mapToObj(String::valueOf).collect(java.util.stream.Collectors.joining(", ")));
        }
        for (Object number : new Object[]{-1, -500, Long.MIN_VALUE}) {
            final CalendarProfile small = importWithNumbers(number);
            assertEquals(CalendarProfile.SNOOZE_DISABLED, small.snoozeDuration);
            assertEquals(1, small.snoozeMinutes2);
            assertEquals(1, small.snoozeMinutes3);
            assertEquals(CalendarProfile.RING_UNTIL_DISMISSED, small.autoSilenceDuration);
            assertEquals(0, small.maxSnoozeCount);
            assertEquals(CalendarProfile.ALL_DAY_IGNORED, small.allDayMinutes);
        }
        final CalendarProfile fine = importWithNumbers(75);
        assertEquals(75, fine.snoozeDuration);
        assertEquals(75, fine.autoSilenceDuration);
        assertEquals(75, fine.maxSnoozeCount);
        assertEquals(75, fine.allDayMinutes);
    }
}
