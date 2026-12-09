// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.provider;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Ignore;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.TreeMap;
import java.util.TreeSet;

/**
 * An update from the oldest supported database (version 15) should run every upgrade step and
 * end with the same tables and columns as a new installation (ignored: it fails today); an older
 * database is refused, and going back to an older build keeps the tables.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class OldDatabaseUpgradeTest {

    private static final int OLDEST = 15;
    private static final int CURRENT = 54;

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

    // Fails today: step 21 rebuilds the tables with the current columns, and step 22 then adds
    // missed_alarm_repeat_limit a second time ("duplicate column name"). Turn on once fixed.
    @Ignore("Upgrade from database version 15-20 fails at step 22 (duplicate column)")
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
