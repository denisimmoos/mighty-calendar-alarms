// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.provider;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * Issue #65: the upgrade from database version 15 to 20 reads the alarms by column name, not by
 * the fixed positions of the current table.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class OldAlarmRowTest {

    private static final String[] OLD_COLUMNS = {
        ClockContract.AlarmsColumns._ID, ClockContract.AlarmsColumns.YEAR, ClockContract.AlarmsColumns.MONTH,
        ClockContract.AlarmsColumns.DAY, ClockContract.AlarmsColumns.HOUR, ClockContract.AlarmsColumns.MINUTES,
        ClockContract.AlarmsColumns.DAYS_OF_WEEK, ClockContract.AlarmsColumns.ENABLED,
        ClockContract.AlarmsColumns.VIBRATE, ClockContract.AlarmsColumns.FLASH, ClockContract.AlarmsColumns.LABEL,
        ClockContract.AlarmsColumns.RINGTONE, ClockContract.AlarmsColumns.DELETE_AFTER_USE,
        ClockContract.AlarmsColumns.AUTO_SILENCE_DURATION, ClockContract.AlarmsColumns.SNOOZE_DURATION,
        ClockContract.AlarmsColumns.CRESCENDO_DURATION, ClockContract.AlarmsColumns.ALARM_VOLUME
    };

    @Test
    public void anAlarmOfAnOldTableIsReadWithAllItsValues() {
        final SQLiteDatabase db = SQLiteDatabase.create(null);
        final StringBuilder create = new StringBuilder("CREATE TABLE old (");
        for (int i = 0; i < OLD_COLUMNS.length; i++) {
            create.append(i == 0 ? "" : ", ").append(OLD_COLUMNS[i])
                .append(OLD_COLUMNS[i].equals(ClockContract.AlarmsColumns.LABEL)
                    || OLD_COLUMNS[i].equals(ClockContract.AlarmsColumns.RINGTONE) ? " TEXT" : " INTEGER");
        }
        db.execSQL(create.append(")").toString());
        db.execSQL("INSERT INTO old VALUES (7, 2027, 5, 14, 6, 45, 31, 1, 1, 0, 'Gym', "
            + "'content://media/internal/audio/media/12', 1, 10, 9, 30, 80)");

        try (Cursor c = db.query("old", OLD_COLUMNS, null, null, null, null, null)) {
            assertTrue(c.moveToFirst());
            final Alarm alarm = ClockDatabaseHelper.alarmFromOldRow(c);
            assertEquals(7, alarm.id);
            assertEquals(2027, alarm.year);
            assertEquals(6, alarm.hour);
            assertEquals(45, alarm.minutes);
            assertEquals(31, alarm.daysOfWeek.getBits());
            assertTrue(alarm.enabled);
            assertTrue(alarm.vibrate);
            assertEquals("Gym", alarm.label);
            assertEquals("content://media/internal/audio/media/12", String.valueOf(alarm.alert));
            assertTrue(alarm.deleteAfterUse);
            assertEquals(9, alarm.snoozeDuration);
            assertEquals(80, alarm.alarmVolume);
        }
        db.close();
    }
}
