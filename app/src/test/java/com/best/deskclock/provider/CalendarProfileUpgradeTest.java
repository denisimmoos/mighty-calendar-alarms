package com.best.deskclock.provider;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class CalendarProfileUpgradeTest {

    @Test
    public void upgradeFromVersion31AddsVibrateOnlyColumnTurnedOff() {
        final SQLiteDatabase db = SQLiteDatabase.create(null);
        db.execSQL("CREATE TABLE calendar_profiles (_id INTEGER PRIMARY KEY, flash INTEGER NOT NULL DEFAULT 0);");
        db.execSQL("INSERT INTO calendar_profiles (_id) VALUES (1);");
        new ClockDatabaseHelper(ApplicationProvider.getApplicationContext()).onUpgrade(db, 31, 35);
        try (Cursor c = db.rawQuery("SELECT vibrate_only FROM calendar_profiles", null)) {
            assertTrue(c.moveToFirst());
            assertEquals(0, c.getInt(0));
        }
        db.close();
    }

    @Test
    public void upgradeFromVersion30AddsFlashColumnTurnedOff() {
        final SQLiteDatabase db = SQLiteDatabase.create(null);
        db.execSQL("CREATE TABLE calendar_profiles (_id INTEGER PRIMARY KEY, lookahead_days INTEGER NOT NULL DEFAULT 7);");
        db.execSQL("INSERT INTO calendar_profiles (_id) VALUES (1);");
        new ClockDatabaseHelper(ApplicationProvider.getApplicationContext()).onUpgrade(db, 30, 35);
        try (Cursor c = db.rawQuery("SELECT flash, vibrate_only, vibration_strength, flash_only FROM calendar_profiles", null)) {
            assertTrue(c.moveToFirst());
            assertEquals(0, c.getInt(0));
            assertEquals(100, c.getInt(2));
            assertEquals(0, c.getInt(3));
        }
        db.close();
    }

    @Test
    public void upgradeFromVersion34AddsEventFilterColumnsAndCanRunTwice() {
        final SQLiteDatabase db = SQLiteDatabase.create(null);
        db.execSQL("CREATE TABLE calendar_profiles (_id INTEGER PRIMARY KEY, flash INTEGER NOT NULL DEFAULT 0);");
        db.execSQL("INSERT INTO calendar_profiles (_id) VALUES (1);");
        final ClockDatabaseHelper helper = new ClockDatabaseHelper(ApplicationProvider.getApplicationContext());
        helper.onUpgrade(db, 34, 35);
        // A half-finished earlier upgrade must not make the next one fail.
        helper.onUpgrade(db, 34, 35);
        try (Cursor c = db.rawQuery(
            "SELECT ignore_case, skip_declined, skip_tentative, all_day_minutes FROM calendar_profiles", null)) {
            assertTrue(c.moveToFirst());
            assertEquals(0, c.getInt(0));
            assertEquals(1, c.getInt(1));
            assertEquals(0, c.getInt(2));
            assertEquals(-1, c.getInt(3));
        }
        db.close();
    }

    @Test
    public void upgradeFromVersion35ShowsDetailsOnTheLockScreenAsBefore() {
        final SQLiteDatabase db = SQLiteDatabase.create(null);
        db.execSQL("CREATE TABLE calendar_profiles (_id INTEGER PRIMARY KEY, flash INTEGER NOT NULL DEFAULT 0);");
        db.execSQL("INSERT INTO calendar_profiles (_id) VALUES (1);");
        new ClockDatabaseHelper(ApplicationProvider.getApplicationContext()).onUpgrade(db, 35, 36);
        try (Cursor c = db.rawQuery("SELECT show_details_locked FROM calendar_profiles", null)) {
            assertTrue(c.moveToFirst());
            assertEquals(1, c.getInt(0));
        }
        db.close();
    }

    @Test
    public void upgradeFromVersion36AddsOffsetAndEscalationSwitchedOff() {
        final SQLiteDatabase db = SQLiteDatabase.create(null);
        db.execSQL("CREATE TABLE calendar_profiles (_id INTEGER PRIMARY KEY, flash INTEGER NOT NULL DEFAULT 0);");
        db.execSQL("INSERT INTO calendar_profiles (_id) VALUES (1);");
        final ClockDatabaseHelper helper = new ClockDatabaseHelper(ApplicationProvider.getApplicationContext());
        helper.onUpgrade(db, 36, 37);
        // Running it again must not fail.
        helper.onUpgrade(db, 36, 37);
        try (Cursor c = db.rawQuery("SELECT offset_enabled, offset_minutes, escalation FROM calendar_profiles", null)) {
            assertTrue(c.moveToFirst());
            assertEquals(0, c.getInt(0));
            assertEquals(10, c.getInt(1));
            assertEquals(0, c.getInt(2));
        }
        db.close();
    }

    @Test
    public void upgradeFromVersion37RingsAtTheStartAndAddsTheSecondAlarmColumn() {
        final SQLiteDatabase db = SQLiteDatabase.create(null);
        db.execSQL("CREATE TABLE calendar_profiles (_id INTEGER PRIMARY KEY, flash INTEGER NOT NULL DEFAULT 0);");
        db.execSQL("INSERT INTO calendar_profiles (_id) VALUES (1);");
        db.execSQL("CREATE TABLE calendar_alert_events (_id INTEGER PRIMARY KEY, alarm_id INTEGER NOT NULL DEFAULT -1);");
        db.execSQL("INSERT INTO calendar_alert_events (_id, alarm_id) VALUES (1, 5);");
        final ClockDatabaseHelper helper = new ClockDatabaseHelper(ApplicationProvider.getApplicationContext());
        helper.onUpgrade(db, 37, 38);
        helper.onUpgrade(db, 37, 38);
        try (Cursor c = db.rawQuery("SELECT ring_at_start FROM calendar_profiles", null)) {
            assertTrue(c.moveToFirst());
            assertEquals(1, c.getInt(0));
        }
        try (Cursor c = db.rawQuery("SELECT alarm_id, start_alarm_id FROM calendar_alert_events", null)) {
            assertTrue(c.moveToFirst());
            assertEquals(5, c.getInt(0));
            assertEquals(-1, c.getInt(1));
        }
        db.close();
    }

    @Test
    public void upgradeFromVersion38AddsTheWifiCheckSwitchedOff() {
        final SQLiteDatabase db = SQLiteDatabase.create(null);
        db.execSQL("CREATE TABLE calendar_profiles (_id INTEGER PRIMARY KEY, flash INTEGER NOT NULL DEFAULT 0);");
        db.execSQL("INSERT INTO calendar_profiles (_id) VALUES (1);");
        final ClockDatabaseHelper helper = new ClockDatabaseHelper(ApplicationProvider.getApplicationContext());
        helper.onUpgrade(db, 38, 39);
        helper.onUpgrade(db, 38, 39);
        try (Cursor c = db.rawQuery("SELECT wifi_check, wifi_networks, wifi_off_rings FROM calendar_profiles", null)) {
            assertTrue(c.moveToFirst());
            assertEquals(0, c.getInt(0));
            assertEquals("", c.getString(1));
            assertEquals(0, c.getInt(2));
        }
        db.close();
    }

    @Test
    public void upgradeFromVersion39AddsRingAtEndSwitchedOff() {
        final SQLiteDatabase db = SQLiteDatabase.create(null);
        db.execSQL("CREATE TABLE calendar_profiles (_id INTEGER PRIMARY KEY, flash INTEGER NOT NULL DEFAULT 0);");
        db.execSQL("INSERT INTO calendar_profiles (_id) VALUES (1);");
        db.execSQL("CREATE TABLE calendar_alert_events (_id INTEGER PRIMARY KEY, alarm_id INTEGER NOT NULL DEFAULT -1);");
        db.execSQL("INSERT INTO calendar_alert_events (_id) VALUES (1);");
        final ClockDatabaseHelper helper = new ClockDatabaseHelper(ApplicationProvider.getApplicationContext());
        helper.onUpgrade(db, 39, 40);
        helper.onUpgrade(db, 39, 40);
        try (Cursor c = db.rawQuery("SELECT ring_at_end, extend_on_snooze FROM calendar_profiles", null)) {
            assertTrue(c.moveToFirst());
            assertEquals(0, c.getInt(0));
            assertEquals(0, c.getInt(1));
        }
        try (Cursor c = db.rawQuery("SELECT start_alarm_id, event_end, end_alarm_id FROM calendar_alert_events", null)) {
            assertTrue(c.moveToFirst());
            assertEquals(-1, c.getInt(0));
            assertEquals(0, c.getLong(1));
            assertEquals(-1, c.getInt(2));
        }
        db.close();
    }

    @Test
    public void upgradeFromVersion50AddsRingBeforeTheEndSwitchedOff() {
        final SQLiteDatabase db = SQLiteDatabase.create(null);
        db.execSQL("CREATE TABLE calendar_profiles (_id INTEGER PRIMARY KEY, flash INTEGER NOT NULL DEFAULT 0);");
        db.execSQL("INSERT INTO calendar_profiles (_id) VALUES (1);");
        db.execSQL("CREATE TABLE calendar_alert_events (_id INTEGER PRIMARY KEY, alarm_id INTEGER NOT NULL DEFAULT -1);");
        db.execSQL("INSERT INTO calendar_alert_events (_id) VALUES (1);");
        final ClockDatabaseHelper helper = new ClockDatabaseHelper(ApplicationProvider.getApplicationContext());
        helper.onUpgrade(db, 50, 51);
        helper.onUpgrade(db, 50, 51);
        try (Cursor c = db.rawQuery("SELECT ring_before_end, end_offset_minutes FROM calendar_profiles", null)) {
            assertTrue(c.moveToFirst());
            assertEquals(0, c.getInt(0));
            assertEquals(3, c.getInt(1));
        }
        try (Cursor c = db.rawQuery("SELECT before_end_alarm_id FROM calendar_alert_events", null)) {
            assertTrue(c.moveToFirst());
            assertEquals(-1, c.getInt(0));
        }
        db.close();
    }

    @Test
    public void upgradeFromVersion51RingsAtTheStartWithoutAnOffset() {
        final SQLiteDatabase db = SQLiteDatabase.create(null);
        final ClockDatabaseHelper helper = new ClockDatabaseHelper(ApplicationProvider.getApplicationContext());
        helper.onCreate(db);
        db.execSQL("INSERT INTO calendar_profiles (_id, name, offset_enabled, ring_at_start) VALUES (1, 'a', 0, 0);");
        db.execSQL("INSERT INTO calendar_profiles (_id, name, offset_enabled, ring_at_start) VALUES (2, 'b', 1, 0);");
        helper.onUpgrade(db, 51, 52);
        try (Cursor c = db.rawQuery("SELECT ring_at_start FROM calendar_profiles ORDER BY _id", null)) {
            assertTrue(c.moveToFirst());
            assertEquals(1, c.getInt(0));
            assertTrue(c.moveToNext());
            assertEquals(0, c.getInt(0));
        }
        db.close();
    }

    /** A debug build created version 53 with silent_until only: 54 adds the Wi-Fi sound options. */
    @Test
    public void upgradeFromVersion53AddsTheWifiSoundOptions() {
        final SQLiteDatabase db = SQLiteDatabase.create(null);
        db.execSQL("CREATE TABLE calendar_profiles (_id INTEGER PRIMARY KEY, silent_until INTEGER NOT NULL DEFAULT -1);");
        db.execSQL("INSERT INTO calendar_profiles (_id) VALUES (1);");
        db.execSQL("CREATE TABLE calendar_alert_events (_id INTEGER PRIMARY KEY, alarm_id INTEGER NOT NULL DEFAULT -1);");
        final ClockDatabaseHelper helper = new ClockDatabaseHelper(ApplicationProvider.getApplicationContext());
        helper.onUpgrade(db, 53, 54);
        try (Cursor c = db.rawQuery("SELECT silent_until, vibrate_wifi, flash_wifi_networks FROM calendar_profiles", null)) {
            assertTrue(c.moveToFirst());
            // The silence set with the bell stays.
            assertEquals(-1, c.getLong(0));
            assertEquals(0, c.getInt(1));
            assertEquals("", c.getString(2));
        }
        db.close();
    }

    /** Version 55 adds "snoozing the start alarm moves the start", off; the other settings stay. */
    @Test
    public void upgradeFromVersion54AddsMoveStartOnSnoozeOff() {
        final SQLiteDatabase db = SQLiteDatabase.create(null);
        db.execSQL("CREATE TABLE calendar_profiles (_id INTEGER PRIMARY KEY, extend_on_snooze INTEGER NOT NULL DEFAULT 0);");
        db.execSQL("INSERT INTO calendar_profiles (_id, extend_on_snooze) VALUES (1, 1);");
        db.execSQL("CREATE TABLE calendar_alert_events (_id INTEGER PRIMARY KEY, alarm_id INTEGER NOT NULL DEFAULT -1);");
        final ClockDatabaseHelper helper = new ClockDatabaseHelper(ApplicationProvider.getApplicationContext());
        helper.onUpgrade(db, 54, 55);
        try (Cursor c = db.rawQuery("SELECT extend_on_snooze, move_start_on_snooze FROM calendar_profiles", null)) {
            assertTrue(c.moveToFirst());
            assertEquals(1, c.getInt(0));
            assertEquals(0, c.getInt(1));
        }
        db.close();
    }

    /** Version 56 adds the Tasker task (#77): everything off, no task, no alarm chosen; the other settings stay. */
    @Test
    public void upgradeFromVersion55AddsTheTaskerTaskOff() {
        final SQLiteDatabase db = SQLiteDatabase.create(null);
        db.execSQL("CREATE TABLE calendar_profiles (_id INTEGER PRIMARY KEY, move_start_on_snooze INTEGER NOT NULL DEFAULT 0);");
        db.execSQL("INSERT INTO calendar_profiles (_id, move_start_on_snooze) VALUES (1, 1);");
        db.execSQL("CREATE TABLE calendar_alert_events (_id INTEGER PRIMARY KEY, alarm_id INTEGER NOT NULL DEFAULT -1);");
        final ClockDatabaseHelper helper = new ClockDatabaseHelper(ApplicationProvider.getApplicationContext());
        helper.onUpgrade(db, 55, 56);
        try (Cursor c = db.rawQuery("SELECT move_start_on_snooze, tasker_enabled, tasker_task, tasker_when, "
            + "tasker_on_snooze, tasker_on_snooze_ring, tasker_off_until FROM calendar_profiles", null)) {
            assertTrue(c.moveToFirst());
            assertEquals(1, c.getInt(0));
            assertEquals(0, c.getInt(1));
            assertEquals("", c.getString(2));
            assertEquals(0, c.getInt(3));
            assertEquals(0, c.getInt(4));
            assertEquals(0, c.getInt(5));
            assertEquals(0, c.getLong(6));
        }
        db.close();
    }

    /** Version 57 adds the task list: off, no list, no alarm chosen; the Tasker settings stay. */
    @Test
    public void upgradeFromVersion56AddsTheTaskListOff() {
        final SQLiteDatabase db = SQLiteDatabase.create(null);
        db.execSQL("CREATE TABLE calendar_profiles (_id INTEGER PRIMARY KEY, tasker_enabled INTEGER NOT NULL DEFAULT 0);");
        db.execSQL("INSERT INTO calendar_profiles (_id, tasker_enabled) VALUES (1, 1);");
        db.execSQL("CREATE TABLE calendar_alert_events (_id INTEGER PRIMARY KEY, alarm_id INTEGER NOT NULL DEFAULT -1);");
        final ClockDatabaseHelper helper = new ClockDatabaseHelper(ApplicationProvider.getApplicationContext());
        helper.onUpgrade(db, 56, 57);
        try (Cursor c = db.rawQuery("SELECT tasker_enabled, task_list_enabled, task_list_id, task_list_when, "
            + "task_list_off_until FROM calendar_profiles", null)) {
            assertTrue(c.moveToFirst());
            assertEquals(1, c.getInt(0));
            assertEquals(0, c.getInt(1));
            assertEquals(0, c.getLong(2));
            assertEquals(0, c.getInt(3));
            assertEquals(0, c.getLong(4));
        }
        db.close();
    }

    /** Version 58: an alarm may have a task list of its own; existing alarms follow their profile. */
    @Test
    public void upgradeFromVersion57LetsAlarmsFollowTheProfilesTaskList() {
        final SQLiteDatabase db = SQLiteDatabase.create(null);
        db.execSQL("CREATE TABLE calendar_profiles (_id INTEGER PRIMARY KEY, task_list_enabled INTEGER NOT NULL DEFAULT 0);");
        db.execSQL("CREATE TABLE calendar_alert_events (_id INTEGER PRIMARY KEY, alarm_id INTEGER NOT NULL DEFAULT -1, "
            + "user_enabled INTEGER NOT NULL DEFAULT 1);");
        db.execSQL("INSERT INTO calendar_alert_events (_id, alarm_id, user_enabled) VALUES (1, 5, 0);");
        final ClockDatabaseHelper helper = new ClockDatabaseHelper(ApplicationProvider.getApplicationContext());
        helper.onUpgrade(db, 57, 58);
        try (Cursor c = db.rawQuery("SELECT alarm_id, user_enabled, task_list_id, task_list_when FROM calendar_alert_events", null)) {
            assertTrue(c.moveToFirst());
            assertEquals(5, c.getLong(0));
            assertEquals(0, c.getInt(1));
            assertEquals(0, c.getLong(2));
            assertEquals(0, c.getInt(3));
        }
        db.close();
    }

    /** #35, #36: versions 53 and 54 add silent_until (0: with sound) and the Wi-Fi sound options (off). */
    @Test
    public void upgradeFromVersion52AddsSilentUntil() {
        final SQLiteDatabase db = SQLiteDatabase.create(null);
        db.execSQL("CREATE TABLE calendar_profiles (_id INTEGER PRIMARY KEY, flash INTEGER NOT NULL DEFAULT 0);");
        db.execSQL("INSERT INTO calendar_profiles (_id) VALUES (1);");
        db.execSQL("CREATE TABLE calendar_alert_events (_id INTEGER PRIMARY KEY, alarm_id INTEGER NOT NULL DEFAULT -1);");
        final ClockDatabaseHelper helper = new ClockDatabaseHelper(ApplicationProvider.getApplicationContext());
        helper.onUpgrade(db, 52, 54);
        try (Cursor c = db.rawQuery("SELECT silent_until, vibrate_wifi, vibrate_wifi_networks, flash_wifi,"
            + " flash_wifi_networks FROM calendar_profiles", null)) {
            assertTrue(c.moveToFirst());
            assertEquals(0, c.getLong(0));
            // #35: vibrate / flash only near a Wi-Fi, off.
            assertEquals(0, c.getInt(1));
            assertEquals("", c.getString(2));
            assertEquals(0, c.getInt(3));
            assertEquals("", c.getString(4));
        }
        db.close();
    }

    @Test
    public void upgradeFromVersion41AddsSnoozeLengthsTenAndTwenty() {
        final SQLiteDatabase db = SQLiteDatabase.create(null);
        db.execSQL("CREATE TABLE calendar_profiles (_id INTEGER PRIMARY KEY, flash INTEGER NOT NULL DEFAULT 0);");
        db.execSQL("INSERT INTO calendar_profiles (_id) VALUES (1);");
        db.execSQL("CREATE TABLE calendar_alert_events (_id INTEGER PRIMARY KEY, alarm_id INTEGER NOT NULL DEFAULT -1);");
        final ClockDatabaseHelper helper = new ClockDatabaseHelper(ApplicationProvider.getApplicationContext());
        helper.onUpgrade(db, 41, 42);
        helper.onUpgrade(db, 41, 42);
        try (Cursor c = db.rawQuery("SELECT snooze_minutes_2, snooze_minutes_3 FROM calendar_profiles", null)) {
            assertTrue(c.moveToFirst());
            assertEquals(10, c.getInt(0));
            assertEquals(20, c.getInt(1));
        }
        db.close();
    }

    @Test
    public void upgradeFromVersion42RemovesNormalAlarmsAndTags() {
        final android.content.Context context = ApplicationProvider.getApplicationContext();
        final SQLiteDatabase db = SQLiteDatabase.create(null);
        final ClockDatabaseHelper helper = new ClockDatabaseHelper(context);
        helper.onCreate(db);
        db.execSQL("CREATE TABLE tags (_id INTEGER PRIMARY KEY, name TEXT);");
        db.execSQL("CREATE TABLE alarm_tags (alarm_id INTEGER, tag_id INTEGER);");
        // Alarm 1 is a normal alarm, 2 and 3 come from a calendar event (start and end).
        for (int id = 1; id <= 3; id++) {
            final Alarm alarm = new Alarm();
            alarm.id = id;
            db.insert("alarm_templates", null, alarm.createContentValues());
            final AlarmInstance instance = alarm.createInstanceAfter(java.util.Calendar.getInstance());
            db.insert("alarm_instances", null, instance.createContentValues());
        }
        db.execSQL("INSERT INTO calendar_profiles (_id, name) VALUES (1, 'P');");
        db.execSQL("INSERT INTO calendar_alert_events (_id, profile_id, event_key, alarm_id, start_alarm_id, end_alarm_id) "
            + "VALUES (1, 1, 'k', -1, 2, 3);");

        helper.onUpgrade(db, 42, 43);

        try (Cursor c = db.rawQuery("SELECT _id FROM alarm_templates ORDER BY _id", null)) {
            assertEquals(2, c.getCount());
            assertTrue(c.moveToFirst());
            assertEquals(2, c.getInt(0));
        }
        try (Cursor c = db.rawQuery("SELECT _id FROM alarm_instances WHERE alarm_id = 1", null)) {
            assertEquals(0, c.getCount());
        }
        try (Cursor c = db.rawQuery("SELECT name FROM sqlite_master WHERE name IN ('tags', 'alarm_tags')", null)) {
            assertEquals(0, c.getCount());
        }
        db.close();
    }

    /** A profile table as it looked before the columns added from version 30 on. */
    private static void createOldProfileTable(SQLiteDatabase db, String extraColumns) {
        db.execSQL("CREATE TABLE calendar_profiles (_id INTEGER PRIMARY KEY, name TEXT NOT NULL DEFAULT '', "
            + "enabled INTEGER NOT NULL DEFAULT 1, calendar_id INTEGER NOT NULL DEFAULT -1, "
            + "account_name TEXT NOT NULL DEFAULT '', calendar_name TEXT NOT NULL DEFAULT '', "
            + "title_regex TEXT NOT NULL DEFAULT '', ringtone TEXT, alarm_volume INTEGER NOT NULL DEFAULT 5, "
            + "vibrate INTEGER NOT NULL DEFAULT 1" + extraColumns + ");");
    }

    private static ClockDatabaseHelper helper() {
        return new ClockDatabaseHelper(ApplicationProvider.getApplicationContext());
    }

    private static int maxAlarmVolume() {
        final android.media.AudioManager am = ApplicationProvider.getApplicationContext()
            .getSystemService(android.media.AudioManager.class);
        return Math.max(1, am.getStreamMaxVolume(android.media.AudioManager.STREAM_ALARM));
    }

    @Test
    public void upgradeFromVersion43TurnsVolumeStepsIntoPercent() {
        final SQLiteDatabase db = SQLiteDatabase.create(null);
        createOldProfileTable(db, "");
        db.execSQL("INSERT INTO calendar_profiles (_id, alarm_volume) VALUES (1, 3);");
        helper().onUpgrade(db, 43, 44);
        try (Cursor c = db.rawQuery("SELECT volume_percent, alarm_volume FROM calendar_profiles", null)) {
            assertTrue(c.moveToFirst());
            assertEquals(CalendarProfile.volumePercentFromSteps(3, maxAlarmVolume()), c.getInt(0));
            assertEquals(3, c.getInt(1));
        }
        db.close();
    }

    @Test
    public void upgradeFromVersion44KeepsVolumePercentAsItIs() {
        final SQLiteDatabase db = SQLiteDatabase.create(null);
        createOldProfileTable(db, ", volume_percent INTEGER NOT NULL DEFAULT 100");
        db.execSQL("INSERT INTO calendar_profiles (_id, alarm_volume, volume_percent) VALUES (1, 1, 70);");
        helper().onUpgrade(db, 44, 45);
        try (Cursor c = db.rawQuery("SELECT volume_percent FROM calendar_profiles", null)) {
            assertTrue(c.moveToFirst());
            assertEquals(70, c.getInt(0));
        }
        db.close();
    }

    @Test
    public void upgradeFromVersion44AddsTheCalendarAlarmLogColumnsAndKeepsOldEntries() {
        final SQLiteDatabase db = SQLiteDatabase.create(null);
        createOldProfileTable(db, "");
        db.execSQL("CREATE TABLE event_log (_id INTEGER PRIMARY KEY, timestamp INTEGER NOT NULL, "
            + "event_type TEXT NOT NULL, alarm_uuid TEXT, alarm_label TEXT, details TEXT);");
        db.execSQL("INSERT INTO event_log (_id, timestamp, event_type, details) VALUES (1, 1000, 'ALARM_FIRED', 'd');");
        final ClockDatabaseHelper helper = helper();
        helper.onUpgrade(db, 44, 45);
        helper.onUpgrade(db, 44, 45);
        try (Cursor c = db.rawQuery("SELECT timestamp, event_type, details, profile_id, profile_name, event_key, "
            + "minutes, slot FROM event_log", null)) {
            assertTrue(c.moveToFirst());
            assertEquals(1000, c.getLong(0));
            assertEquals("ALARM_FIRED", c.getString(1));
            assertEquals("d", c.getString(2));
            assertEquals(-1, c.getInt(3));
            assertTrue(c.isNull(4));
            assertTrue(c.isNull(5));
            assertEquals(0, c.getInt(6));
            assertEquals(0, c.getInt(7));
        }
        db.close();
    }

    @Test
    public void upgradeFromVersion45AddsRingTimeAndSnoozeColumns() {
        final SQLiteDatabase db = SQLiteDatabase.create(null);
        createOldProfileTable(db, "");
        db.execSQL("CREATE TABLE event_log (_id INTEGER PRIMARY KEY, timestamp INTEGER NOT NULL, "
            + "event_type TEXT NOT NULL, alarm_uuid TEXT, alarm_label TEXT, details TEXT, "
            + "profile_id INTEGER NOT NULL DEFAULT -1, profile_name TEXT, event_key TEXT, "
            + "minutes INTEGER NOT NULL DEFAULT 0, slot INTEGER NOT NULL DEFAULT 0);");
        db.execSQL("INSERT INTO event_log (_id, timestamp, event_type, profile_id, profile_name, event_key, minutes, slot) "
            + "VALUES (1, 1000, 'CAL_SNOOZED', 4, 'P', 'k', 10, 2);");
        helper().onUpgrade(db, 45, 46);
        try (Cursor c = db.rawQuery("SELECT profile_id, profile_name, event_key, minutes, slot, rang_seconds, "
            + "snooze_count, snoozes, total_seconds FROM event_log", null)) {
            assertTrue(c.moveToFirst());
            assertEquals(4, c.getInt(0));
            assertEquals("P", c.getString(1));
            assertEquals("k", c.getString(2));
            assertEquals(10, c.getInt(3));
            assertEquals(2, c.getInt(4));
            assertEquals(0, c.getInt(5));
            assertEquals(0, c.getInt(6));
            assertTrue(c.isNull(7));
            assertEquals(0, c.getInt(8));
        }
        db.close();
    }

    @Test
    public void upgradeFromVersion46AddsSortOrderZero() {
        assertNewProfileColumn(46, "sort_order", 0);
    }

    @Test
    public void upgradeFromVersion47AddsOffUntilZero() {
        assertNewProfileColumn(47, "off_until", 0);
    }

    @Test
    public void upgradeFromVersion48AddsDeletedAtZero() {
        assertNewProfileColumn(48, "deleted_at", 0);
    }

    @Test
    public void upgradeFromVersion49AddsEmptyEventFiltersThatMatchAny() {
        final SQLiteDatabase db = SQLiteDatabase.create(null);
        createOldProfileTable(db, ", volume_percent INTEGER NOT NULL DEFAULT 100");
        db.execSQL("INSERT INTO calendar_profiles (_id, name, title_regex) VALUES (1, 'P', 'Alarm:');");
        final ClockDatabaseHelper helper = helper();
        helper.onUpgrade(db, 49, 50);
        helper.onUpgrade(db, 49, 50);
        try (Cursor c = db.rawQuery(
            "SELECT location_regex, description_regex, match_all, name, title_regex FROM calendar_profiles", null)) {
            assertTrue(c.moveToFirst());
            assertEquals("", c.getString(0));
            assertEquals("", c.getString(1));
            assertEquals(0, c.getInt(2));
            assertEquals("P", c.getString(3));
            assertEquals("Alarm:", c.getString(4));
        }
        db.close();
    }

    /** Upgrades one step and checks that the new profile column exists with its default. */
    private static void assertNewProfileColumn(int from, String column, int expected) {
        final SQLiteDatabase db = SQLiteDatabase.create(null);
        createOldProfileTable(db, ", volume_percent INTEGER NOT NULL DEFAULT 100");
        db.execSQL("INSERT INTO calendar_profiles (_id, name, volume_percent) VALUES (1, 'P', 60);");
        final ClockDatabaseHelper helper = helper();
        helper.onUpgrade(db, from, from + 1);
        // Running it again must not fail.
        helper.onUpgrade(db, from, from + 1);
        try (Cursor c = db.rawQuery("SELECT " + column + ", name, volume_percent FROM calendar_profiles", null)) {
            assertTrue(c.moveToFirst());
            assertEquals(expected, c.getInt(0));
            assertEquals("P", c.getString(1));
            assertEquals(60, c.getInt(2));
        }
        db.close();
    }

    /**
     * A database from version 29, the first with calendar profiles, upgraded through every
     * version to the current one. The alarm tables have not changed since version 28, so they
     * are created as they are now; the calendar and log tables are created as they were then.
     */
    @Test
    public void upgradeFromVersion29ThroughEveryVersionKeepsProfilesAlarmsAndLog() {
        final SQLiteDatabase db = SQLiteDatabase.create(null);
        final ClockDatabaseHelper helper = helper();
        helper.onCreate(db);
        db.execSQL("DROP TABLE calendar_profiles;");
        db.execSQL("DROP TABLE calendar_alert_events;");
        db.execSQL("DROP TABLE event_log;");
        createOldProfileTable(db, ", auto_silence_duration INTEGER NOT NULL DEFAULT -1, "
            + "snooze_duration INTEGER NOT NULL DEFAULT 5, max_snooze_count INTEGER NOT NULL DEFAULT 0");
        db.execSQL("CREATE TABLE calendar_alert_events (_id INTEGER PRIMARY KEY, profile_id INTEGER NOT NULL, "
            + "event_key TEXT NOT NULL, event_id INTEGER NOT NULL DEFAULT -1, title TEXT NOT NULL DEFAULT '', "
            + "begin INTEGER NOT NULL DEFAULT 0, user_enabled INTEGER NOT NULL DEFAULT 1, "
            + "alarm_id INTEGER NOT NULL DEFAULT -1, UNIQUE(profile_id, event_key));");
        db.execSQL("CREATE TABLE event_log (_id INTEGER PRIMARY KEY, timestamp INTEGER NOT NULL, "
            + "event_type TEXT NOT NULL, alarm_uuid TEXT, alarm_label TEXT, details TEXT);");

        db.execSQL("INSERT INTO calendar_profiles (_id, name, title_regex, calendar_id, alarm_volume, vibrate, "
            + "snooze_duration) VALUES (7, 'Work', 'Alarm:', 3, 2, 0, 15);");
        // Alarm 1 is a normal alarm, alarm 2 rings for a calendar event of profile 7.
        for (int id = 1; id <= 2; id++) {
            final Alarm alarm = new Alarm();
            alarm.id = id;
            alarm.enabled = true;
            db.insert("alarm_templates", null, alarm.createContentValues());
            db.insert("alarm_instances", null,
                alarm.createInstanceAfter(java.util.Calendar.getInstance()).createContentValues());
        }
        db.execSQL("INSERT INTO calendar_alert_events (_id, profile_id, event_key, title, begin, user_enabled, alarm_id) "
            + "VALUES (1, 7, 'e1', 'Alarm: train', 5000, 0, 2);");
        db.execSQL("INSERT INTO event_log (_id, timestamp, event_type, details) VALUES (1, 1000, 'ALARM_FIRED', 'd');");

        for (int version = 29; version < 50; version++) {
            helper.onUpgrade(db, version, version + 1);
        }

        try (Cursor c = db.rawQuery("SELECT name, title_regex, calendar_id, vibrate, snooze_duration, enabled, "
            + "volume_percent, sort_order, off_until, deleted_at, location_regex, match_all, ring_at_start, "
            + "lookahead_days FROM calendar_profiles WHERE _id = 7", null)) {
            assertTrue(c.moveToFirst());
            assertEquals("Work", c.getString(0));
            assertEquals("Alarm:", c.getString(1));
            assertEquals(3, c.getInt(2));
            assertEquals(0, c.getInt(3));
            assertEquals(15, c.getInt(4));
            assertEquals(1, c.getInt(5));
            assertEquals(CalendarProfile.volumePercentFromSteps(2, maxAlarmVolume()), c.getInt(6));
            assertEquals(0, c.getInt(7));
            assertEquals(0, c.getInt(8));
            assertEquals(0, c.getInt(9));
            assertEquals("", c.getString(10));
            assertEquals(0, c.getInt(11));
            assertEquals(1, c.getInt(12));
            assertEquals(7, c.getInt(13));
        }
        try (Cursor c = db.rawQuery("SELECT _id FROM alarm_templates", null)) {
            assertEquals(1, c.getCount());
            assertTrue(c.moveToFirst());
            assertEquals(2, c.getInt(0));
        }
        try (Cursor c = db.rawQuery("SELECT alarm_id FROM alarm_instances", null)) {
            assertEquals(1, c.getCount());
            assertTrue(c.moveToFirst());
            assertEquals(2, c.getInt(0));
        }
        try (Cursor c = db.rawQuery("SELECT title, begin, user_enabled, alarm_id, start_alarm_id, end_alarm_id, "
            + "event_end FROM calendar_alert_events", null)) {
            assertTrue(c.moveToFirst());
            assertEquals("Alarm: train", c.getString(0));
            assertEquals(5000, c.getLong(1));
            assertEquals(0, c.getInt(2));
            assertEquals(2, c.getInt(3));
            assertEquals(-1, c.getInt(4));
            assertEquals(-1, c.getInt(5));
            assertEquals(0, c.getLong(6));
        }
        try (Cursor c = db.rawQuery("SELECT event_type, details, profile_id, snooze_count FROM event_log", null)) {
            assertTrue(c.moveToFirst());
            assertEquals("ALARM_FIRED", c.getString(0));
            assertEquals("d", c.getString(1));
            assertEquals(-1, c.getInt(2));
            assertEquals(0, c.getInt(3));
        }
        db.close();
    }

    /** Version 59 adds the profile's vibration pattern: empty, so every profile keeps the app's pattern. */
    @Test
    public void upgradeFromVersion58KeepsTheAppsVibrationPattern() {
        final SQLiteDatabase db = SQLiteDatabase.create(null);
        db.execSQL("CREATE TABLE calendar_profiles (_id INTEGER PRIMARY KEY, vibrate INTEGER NOT NULL DEFAULT 1);");
        db.execSQL("INSERT INTO calendar_profiles (_id, vibrate) VALUES (1, 1);");
        db.execSQL("CREATE TABLE calendar_alert_events (_id INTEGER PRIMARY KEY, alarm_id INTEGER NOT NULL DEFAULT -1);");
        final ClockDatabaseHelper helper = new ClockDatabaseHelper(ApplicationProvider.getApplicationContext());
        helper.onUpgrade(db, 58, 59);
        try (Cursor c = db.rawQuery("SELECT vibrate, vibration_pattern FROM calendar_profiles", null)) {
            assertTrue(c.moveToFirst());
            assertEquals(1, c.getInt(0));
            assertEquals("", c.getString(1));
        }
        db.close();
    }

    /** Version 60 adds Focus (#112): off, alarms only, no "Off until", for every profile. */
    @Test
    public void upgradeFromVersion59LeavesFocusOff() {
        final SQLiteDatabase db = SQLiteDatabase.create(null);
        db.execSQL("CREATE TABLE calendar_profiles (_id INTEGER PRIMARY KEY, vibrate INTEGER NOT NULL DEFAULT 1);");
        db.execSQL("INSERT INTO calendar_profiles (_id, vibrate) VALUES (1, 0);");
        db.execSQL("CREATE TABLE calendar_alert_events (_id INTEGER PRIMARY KEY, alarm_id INTEGER NOT NULL DEFAULT -1);");
        final ClockDatabaseHelper helper = new ClockDatabaseHelper(ApplicationProvider.getApplicationContext());
        helper.onUpgrade(db, 59, 60);
        try (Cursor c = db.rawQuery("SELECT vibrate, focus_enabled, focus_filter, focus_off_until FROM calendar_profiles", null)) {
            assertTrue(c.moveToFirst());
            assertEquals(0, c.getInt(0));
            assertEquals(0, c.getInt(1));
            assertEquals(0, c.getInt(2));
            assertEquals(0, c.getLong(3));
        }
        db.close();
    }
}
