// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.provider;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.database.Cursor;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * An update from the oldest supported database (version 15) should run every upgrade step and
 * end with the same tables and columns as a new installation; an older database is refused, and going back to an
 * older build keeps the tables.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class OldDatabaseUpgradeTest {

    private static final int OLDEST = 15;
    private static final int CURRENT = 60;

    private static ClockDatabaseHelper helper() {
        return new ClockDatabaseHelper(ApplicationProvider.getApplicationContext());
    }

    /** The tables of version 15, with one alarm. */
    private static SQLiteDatabase version15() {
        final SQLiteDatabase db = SQLiteDatabase.create(null);
        db.execSQL("CREATE TABLE " + ClockDatabaseHelper.ALARMS_TABLE_NAME + " ("
            + ClockContract.AlarmsColumns._ID + " INTEGER PRIMARY KEY, "
            + ClockContract.AlarmsColumns.HOUR + " INTEGER NOT NULL, "
            + ClockContract.AlarmsColumns.MINUTES + " INTEGER NOT NULL, "
            + ClockContract.AlarmsColumns.DAYS_OF_WEEK + " INTEGER NOT NULL, "
            + ClockContract.AlarmsColumns.ENABLED + " INTEGER NOT NULL, "
            + ClockContract.AlarmsColumns.VIBRATE + " INTEGER NOT NULL, "
            + ClockContract.AlarmsColumns.FLASH + " INTEGER NOT NULL DEFAULT 0, "
            + ClockContract.AlarmsColumns.LABEL + " TEXT NOT NULL, "
            + ClockContract.AlarmsColumns.RINGTONE + " TEXT, "
            + ClockContract.AlarmsColumns.DELETE_AFTER_USE + " INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE TABLE " + ClockDatabaseHelper.INSTANCES_TABLE_NAME + " ("
            + ClockContract.InstancesColumns._ID + " INTEGER PRIMARY KEY, "
            + ClockContract.InstancesColumns.ALARM_ID + " INTEGER)");
        db.execSQL("INSERT INTO " + ClockDatabaseHelper.ALARMS_TABLE_NAME
            + " VALUES (1, 6, 45, 31, 1, 1, 0, 'Stand-up', NULL, 0)");
        return db;
    }

    /** @return every table with its column names. */
    private static TreeMap<String, TreeSet<String>> schema(SQLiteDatabase db) {
        final TreeMap<String, TreeSet<String>> tables = new TreeMap<>();
        try (Cursor c = db.rawQuery("SELECT name FROM sqlite_master WHERE type = 'table'"
            + " AND name NOT LIKE 'sqlite_%' AND name != 'android_metadata'", null)) {
            while (c.moveToNext()) {
                tables.put(c.getString(0), new TreeSet<>());
            }
        }
        for (String table : tables.keySet()) {
            try (Cursor c = db.rawQuery("PRAGMA table_info(" + table + ")", null)) {
                while (c.moveToNext()) {
                    tables.get(table).add(c.getString(c.getColumnIndexOrThrow("name")));
                }
            }
        }
        return tables;
    }

    // Step 21 rebuilds the tables with the current columns; the later steps must not add them
    // again ("duplicate column name").
    @Test
    public void upgradeFromTheOldestVersionMatchesANewInstallation() {
        final SQLiteDatabase fresh = SQLiteDatabase.create(null);
        helper().onCreate(fresh);

        final SQLiteDatabase old = version15();
        helper().onUpgrade(old, OLDEST, CURRENT);

        assertEquals(schema(fresh), schema(old));
        fresh.close();
        old.close();
    }

    /** The columns that each step below 29 added to the alarms table. */
    private static final String[][] ADDED_ALARM_COLUMNS = {
        {"22", ClockContract.AlarmsColumns.MISSED_ALARM_REPEAT_LIMIT},
        {"23", ClockContract.AlarmsColumns.VIBRATION_PATTERN},
        {"24", ClockContract.AlarmsColumns.SYNC_BY_LABEL},
        {"25", ClockContract.AlarmsColumns.MANUAL_SORT_ORDER},
        {"26", ClockContract.AlarmsColumns.PAUSE_START_DATE, ClockContract.AlarmsColumns.PAUSE_END_DATE},
        {"27", ClockContract.AlarmsColumns.CREATED_AT, ClockContract.AlarmsColumns.UPDATED_AT,
            ClockContract.AlarmsColumns.STABLE_UUID, ClockContract.AlarmsColumns.RING_COUNT,
            ClockContract.AlarmsColumns.SNOOZE_EXTEND_ENABLED, ClockContract.AlarmsColumns.SNOOZE_EXTEND_MINUTES,
            ClockContract.AlarmsColumns.SNOOZE_EXTEND_MAX_MINUTES, ClockContract.AlarmsColumns.WIFI_RULE_ENABLED,
            ClockContract.AlarmsColumns.WIFI_SSID, ClockContract.AlarmsColumns.WIFI_CONDITION,
            ClockContract.AlarmsColumns.WIFI_ACTION},
        {"28", ClockContract.AlarmsColumns.REPEAT_INTERVAL_MINUTES, ClockContract.AlarmsColumns.REPEAT_MAX_COUNT,
            ClockContract.AlarmsColumns.INTERVAL_FIRE_COUNT},
    };

    /** The same for the instances table. */
    private static final String[][] ADDED_INSTANCE_COLUMNS = {
        {"22", ClockContract.InstancesColumns.MISSED_ALARM_REPEAT_COUNT,
            ClockContract.InstancesColumns.MISSED_ALARM_REPEAT_LIMIT},
        {"23", ClockContract.InstancesColumns.VIBRATION_PATTERN},
        {"24", ClockContract.InstancesColumns.SYNC_BY_LABEL},
        {"27", ClockContract.InstancesColumns.SNOOZE_COUNT},
    };

    /** The tables of version 21 to 28: today's without the columns that came later. */
    private static SQLiteDatabase version(int version) {
        final SQLiteDatabase fresh = SQLiteDatabase.create(null);
        helper().onCreate(fresh);
        final SQLiteDatabase db = SQLiteDatabase.create(null);
        createOlder(fresh, db, ClockDatabaseHelper.ALARMS_TABLE_NAME, ADDED_ALARM_COLUMNS, version);
        createOlder(fresh, db, ClockDatabaseHelper.INSTANCES_TABLE_NAME, ADDED_INSTANCE_COLUMNS, version);
        if (version >= 27) {
            db.execSQL("CREATE TABLE " + ClockDatabaseHelper.EVENT_LOG_TABLE_NAME + " ("
                + ClockContract.EventLogColumns._ID + " INTEGER PRIMARY KEY, "
                + ClockContract.EventLogColumns.TIMESTAMP + " INTEGER NOT NULL, "
                + ClockContract.EventLogColumns.EVENT_TYPE + " TEXT NOT NULL, "
                + ClockContract.EventLogColumns.ALARM_UUID + " TEXT, "
                + ClockContract.EventLogColumns.ALARM_LABEL + " TEXT, "
                + ClockContract.EventLogColumns.DETAILS + " TEXT)");
            db.execSQL("INSERT INTO " + ClockDatabaseHelper.EVENT_LOG_TABLE_NAME
                + " VALUES (1, 1000, 'STOPWATCH_STOPPED', NULL, 'Run', NULL)");
        }
        fresh.close();
        return db;
    }

    private static void createOlder(SQLiteDatabase fresh, SQLiteDatabase db, String table, String[][] added,
                                    int version) {
        final Set<String> later = new HashSet<>();
        for (String[] step : added) {
            if (Integer.parseInt(step[0]) > version) {
                later.addAll(Arrays.asList(step).subList(1, step.length));
            }
        }
        final StringBuilder create = new StringBuilder();
        try (Cursor c = fresh.rawQuery("PRAGMA table_info(" + table + ")", null)) {
            while (c.moveToNext()) {
                final String name = c.getString(c.getColumnIndexOrThrow("name"));
                if (later.remove(name)) {
                    continue;
                }
                create.append(create.length() == 0 ? "" : ", ").append(name).append(' ')
                    .append(c.getString(c.getColumnIndexOrThrow("type")))
                    .append(c.getInt(c.getColumnIndexOrThrow("pk")) == 1 ? " PRIMARY KEY" : "");
            }
        }
        assertTrue("no such columns: " + later, later.isEmpty());
        db.execSQL("CREATE TABLE " + table + " (" + create + ")");
    }

    /** Version 21 to 28 had no calendar alarms: the tables come, the old normal alarms go. */
    @Test
    public void upgradeFromEveryVersionFrom21To28MatchesANewInstallation() {
        final SQLiteDatabase fresh = SQLiteDatabase.create(null);
        helper().onCreate(fresh);
        for (int version = 21; version <= 28; version++) {
            final SQLiteDatabase old = version(version);
            old.execSQL("INSERT INTO " + ClockDatabaseHelper.ALARMS_TABLE_NAME + " ("
                + ClockContract.AlarmsColumns._ID + ", " + ClockContract.AlarmsColumns.AUTO_SILENCE_DURATION
                + ") VALUES (1, 10)");
            old.execSQL("INSERT INTO " + ClockDatabaseHelper.INSTANCES_TABLE_NAME + " ("
                + ClockContract.InstancesColumns._ID + ", " + ClockContract.InstancesColumns.ALARM_ID
                + ") VALUES (1, 1)");

            helper().onUpgrade(old, version, CURRENT);

            assertEquals("version " + version, schema(fresh), schema(old));
            assertEquals("version " + version, 0, count(old, ClockDatabaseHelper.ALARMS_TABLE_NAME));
            assertEquals("version " + version, 0, count(old, ClockDatabaseHelper.INSTANCES_TABLE_NAME));
            assertEquals("version " + version, version >= 27 ? 1 : 0,
                count(old, ClockDatabaseHelper.EVENT_LOG_TABLE_NAME));
            old.close();
        }
        fresh.close();
    }

    private static long count(SQLiteDatabase db, String table) {
        return DatabaseUtils.queryNumEntries(db, table);
    }

    @Test
    public void aDatabaseOlderThanSupportedIsRefused() {
        final SQLiteDatabase db = SQLiteDatabase.create(null);
        assertThrows(IllegalStateException.class, () -> helper().onUpgrade(db, OLDEST - 1, CURRENT));
        db.close();
    }

    @Test
    public void goingBackToAnOlderBuildKeepsTheData() {
        final SQLiteDatabase db = SQLiteDatabase.create(null);
        helper().onCreate(db);
        final TreeMap<String, TreeSet<String>> before = schema(db);
        helper().onDowngrade(db, CURRENT, CURRENT - 1);
        assertEquals(before, schema(db));
        db.close();
    }
}
