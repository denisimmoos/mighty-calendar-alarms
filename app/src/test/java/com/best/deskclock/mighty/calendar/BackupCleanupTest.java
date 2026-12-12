// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.ContentResolver;
import android.content.SharedPreferences;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.mighty.backup.PreferenceCleanup;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.utils.BackupAndRestoreUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Backups use clear, consistent names (version 0.9.18), and backups made before still restore
 * completely.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class BackupCleanupTest {

    @After
    public void waitForDiskWork() throws Exception {
        com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
    }

    /** A backup as version 0.9.17 wrote it, with made-up data. */
    private static JSONObject oldBackup(long now) throws Exception {
        final JSONObject profile = new JSONObject()
            .put("id", 5).put("_id", 5)
            .put("name", "Work").put("calendar_name", "Work").put("account_name", "someone@example.com")
            .put("calendar_id", 3).put("title_regex", "^Alarm:").put("enabled", 1)
            .put("snooze_duration", 7).put("snooze_minutes_2", 12).put("snooze_minutes_3", 25)
            .put("auto_silence_duration", 1500)
            .put("handled_events", new JSONArray());
        final JSONArray log = new JSONArray()
            .put(new JSONObject().put("time", now - 3000).put("type", "CAL_CHECK").put("title", "")
                .put("details", "manual;2;1;0;0").put("profile_id", -1).put("minutes", 0).put("slot", 0))
            .put(new JSONObject().put("time", now - 2000).put("type", "CAL_RANG").put("title", "Alarm: Meeting")
                .put("profile_id", 5).put("profile_name", "Work").put("event_key", "1@2")
                .put("minutes", 0).put("slot", 1))
            .put(new JSONObject().put("time", now - 1000).put("type", "CAL_RANG").put("title", "Gone")
                .put("profile_id", -1).put("profile_name", "Deleted (clone)").put("event_key", "3@4")
                .put("minutes", 0).put("slot", 1));
        return new JSONObject()
            .put("Header", new JSONObject().put("versionName", "0.9.17-beta").put("versionCode", 91730))
            .put("Boolean settings", new JSONObject()
                .put("key_calendar_alert_permission_notified", true)
                .put("last_created_alarm_vibrate", false)
                .put("key_display_clock_seconds", true)
                // Removed setting: vibration on snooze and dismiss is up to each profile.
                .put("key_enable_snoozed_or_dismissed_alarm_vibrations", true))
            .put("String settings", new JSONObject()
                .put("city_id_0", "C87").put("city_id_1", "C202").put("city_id_2", "C202")
                .put("last_created_alarm_alert", "content://settings/system/alarm_alert"))
            .put("Integer settings", new JSONObject()
                .put("number_of_cities", 2).put("last_created_alarm_snooze", 10)
                // Removed setting "Delay before vibration starts" (issue #28).
                .put("key_vibration_start_delay", 5)
                .put("key_calendar_sync_interval_minutes", 20))
            .put("Long settings", new JSONObject().put("key_calendar_alert_last_check", now))
            .put("Visible tabs", new JSONArray().put("calendar_alert").put("clock"))
            .put("Timers IDs", new JSONArray())
            .put("Calendar alert profiles", new JSONArray().put(profile))
            .put("Calendar alarm log", log);
    }

    @Test(timeout = 120000)
    public void oldBackupRestoresEverythingUnderTheNewNames() throws Exception {
        final Application context = ApplicationProvider.getApplicationContext();
        final SharedPreferences prefs = DeskClockApplication.getDefaultSharedPreferences(context);
        final ContentResolver cr = context.getContentResolver();
        final long now = System.currentTimeMillis();

        BackupAndRestoreUtils.readJson(context, prefs,
            new ByteArrayInputStream(oldBackup(now).toString().getBytes(StandardCharsets.UTF_8)));

        final List<CalendarProfile> profiles = CalendarProfile.getProfiles(cr);
        assertEquals(1, profiles.size());
        final CalendarProfile profile = profiles.get(0);
        assertEquals("Work", profile.name);
        assertEquals(7, profile.snoozeDuration);
        assertEquals(12, profile.snoozeMinutes2);
        assertEquals(25, profile.snoozeMinutes3);
        assertEquals(1500, profile.autoSilenceDuration);

        // Settings come back, leftovers don't.
        assertTrue(prefs.getBoolean("key_display_clock_seconds", false));
        assertEquals(20, prefs.getInt("key_calendar_sync_interval_minutes", 0));
        assertEquals("C87", prefs.getString("city_id_0", null));
        assertEquals("C202", prefs.getString("city_id_1", null));
        assertFalse(prefs.contains("city_id_2"));
        assertFalse(prefs.contains("key_vibration_start_delay"));
        assertFalse(prefs.contains("key_enable_snoozed_or_dismissed_alarm_vibrations"));
        for (String key : prefs.getAll().keySet()) {
            assertFalse(key, key.startsWith("last_created_alarm_"));
            assertFalse(key, key.contains("calendar_alert_"));
        }

        // The log, with the check readable again and the deleted profile's entry kept.
        // (The restore's own calendar check may add an entry.)
        final CalendarAlarmLog.Entry deleted = find(context, "Gone");
        assertEquals("Deleted (clone)", deleted.profileName);
        assertEquals(CalendarProfile.INVALID_ID, deleted.profileId);
        assertEquals(profile.id, find(context, "Alarm: Meeting").profileId);
        assertNotNull(findCheck(context, "manual;2;1;0;0"));
    }

    @Test(timeout = 120000)
    public void newBackupUsesTheNewNamesAndRestoresTheSame() throws Exception {
        final Application context = ApplicationProvider.getApplicationContext();
        final SharedPreferences prefs = DeskClockApplication.getDefaultSharedPreferences(context);
        final ContentResolver cr = context.getContentResolver();
        final long now = System.currentTimeMillis();
        BackupAndRestoreUtils.readJson(context, prefs,
            new ByteArrayInputStream(oldBackup(now).toString().getBytes(StandardCharsets.UTF_8)));
        // Leftovers that an old install still has.
        prefs.edit().putBoolean("last_created_alarm_flash", true).putString("city_id_5", "C1").commit();

        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        BackupAndRestoreUtils.settingsToJsonStream(context, prefs, prefs.getAll(), out);
        final String text = out.toString("UTF-8");
        final JSONObject backup = new JSONObject(text);

        assertFalse(backup.has("Calendar alert profiles"));
        final JSONObject profile = backup.getJSONArray("Calendar alarm profiles").getJSONObject(0);
        assertFalse(profile.has("_id"));
        assertFalse(profile.has("snooze_duration"));
        assertFalse(profile.has("auto_silence_duration"));
        assertEquals(7, profile.getInt("snooze_minutes_1"));
        assertEquals(1500, profile.getInt("max_ring_seconds"));
        assertFalse(text.contains("last_created_alarm_"));
        assertFalse(text.contains("city_id_5"));
        assertFalse(text.contains("calendar_alert_"));

        final JSONArray log = backup.getJSONArray("Calendar alarm log");
        JSONObject check = null;
        JSONObject deleted = null;
        for (int i = 0; i < log.length(); i++) {
            final JSONObject entry = log.getJSONObject(i);
            if (entry.has("check") && "manual".equals(entry.getJSONObject("check").optString("trigger"))) {
                check = entry;
            } else if ("Gone".equals(entry.optString("title"))) {
                deleted = entry;
            }
        }
        assertNotNull(check);
        assertNotNull(deleted);
        assertEquals("CAL_CHECK", check.getString("type"));
        assertFalse(check.has("details"));
        assertFalse(check.has("profile_id"));
        assertEquals("manual", check.getJSONObject("check").getString("trigger"));
        assertEquals(2, check.getJSONObject("check").getInt("added"));
        assertEquals(1, check.getJSONObject("check").getInt("changed"));
        assertTrue(deleted.getBoolean("profile_deleted"));
        assertFalse(deleted.has("profile_id"));

        // And it restores to the same.
        CalendarProfile.deleteProfile(cr, CalendarProfile.getProfiles(cr).get(0).id);
        BackupAndRestoreUtils.readJson(context, prefs, new ByteArrayInputStream(out.toByteArray()));
        final CalendarProfile restored = CalendarProfile.getProfiles(cr).get(0);
        assertEquals(7, restored.snoozeDuration);
        assertEquals(1500, restored.autoSilenceDuration);
        assertNotNull(findCheck(context, "manual;2;1;0;0"));
        assertEquals("Deleted (clone)", find(context, "Gone").profileName);
        assertEquals(CalendarProfile.INVALID_ID, find(context, "Gone").profileId);
        assertEquals(restored.id, find(context, "Alarm: Meeting").profileId);
    }

    @Test
    public void appStartRenamesOldKeysAndRemovesLeftovers() {
        final Application context = ApplicationProvider.getApplicationContext();
        final SharedPreferences prefs = DeskClockApplication.getDefaultSharedPreferences(context);
        prefs.edit().clear()
            .putLong("key_calendar_alert_last_check", 1234L)
            .putBoolean("key_calendar_alert_permission_notified", true)
            .putInt("last_created_alarm_volume", 5)
            .putInt("number_of_cities", 1)
            .putString("city_id_0", "C87")
            .putString("city_id_1", "C202")
            .commit();

        PreferenceCleanup.cleanUp(prefs);

        assertEquals(1234L, prefs.getLong(CalendarAlarmSync.KEY_LAST_CHECK, 0));
        assertEquals("key_calendar_alarm_last_check", CalendarAlarmSync.KEY_LAST_CHECK);
        assertTrue(prefs.getBoolean("key_calendar_alarm_permission_notified", false));
        assertFalse(prefs.contains("key_calendar_alert_last_check"));
        assertFalse(prefs.contains("key_calendar_alert_permission_notified"));
        assertFalse(prefs.contains("last_created_alarm_volume"));
        assertNotNull(prefs.getString("city_id_0", null));
        assertFalse(prefs.contains("city_id_1"));
    }

    private static CalendarAlarmLog.Entry find(Application context, String title) {
        for (CalendarAlarmLog.Entry entry : CalendarAlarmLog.getEntries(context, CalendarProfile.INVALID_ID)) {
            if (title.equals(entry.title)) {
                return entry;
            }
        }
        throw new AssertionError("No log entry " + title);
    }

    private static CalendarAlarmLog.Entry findCheck(Application context, String details) {
        for (CalendarAlarmLog.Entry entry : CalendarAlarmLog.getEntries(context, CalendarProfile.INVALID_ID)) {
            if (CalendarAlarmLog.isCheck(entry) && details.equals(entry.details)) {
                return entry;
            }
        }
        return null;
    }

    @Test
    public void checkDetailsSurviveTheirJsonForm() throws Exception {
        for (String details : new String[]{"manual;0;0;0;0", "interval;2;0;1;1", "other;21;0;0;0"}) {
            assertEquals(details, CalendarAlarmLog.checkFromJson(CalendarAlarmLog.checkToJson(details)));
        }
    }
}
