// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.fragment.app.Fragment;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceGroup;
import androidx.preference.PreferenceScreen;

import com.best.deskclock.R;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.List;

/**
 * The settings structure of v0.9.27-beta: "More settings" is gone, its rows live in Alarms,
 * Clock, Alarm log and Backup &amp; Restore, and the two calendar entries are one "Calendars".
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "en-rGB")
public class SettingsStructureTest {

    private ActivityController<SettingsActivity> mController;

    @After
    public void tearDown() throws Exception {
        settle();
        if (mController != null) {
            mController.pause().stop().destroy();
        }
    }

    private static void settle() throws Exception {
        for (int i = 0; i < 3; i++) {
            com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
            ShadowLooper.idleMainLooper();
        }
    }

    private SettingsActivity.SettingsFragment openMain() throws Exception {
        mController = Robolectric.buildActivity(SettingsActivity.class).setup();
        settle();
        for (Fragment f : mController.get().getSupportFragmentManager().getFragments()) {
            if (f instanceof SettingsActivity.SettingsFragment settings) {
                return settings;
            }
        }
        throw new AssertionError("No main settings screen");
    }

    private <T extends PreferenceFragmentCompat> T open(T fragment) throws Exception {
        if (mController == null) {
            openMain();
        }
        mController.get().getSupportFragmentManager().beginTransaction()
            .replace(R.id.content_frame, fragment).commitNow();
        settle();
        return fragment;
    }

    private static List<String> keys(PreferenceGroup group) {
        final List<String> keys = new ArrayList<>();
        for (int i = 0; i < group.getPreferenceCount(); i++) {
            final Preference pref = group.getPreference(i);
            if (pref instanceof PreferenceGroup child) {
                keys.addAll(keys(child));
            } else {
                keys.add(pref.getKey());
            }
        }
        return keys;
    }

    /** Permission warning first, then the entries sorted by their English title, no "More settings". */
    @Test
    public void mainMenuIsAlphabeticalWithoutMoreSettings() throws Exception {
        final PreferenceScreen screen = openMain().getPreferenceScreen();
        assertEquals("key_permission_message", screen.getPreference(0).getKey());
        final List<String> titles = new ArrayList<>();
        for (int i = 1; i < screen.getPreferenceCount(); i++) {
            titles.add(screen.getPreference(i).getTitle().toString());
        }
        assertEquals(List.of("Alarm log", "Alarms", "Backup & Restore", "Calendars", "Clock",
            "Deleted profiles", "Interface", "Morning agenda", "Permissions management", "Quiet time", "Stopwatch", "Timers", "Wi-Fi", "Widgets"), titles);
        assertNull(screen.findPreference("key_mighty_features"));
        assertNull(screen.findPreference("key_calendar_sync_settings"));
    }

    @Test
    public void calendarsHoldSyncDefaultCalendarAndFinishedSeries() throws Exception {
        final CalendarsSettingsFragment fragment = open(new CalendarsSettingsFragment());
        assertEquals(List.of("key_calendar_sync_interval_minutes", "key_default_calendar",
            "key_series_finished_days", "key_calendar_sync_battery_hint", "key_calendar_sync_when_hint",
            "key_calendars_series_info"), keys(fragment.getPreferenceScreen()));
    }

    @Test
    public void wifiHoldsTheSeenWindowAndItsExplanation() throws Exception {
        final WifiSettingsFragment fragment = open(new WifiSettingsFragment());
        assertEquals(List.of("key_wifi_seen_minutes", "key_wifi_seen_info"), keys(fragment.getPreferenceScreen()));
        assertEquals("30 minutes", fragment.findPreference("key_wifi_seen_minutes").getSummary().toString());
    }

    @Test
    public void backupAndRestoreHoldManualAndAutomaticBackup() throws Exception {
        final BackupRestoreFragment fragment = open(new BackupRestoreFragment());
        assertEquals(List.of("key_backup_to_file", "key_restore_from_file", "key_mighty_backup_folder",
            "key_mighty_backup_schedule_enabled", "key_mighty_backup_interval_hours", "key_mighty_backup_now"),
            keys(fragment.getPreferenceScreen()));
        assertEquals("Not set", fragment.findPreference("key_mighty_backup_folder").getSummary().toString());
        assertEquals("Every 24 hours",
            fragment.findPreference("key_mighty_backup_interval_hours").getSummary().toString());
    }

    /** Global mute moved from Alarms to its own submenu Quiet time, next to Global off. */
    @Test
    public void globalMuteAndOffAreInQuietTime() throws Exception {
        assertNull(open(new AlarmSettingsFragment()).findPreference("key_mighty_global_mute"));
        final QuietTimeSettingsFragment fragment = open(new QuietTimeSettingsFragment());
        assertEquals(List.of("key_mighty_global_mute", "key_global_off", "key_quiet_time_info"),
            keys(fragment.getPreferenceScreen()));
        assertEquals("Off. Long press for an end time",
            fragment.findPreference("key_mighty_global_mute").getSummary().toString());
    }

    /** Settings > Morning agenda: on by default at 07:00. */
    @Test
    public void morningAgendaIsOnAt7ByDefault() throws Exception {
        final MorningAgendaSettingsFragment fragment = open(new MorningAgendaSettingsFragment());
        assertEquals(List.of("key_morning_agenda_enabled", "key_morning_agenda_time", "key_morning_agenda_popup",
            "key_morning_agenda_popup_time", "key_morning_agenda_info"),
            keys(fragment.getPreferenceScreen()));
        assertTrue(((androidx.preference.SwitchPreferenceCompat) fragment.findPreference("key_morning_agenda_enabled")).isChecked());
        assertEquals("07:00", fragment.findPreference("key_morning_agenda_time").getSummary().toString());
        assertTrue(((androidx.preference.SwitchPreferenceCompat) fragment.findPreference("key_morning_agenda_popup")).isChecked());
        // The pop-up follows the agenda's time until it gets its own.
        assertEquals("07:00", fragment.findPreference("key_morning_agenda_popup_time").getSummary().toString());
    }

    @Test
    public void globeIsInClock() throws Exception {
        final ClockSettingsFragment fragment = open(new ClockSettingsFragment());
        final List<String> keys = keys(fragment.getPreferenceScreen());
        assertTrue(keys.contains("key_display_timezone_globe"));
        assertEquals(keys.indexOf("key_date_time") - 1, keys.indexOf("key_display_timezone_globe"));
    }

    @Test
    public void statisticsAreFirstInAlarmLog() throws Exception {
        final AlarmLogFragment fragment = open(new AlarmLogFragment());
        final Preference stats = fragment.findPreference("key_mighty_device_stats");
        assertNotNull(stats);
        assertEquals("key_mighty_device_stats", keys(fragment.getPreferenceScreen()).get(0));
        assertEquals("Rung 0 times, snoozed 0 times", stats.getSummary().toString());
        assertFalse(stats.isPersistent());
    }
}
