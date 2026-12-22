// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;

import androidx.preference.PreferenceManager;
import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;
import com.best.deskclock.mighty.backup.JsonBackupManager;
import com.best.deskclock.mighty.stats.DeviceStats;
import com.best.deskclock.utils.BackupAndRestoreUtils;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Every app setting must come back from the main backup. This fills in every
 * setting of every settings screen, plus settings of each type that no screen shows, makes a
 * backup, wipes the settings, restores, and checks that each one is back with its value. A new
 * setting that the backup leaves out makes this test fail.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class BackupCompletenessTest {

    /** Kept outside the settings on purpose: files saved in the ZIP, or the state of this phone. */
    private static final Set<String> NOT_RESTORED = new HashSet<>(Arrays.asList(
        "key_essential_permissions_granted",
        CalendarAlarmSync.KEY_LAST_CHECK,
        "key_calendar_alarm_permission_notified",
        CalendarAlarmStatus.KEY_CALENDAR_PERMISSION_ASKED,
        CalendarAlarmWakeReceiver.KEY_NEXT_CHECK, MorningAgenda.KEY_SHOWN_DAY,
        "key_location_permission_asked", "key_tasker_permission_asked", "key_contacts_permission_asked",
        AlarmSeriesActivity.KEY_LAST_CALENDAR));

    private static final int[] SCREENS = {
        R.xml.settings, R.xml.settings_about, R.xml.settings_alarm, R.xml.settings_alarm_display,
        R.xml.settings_alarm_log, R.xml.settings_backup_restore, R.xml.settings_calendars, R.xml.settings_wifi, R.xml.settings_quiet_time, R.xml.settings_morning_agenda,
        R.xml.settings_clock, R.xml.settings_deleted_profiles, R.xml.settings_task_lists,
        R.xml.settings_customize_analog_widget, R.xml.settings_customize_digital_widget,
        R.xml.settings_customize_next_alarm_widget, R.xml.settings_customize_vertical_widget,
        R.xml.settings_interface_customization, R.xml.settings_permissions_management,
        R.xml.settings_stopwatch, R.xml.settings_timer, R.xml.settings_timer_display,
        R.xml.settings_widgets};

    @Test(timeout = 180000)
    public void everySettingComesBackFromTheBackup() throws Exception {
        final Application context = ApplicationProvider.getApplicationContext();
        final SharedPreferences prefs = DeskClockApplication.getDefaultSharedPreferences(context);
        final Context storage = context.createDeviceProtectedStorageContext();
        for (int screen : SCREENS) {
            try {
                PreferenceManager.setDefaultValues(storage, screen, true);
            } catch (RuntimeException e) {
                // A screen with a preference that can't be built here; its keys are set below.
            }
        }
        // Values that differ from the defaults, of every type a setting can have, also lists.
        prefs.edit()
            .putBoolean("test_boolean", true)
            .putString("test_string", "text")
            .putInt("test_int", 42)
            .putLong("test_long", 1234567890123L)
            .putFloat("test_float", 0.75f)
            .putStringSet("test_set", new HashSet<>(Arrays.asList("a", "b")))
            // Settings that moved to another screen in v0.9.27-beta, with values that differ
            // from their defaults: Clock > globe, Calendars, Alarm log, Deleted profiles.
            .putBoolean("key_display_timezone_globe", false)
            .putInt(CalendarSyncInterval.KEY, 15)
            .putInt(FinishedSeries.KEY_DAYS, 7)
            .putInt(WifiSeenWindow.KEY, 45)
            .putLong(DefaultCalendar.KEY_ID, 12L)
            .putString(DefaultCalendar.KEY_ACCOUNT, "me@example.org")
            .putString(DefaultCalendar.KEY_NAME, "Family")
            .putString(DefaultCalendar.KEY_TYPE, "com.google")
            .putInt(CalendarAlarmLog.KEY_KEEP_DAYS, 90)
            .putBoolean(CalendarAlarmLog.KEY_LOG_ALL_CHECKS, true)
            .putInt(DeletedProfiles.KEY_KEEP, 20)
            // Settings > Morning agenda: off, at 06:15.
            .putBoolean(MorningAgenda.KEY_ENABLED, false)
            .putInt(MorningAgenda.KEY_MINUTES, 6 * 60 + 15)
            .putLong(MorningAgenda.KEY_OFF_UNTIL, 4_102_444_800_000L)
            // Settings > Widgets > Statistics when empty: off until 2100 (#113).
            .putBoolean(WidgetStats.KEY_ENABLED, true)
            .putLong(WidgetStats.KEY_OFF_UNTIL, 4_102_444_800_000L)
            // Settings > Task lists > Bring back (#114): off until a time, every 7 min, stop after 2 h.
            .putBoolean(com.best.deskclock.mighty.tasklist.TaskListBringBack.KEY_ENABLED, true)
            .putLong(com.best.deskclock.mighty.tasklist.TaskListBringBack.KEY_OFF_UNTIL, 4_102_444_800_000L)
            .putInt(com.best.deskclock.mighty.tasklist.TaskListBringBack.KEY_EVERY, 7)
            .putInt(com.best.deskclock.mighty.tasklist.TaskListBringBack.KEY_STOP, 120)
            .putInt(com.best.deskclock.mighty.tasklist.TaskListBringBack.KEY_SIGNAL,
                com.best.deskclock.mighty.tasklist.TaskListBringBack.SIGNAL_VIBRATE)
            // State of the old phone, not restored (#132).
            .putBoolean("key_location_permission_asked", true)
            .putBoolean("key_tasker_permission_asked", true)
            .putBoolean("key_contacts_permission_asked", true)
            .putLong(AlarmSeriesActivity.KEY_LAST_CALENDAR, 7L)
            // Two named stopwatches, the first one running.
            .putStringSet("stopwatches_list", new HashSet<>(Arrays.asList("1", "2")))
            .putString("sw_label_1", "Tea")
            .putString("sw_label_2", "Run")
            .putInt("sw_state_1", 1)
            .putLong("sw_start_time_1", 5000L)
            .putLong("sw_accum_time_1", 61000L)
            .commit();

        // Settings > Backup & Restore > Automatic backup and the statistics in Settings > Alarm
        // log are kept outside the main settings; they travel in the backup too.
        JsonBackupManager.setScheduleEnabled(context, true);
        JsonBackupManager.setIntervalHours(context, 12);
        DeviceStats.onAlarmFired(context);
        DeviceStats.onAlarmFired(context);
        DeviceStats.onAlarmFired(context);
        DeviceStats.onAlarmSnoozed(context);
        // Settings > Quiet time keeps Global mute and Global off outside the main settings too.
        final long muteEnd = System.currentTimeMillis() + 3_600_000L;
        com.best.deskclock.mighty.mute.GlobalMuteController.enableUntil(context, muteEnd,
            com.best.deskclock.mighty.mute.GlobalMuteController.Mode.SILENT);
        com.best.deskclock.mighty.mute.GlobalMuteController.offUntil(context,
            com.best.deskclock.mighty.mute.GlobalMuteController.FOREVER);

        final Map<String, Object> before = new HashMap<>(prefs.getAll());
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        BackupAndRestoreUtils.settingsToJsonStream(context, prefs, prefs.getAll(), out);

        prefs.edit().clear().commit();
        JsonBackupManager.setScheduleEnabled(context, false);
        JsonBackupManager.setIntervalHours(context, 24);
        DeviceStats.reset(context);
        com.best.deskclock.mighty.mute.GlobalMuteController.disable(context);
        com.best.deskclock.mighty.mute.GlobalMuteController.disableOff(context);
        final Set<Integer> failed =
            BackupAndRestoreUtils.readJson(context, prefs, new ByteArrayInputStream(out.toByteArray()));
        assertTrue("A good backup must not name failed parts: " + failed, failed.isEmpty());
        com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();

        final Map<String, ?> after = prefs.getAll();
        final List<String> missing = new java.util.ArrayList<>();
        for (Map.Entry<String, Object> entry : before.entrySet()) {
            final String key = entry.getKey();
            if (NOT_RESTORED.contains(key) || isStopwatchRunState(key)) {
                continue;
            }
            if ("key_visible_tabs".equals(key) && after.get(key) instanceof Set<?> tabs
                && tabs.containsAll((Set<?>) entry.getValue())) {
                // The Calendar tab is always added back; it can't be hidden.
                continue;
            }
            if (!entry.getValue().equals(after.get(key))) {
                missing.add(key + "=" + entry.getValue() + " came back as " + after.get(key));
            }
        }
        assertTrue("Settings not restored: " + missing, missing.isEmpty());
        for (String key : NOT_RESTORED) {
            assertTrue(key + " of the old phone was restored", !after.containsKey(key));
        }
        assertTrue(JsonBackupManager.isScheduleEnabled(context));
        assertEquals(12, JsonBackupManager.getIntervalHours(context));
        assertEquals(3, DeviceStats.getTotalRingCount(context));
        assertEquals(1, DeviceStats.getTotalSnoozeCount(context));
        assertEquals(muteEnd, com.best.deskclock.mighty.mute.GlobalMuteController.getEndTime(context));
        assertEquals(com.best.deskclock.mighty.mute.GlobalMuteController.Mode.SILENT,
            com.best.deskclock.mighty.mute.GlobalMuteController.getMode(context));
        assertEquals(com.best.deskclock.mighty.mute.GlobalMuteController.FOREVER,
            com.best.deskclock.mighty.mute.GlobalMuteController.getOffEndTime(context));

        // The running stopwatch comes back paused with its time, without this phone's start time.
        assertEquals(2, ((Integer) after.get("sw_state_1")).intValue());
        assertEquals(61000L, ((Long) after.get("sw_accum_time_1")).longValue());
        assertTrue(!after.containsKey("sw_start_time_1"));
        assertTrue(before.size() > 50);
    }

    /** A new settings screen must be added to {@link #SCREENS}, or its settings are not checked. */
    @Test
    public void everySettingsScreenIsChecked() throws Exception {
        final Set<Integer> checked = new HashSet<>();
        for (int screen : SCREENS) {
            checked.add(screen);
        }
        final List<String> unchecked = new java.util.ArrayList<>();
        for (java.lang.reflect.Field field : R.xml.class.getFields()) {
            final String name = field.getName();
            if (name.equals("settings") || name.startsWith("settings_")) {
                if (!checked.contains(field.getInt(null))) {
                    unchecked.add(name);
                }
            }
        }
        assertTrue("Settings screens missing in SCREENS: " + unchecked, unchecked.isEmpty());
    }

    private static boolean isStopwatchRunState(String key) {
        return key.startsWith("sw_state_") || key.startsWith("sw_start_time_") || key.startsWith("sw_wall_clock_time_");
    }
}
