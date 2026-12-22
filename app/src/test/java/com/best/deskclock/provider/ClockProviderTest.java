// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.provider;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.provider.ClockContract.AlarmsColumns;
import com.best.deskclock.provider.ClockContract.CalendarProfilesColumns;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Calendar;

/** Reading and writing the app's database through its provider, and the links between its tables. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class ClockProviderTest {

    private final Application mContext = ApplicationProvider.getApplicationContext();
    private final ContentResolver mCr = mContext.getContentResolver();

    private Uri addProfile(String name) {
        final ContentValues values = new ContentValues();
        values.put(CalendarProfilesColumns.NAME, name);
        return mCr.insert(CalendarProfilesColumns.CONTENT_URI, values);
    }

    private String name(Uri profile) {
        try (Cursor c = mCr.query(profile, new String[]{CalendarProfilesColumns.NAME}, null, null, null)) {
            return c.moveToFirst() ? c.getString(0) : null;
        }
    }

    @Test
    public void aRowIsAddressedByItsId() {
        final Uri work = addProfile("Work");
        final Uri personal = addProfile("Personal");
        assertNotEquals(work, personal);
        assertEquals("Work", name(work));
        assertEquals("vnd.android.cursor.item/calendar_profiles", mCr.getType(work));
        assertEquals("vnd.android.cursor.dir/calendar_profiles",
            mCr.getType(CalendarProfilesColumns.CONTENT_URI));

        final ContentValues values = new ContentValues();
        values.put(CalendarProfilesColumns.NAME, "Office");
        // The condition counts on top of the id.
        assertEquals(0, mCr.update(work, values, CalendarProfilesColumns.NAME + " = ?", new String[]{"Personal"}));
        assertEquals(1, mCr.update(work, values, CalendarProfilesColumns.NAME + " = ?", new String[]{"Work"}));
        assertEquals("Office", name(work));
        assertEquals("Personal", name(personal));

        assertEquals(0, mCr.delete(work, CalendarProfilesColumns.NAME + " = ? OR 0", new String[]{"Personal"}));
        assertEquals(1, mCr.delete(work, null, null));
        assertNull(name(work));
        assertEquals("Personal", name(personal));
    }

    @Test
    public void unknownAddressesAreRefused() {
        final Uri unknown = Uri.withAppendedPath(
            Uri.parse("content://" + ClockContract.AUTHORITY), "unknown");
        assertThrows(IllegalArgumentException.class, () -> mCr.query(unknown, null, null, null, null));
        assertThrows(IllegalArgumentException.class, () -> mCr.insert(unknown, new ContentValues()));
        assertThrows(IllegalArgumentException.class, () -> mCr.delete(unknown, null, null));
        // Alarms change one by one: an update of all of them is refused.
        assertThrows(UnsupportedOperationException.class,
            () -> mCr.update(AlarmsColumns.CONTENT_URI, new ContentValues(), null, null));
    }

    /** A calendar event whose alarm is deleted counts as done, or the next check sets it again. */
    @Test
    public void deletingAnAlarmMarksItsCalendarEvent() {
        final Alarm early = new Alarm(2030, 0, 15, 7, 30).addAlarm(mCr);
        final Alarm start = new Alarm(2030, 0, 15, 7, 45).addAlarm(mCr);
        final CalendarAlarmEvent event = new CalendarAlarmEvent(1, 5, 1000, "Stand-up");
        event.alarmId = early.id;
        event.startAlarmId = start.id;
        event.save(mCr);

        assertTrue(Alarm.deleteAlarm(mCr, early.id));
        final CalendarAlarmEvent saved = CalendarAlarmEvent.getEventsForProfile(mCr, 1).get(0);
        assertEquals(CalendarAlarmEvent.ALARM_CONSUMED, saved.alarmId);
        assertEquals(start.id, saved.startAlarmId);
        assertEquals("never had an end alarm", Alarm.INVALID_ID, saved.endAlarmId);
    }

    /** SQLite gives a new alarm the id of the last deleted one; an old instance must not stick to it. */
    @Test
    public void aNewAlarmStartsWithoutInstancesOfADeletedOne() {
        final Alarm old = new Alarm(2030, 0, 15, 7, 30).addAlarm(mCr);
        old.createInstanceAfter(Calendar.getInstance()).addInstance(mCr);
        mCr.delete(ContentUris.withAppendedId(AlarmsColumns.CONTENT_URI, old.id), null, null);
        final AlarmInstance leftOver = old.createInstanceAfter(Calendar.getInstance());
        leftOver.addInstance(mCr);

        final Alarm added = new Alarm(2030, 0, 16, 8, 0).addAlarm(mCr);
        assertEquals("the id is used again", old.id, added.id);
        assertTrue(AlarmInstance.getInstancesByAlarmId(mCr, added.id).isEmpty());
    }

    @Test
    public void theJoinedListShowsEveryAlarmOnce() {
        final Alarm withInstances = new Alarm(2030, 0, 15, 7, 30).addAlarm(mCr);
        withInstances.createInstanceAfter(Calendar.getInstance()).addInstance(mCr);
        withInstances.createInstanceAfter(Calendar.getInstance()).addInstance(mCr);
        new Alarm(2030, 0, 16, 8, 0).addAlarm(mCr);
        try (Cursor c = mCr.query(AlarmsColumns.ALARMS_WITH_INSTANCES_URI, null, null, null, null)) {
            assertEquals(2, c.getCount());
        }
    }
}
