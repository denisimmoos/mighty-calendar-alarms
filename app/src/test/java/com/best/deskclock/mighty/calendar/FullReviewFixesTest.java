// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.Application;
import android.content.ContentResolver;
import android.net.Uri;
import android.provider.CalendarContract;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.util.List;

/** Fixes from the review of the whole app before 1.2. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class FullReviewFixesTest {

    private static final long HOUR = 3_600_000L;

    private Application mContext;
    private ContentResolver mCr;
    private CalendarProfile mProfile;

    @Before
    public void setUp() {
        mContext = ApplicationProvider.getApplicationContext();
        mCr = mContext.getContentResolver();
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.READ_CALENDAR);
        Robolectric.setupContentProvider(CalendarAlarmSyncTest.FakeCalendarProvider.class, CalendarContract.AUTHORITY);
        CalendarAlarmSyncTest.clearEvents();
        CalendarAlarmSyncTest.CALENDARS.put(3L, "name@example.com");
        mProfile = new CalendarProfile();
        mProfile.name = "Work";
        mProfile.calendarId = 3;
        mProfile.titleRegex = "Alarm:";
        mProfile.addProfile(mCr);
    }

    private CalendarProfile stored() {
        return CalendarProfile.getProfile(mCr, mProfile.id);
    }

    /**
     * A calendar check reads the profiles when it starts. A pause the user changed while it ran
     * must not be ended by the check's old copy.
     */
    @Test
    public void endOfPauseKeepsAPauseChangedMeanwhile() {
        final long now = System.currentTimeMillis();
        mProfile.enabled = false;
        mProfile.offUntil = now - 1000;
        mProfile.updateProfile(mCr);
        final CalendarProfile copyOfTheCheck = stored();

        // Meanwhile the user sets a new pause.
        final CalendarProfile current = stored();
        current.offUntil = now + 5 * HOUR;
        current.updateProfile(mCr);

        CalendarProfilePause.resumeDue(mContext, List.of(copyOfTheCheck), now);
        final CalendarProfile after = stored();
        assertFalse(after.enabled);
        assertEquals(now + 5 * HOUR, after.offUntil);
    }

    @Test
    public void endOfPauseSwitchesOnOnlyThePauseItself() {
        final long now = System.currentTimeMillis();
        mProfile.enabled = false;
        mProfile.offUntil = now - 1000;
        mProfile.updateProfile(mCr);
        final CalendarProfile copyOfTheCheck = stored();

        // Meanwhile the user changes another setting.
        final CalendarProfile current = stored();
        current.titleRegex = "Wake:";
        current.updateProfile(mCr);

        assertTrue(CalendarProfilePause.resumeDue(mContext, List.of(copyOfTheCheck), now));
        final CalendarProfile after = stored();
        assertTrue(after.enabled);
        assertEquals(0, after.offUntil);
        assertEquals("Wake:", after.titleRegex);
    }

    @Test
    public void endOfSilenceKeepsASilenceChangedMeanwhile() {
        final long now = System.currentTimeMillis();
        mProfile.silentUntil = now - 1000;
        mProfile.updateProfile(mCr);
        final CalendarProfile copyOfTheCheck = stored();

        final CalendarProfile current = stored();
        current.silentUntil = CalendarProfile.SILENT_FOREVER;
        current.updateProfile(mCr);

        CalendarProfilePause.resumeDue(mContext, List.of(copyOfTheCheck), now);
        assertEquals(CalendarProfile.SILENT_FOREVER, stored().silentUntil);
    }

    /** A renumbered calendar is written alone, so the check keeps other settings changed meanwhile. */
    @Test
    public void newCalendarNumberLeavesTheOtherSettingsAlone() {
        final CalendarProfile copyOfTheCheck = stored();
        final CalendarProfile current = stored();
        current.enabled = false;
        current.ringtone = Uri.parse("content://media/internal/audio/media/7");
        current.updateProfile(mCr);

        copyOfTheCheck.calendarId = 9;
        copyOfTheCheck.calendarName = "Personal";
        copyOfTheCheck.updateCalendar(mCr);

        final CalendarProfile after = stored();
        assertEquals(9, after.calendarId);
        assertEquals("Personal", after.calendarName);
        assertFalse(after.enabled);
        assertEquals(current.ringtone, after.ringtone);
    }

    /**
     * SQLite gives a new alarm instance the number of a deleted one. A moved ring end left from
     * that one must not cut the new alarm short.
     */
    @Test
    public void newAlarmStartsWithoutTheRingEndOfAnOldInstanceNumber() {
        final long begin = System.currentTimeMillis() + 2 * HOUR;
        CalendarAlarmSyncTest.addEvent(100, 3, begin, "Alarm: Dentist");
        // Left over: every number a new instance could get has a ring end in the past.
        for (long id = 1; id <= 20; id++) {
            CalendarAlarmTimes.setRingEnd(mContext, id, System.currentTimeMillis() - HOUR);
        }
        CalendarAlarmSync.syncAll(mContext);

        final List<CalendarAlarmEvent> events = CalendarAlarmEvent.getEventsForProfile(mCr, mProfile.id);
        assertEquals(1, events.size());
        final List<AlarmInstance> instances = AlarmInstance.getInstancesByAlarmId(mCr, events.get(0).alarmId);
        assertEquals(1, instances.size());
        assertNull(CalendarAlarmTimes.getRingEnd(mContext, instances.get(0).mId));
        assertNotNull(CalendarAlarmTimes.getRealTime(mContext, instances.get(0)));
    }

    @Test
    public void syncIntervalSaysOnceADay() {
        assertEquals("Every 24 h · once a day", CalendarSyncInterval.describe(mContext, 24 * 60));
        assertEquals("Every 12 h · 2 times a day", CalendarSyncInterval.describe(mContext, 12 * 60));
    }
}
