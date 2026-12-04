// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.Application;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.provider.CalendarContract;
import android.widget.ListView;

import androidx.appcompat.app.AlertDialog;
import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.settings.SettingsActivity;
import com.best.deskclock.utils.BackupAndRestoreUtils;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;

/** Settings > Default calendar: kept, found again after a restore, used by new profiles and the word board. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "en-rGB")
public class DefaultCalendarTest {

    private Application mContext;

    private static final DeviceCalendars.CalendarInfo FAMILY =
        new DeviceCalendars.CalendarInfo(2, "name@gmail.com", "com.google", "Family", 0, true);
    private static final DeviceCalendars.CalendarInfo HOLIDAYS =
        new DeviceCalendars.CalendarInfo(3, "name@gmail.com", "com.google", "Holidays in Switzerland", 0, false);
    private static final DeviceCalendars.CalendarInfo PERSONAL =
        new DeviceCalendars.CalendarInfo(6, "name@posteo.example", "bitfire.at.davdroid", "Personal", 0, true);

    @Before
    public void setUp() {
        mContext = ApplicationProvider.getApplicationContext();
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.READ_CALENDAR,
            Manifest.permission.WRITE_CALENDAR);
        Robolectric.setupContentProvider(AlarmSeriesScreenshotTest.Provider.class, CalendarContract.AUTHORITY);
    }

    @After
    public void drain() throws Exception {
        for (int i = 0; i < 3; i++) {
            com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
            ShadowLooper.idleMainLooper();
        }
    }

    private static void settle() throws Exception {
        for (int i = 0; i < 3; i++) {
            com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
            ShadowLooper.idleMainLooper();
        }
    }

    @Test
    public void noneByDefault() {
        assertFalse(DefaultCalendar.isSet(mContext));
        assertNull(DefaultCalendar.find(mContext, List.of(FAMILY, PERSONAL)));
        assertEquals("None: choose it for each new profile", DefaultCalendar.describe(mContext));
    }

    @Test
    public void setFindAndClear() {
        DefaultCalendar.set(mContext, FAMILY);
        assertTrue(DefaultCalendar.isSet(mContext));
        assertEquals(FAMILY, DefaultCalendar.find(mContext, List.of(HOLIDAYS, FAMILY, PERSONAL)));
        assertEquals("Family\nGoogle · name@gmail.com", DefaultCalendar.describe(mContext));
        // Gone from the phone: no default.
        assertNull(DefaultCalendar.find(mContext, List.of(PERSONAL)));
        DefaultCalendar.set(mContext, null);
        assertFalse(DefaultCalendar.isSet(mContext));
        assertNull(DefaultCalendar.find(mContext, List.of(FAMILY)));
    }

    /** Restored on another phone the calendar has another id: found by account and name. */
    @Test
    public void foundAgainByAccountAndName() {
        DefaultCalendar.set(mContext, FAMILY);
        final DeviceCalendars.CalendarInfo otherId =
            new DeviceCalendars.CalendarInfo(17, "name@gmail.com", "com.google", "Family", 0, true);
        // Id 2 is another calendar on the new phone: the name wins.
        final DeviceCalendars.CalendarInfo wrong =
            new DeviceCalendars.CalendarInfo(2, "other@gmail.com", "com.google", "Work", 0, true);
        assertEquals(otherId, DefaultCalendar.find(mContext, List.of(wrong, otherId)));
        // Renamed on this phone: the id of the same account still finds it.
        final DeviceCalendars.CalendarInfo renamed =
            new DeviceCalendars.CalendarInfo(2, "name@gmail.com", "com.google", "Family & friends", 0, true);
        assertEquals(renamed, DefaultCalendar.find(mContext, List.of(renamed)));
    }

    @Test
    public void comesBackFromTheBackup() throws Exception {
        DefaultCalendar.set(mContext, PERSONAL);
        final SharedPreferences prefs = DeskClockApplication.getDefaultSharedPreferences(mContext);
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        BackupAndRestoreUtils.settingsToJsonStream(mContext, prefs, prefs.getAll(), out);
        prefs.edit().clear().commit();
        assertFalse(DefaultCalendar.isSet(mContext));
        BackupAndRestoreUtils.readJson(mContext, prefs, new ByteArrayInputStream(out.toByteArray()));
        settle();
        assertEquals(PERSONAL, DefaultCalendar.find(mContext, List.of(FAMILY, PERSONAL)));
        assertEquals("Personal\nDAVx⁵ (CalDAV) · name@posteo.example", DefaultCalendar.describe(mContext));
    }

    @Test
    public void newProfileStartsWithIt() throws Exception {
        DefaultCalendar.set(mContext, PERSONAL);
        try (ActivityController<CalendarProfileEditActivity> c = Robolectric.buildActivity(
            CalendarProfileEditActivity.class,
            CalendarProfileEditActivity.createIntent(mContext, CalendarProfile.INVALID_ID)).setup()) {
            ProfileEditTestUtil.awaitLoaded();
            settle();
            final com.google.android.material.button.MaterialButton button =
                c.get().findViewById(R.id.calendar_button);
            assertEquals("Personal\nname@posteo.example", button.getText().toString());
        }
    }

    @Test
    public void existingAndClonedProfilesKeepTheirCalendar() throws Exception {
        DefaultCalendar.set(mContext, PERSONAL);
        final CalendarProfile work = new CalendarProfile();
        work.name = "Work";
        work.calendarId = 2;
        work.calendarName = "Family";
        work.accountName = "name@gmail.com";
        work.addProfile(mContext.getContentResolver());
        try (ActivityController<CalendarProfileEditActivity> c = Robolectric.buildActivity(
            CalendarProfileEditActivity.class, CalendarProfileEditActivity.createIntent(mContext, work.id)).setup()) {
            ProfileEditTestUtil.awaitLoaded();
            settle();
            assertEquals("Family\nname@gmail.com",
                ((android.widget.TextView) c.get().findViewById(R.id.calendar_button)).getText().toString());
        }
        try (ActivityController<CalendarProfileEditActivity> c = Robolectric.buildActivity(
            CalendarProfileEditActivity.class,
            CalendarProfileEditActivity.createCloneIntent(mContext, work.id)).setup()) {
            ProfileEditTestUtil.awaitLoaded();
            settle();
            assertEquals("Family\nname@gmail.com",
                ((android.widget.TextView) c.get().findViewById(R.id.calendar_button)).getText().toString());
        }
    }

    @Test
    public void newProfileWithoutDefaultAsksForACalendar() throws Exception {
        try (ActivityController<CalendarProfileEditActivity> c = Robolectric.buildActivity(
            CalendarProfileEditActivity.class,
            CalendarProfileEditActivity.createIntent(mContext, CalendarProfile.INVALID_ID)).setup()) {
            ProfileEditTestUtil.awaitLoaded();
            settle();
            assertEquals(mContext.getString(R.string.calendar_alarm_choose_calendar),
                ((android.widget.TextView) c.get().findViewById(R.id.calendar_button)).getText().toString());
        }
    }

    @Test
    public void wordBoardUsesItWhenItCanBeWrittenTo() throws Exception {
        DefaultCalendar.set(mContext, PERSONAL);
        try (ActivityController<AlarmSeriesActivity> c = Robolectric.buildActivity(AlarmSeriesActivity.class)) {
            final AlarmSeriesActivity activity = AlarmSeriesTest.startScreen(c);
            settle();
            assertTrue(activity.getBinding().seriesCalendar.getText().toString().startsWith("Personal\n"));
        }
        // A read-only default (holidays) cannot take events: the board uses another.
        DefaultCalendar.set(mContext, new DeviceCalendars.CalendarInfo(3, "name@gmail.com", "com.google",
            "Holidays in Switzerland", 0, false));
        try (ActivityController<AlarmSeriesActivity> c = Robolectric.buildActivity(AlarmSeriesActivity.class)) {
            final AlarmSeriesActivity activity = AlarmSeriesTest.startScreen(c);
            settle();
            assertFalse(activity.getBinding().seriesCalendar.getText().toString().startsWith("Holidays"));
        }
    }

    /** Main settings: "Calendars" between Backup & Restore and Clock, with what is set. */
    @Test
    public void mainSettingsEntry() throws Exception {
        DefaultCalendar.set(mContext, FAMILY);
        try (ActivityController<SettingsActivity> c = Robolectric.buildActivity(SettingsActivity.class).setup()) {
            settle();
            SettingsActivity.SettingsFragment fragment = null;
            for (androidx.fragment.app.Fragment f : c.get().getSupportFragmentManager().getFragments()) {
                if (f instanceof SettingsActivity.SettingsFragment settings) {
                    fragment = settings;
                }
            }
            assertNotNull(fragment);
            final androidx.preference.Preference pref = fragment.findPreference("key_calendars_settings");
            assertEquals("Calendars", pref.getTitle().toString());
            assertEquals("Sync every 1 h · default calendar: Family · finished series: 30 days", pref.getSummary().toString());
            final androidx.preference.PreferenceScreen screen = fragment.getPreferenceScreen();
            final java.util.List<String> keys = new java.util.ArrayList<>();
            for (int i = 0; i < screen.getPreferenceCount(); i++) {
                keys.add(screen.getPreference(i).getKey());
            }
            assertEquals(keys.indexOf("key_backup_restore_preferences") + 1, keys.indexOf("key_calendars_settings"));
            assertEquals(keys.indexOf("key_clock_settings") - 1, keys.indexOf("key_calendars_settings"));
        }
    }

    /** The submenu's default calendar row opens the grouped picker; a tap sets it, "None" clears it. */
    @Test
    public void settingsEntry() throws Exception {
        try (ActivityController<SettingsActivity> c = Robolectric.buildActivity(SettingsActivity.class).setup()) {
            settle();
            final com.best.deskclock.settings.CalendarsSettingsFragment fragment =
                new com.best.deskclock.settings.CalendarsSettingsFragment();
            c.get().getSupportFragmentManager().beginTransaction().replace(R.id.content_frame, fragment).commitNow();
            settle();
            final androidx.preference.Preference pref = fragment.findPreference("key_default_calendar");
            assertNotNull(pref);
            assertEquals("Default calendar", pref.getTitle().toString());
            assertEquals("None: choose it for each new profile", pref.getSummary().toString());
            assertNotNull(fragment.findPreference(FinishedSeries.KEY_DAYS));

            fragment.chooseDefaultCalendar();
            settle();
            AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
            assertTrue(dialog.isShowing());
            final ListView list = dialog.getListView();
            int family = -1;
            for (int i = 0; i < list.getAdapter().getCount(); i++) {
                final Object row = list.getAdapter().getItem(i);
                if (row.toString().contains("Family") && !row.toString().contains("header=true")) {
                    family = i;
                }
            }
            assertTrue(family >= 0);
            Shadows.shadowOf(list).performItemClick(family);
            settle();
            assertEquals("Family", DefaultCalendar.find(mContext, DeviceCalendars.getCalendars(mContext)).displayName);
            assertEquals("Family\nGoogle · name@gmail.com", pref.getSummary().toString());

            fragment.chooseDefaultCalendar();
            settle();
            dialog = (AlertDialog) ShadowDialog.getLatestDialog();
            assertEquals("None", dialog.getButton(DialogInterface.BUTTON_NEUTRAL).getText().toString());
            dialog.getButton(DialogInterface.BUTTON_NEUTRAL).performClick();
            settle();
            assertFalse(DefaultCalendar.isSet(mContext));
            assertEquals("None: choose it for each new profile", pref.getSummary().toString());
        }
    }

    @Test
    public void finishedSeriesDays() throws Exception {
        assertEquals(30, FinishedSeries.getDays(mContext));
        assertEquals("30 days", FinishedSeries.describe(mContext, 30));
        assertEquals("not shown", FinishedSeries.describe(mContext, 0));
        FinishedSeries.setDays(mContext, 500);
        assertEquals(365, FinishedSeries.getDays(mContext));
        FinishedSeries.setDays(mContext, 0);
        assertEquals(0, FinishedSeries.getDays(mContext));
        // In the backup.
        final SharedPreferences prefs = DeskClockApplication.getDefaultSharedPreferences(mContext);
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        BackupAndRestoreUtils.settingsToJsonStream(mContext, prefs, prefs.getAll(), out);
        prefs.edit().clear().commit();
        BackupAndRestoreUtils.readJson(mContext, prefs, new ByteArrayInputStream(out.toByteArray()));
        settle();
        assertEquals(0, FinishedSeries.getDays(mContext));
    }
}
