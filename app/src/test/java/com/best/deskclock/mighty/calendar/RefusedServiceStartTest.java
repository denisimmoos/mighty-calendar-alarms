// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Application;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.net.Uri;
import android.provider.CalendarContract;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.provider.Alarm;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.provider.CalendarProfile;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlarmManager;

import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Issue #124: Android 8+ refuses startService while the app is in the background. A calendar
 * check in the background still removes the alarm of a moved or deleted event.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class RefusedServiceStartTest {

    private Application mApp;
    private Context mBackground;
    private ContentResolver mCr;

    /** The app in the background: startService is refused, as Android does it. */
    private static final class BackgroundContext extends ContextWrapper {
        int refused;

        BackgroundContext(Context base) {
            super(base);
        }

        @Override
        public Context getApplicationContext() {
            return this;
        }

        @Override
        public ComponentName startService(Intent service) {
            refused++;
            throw new IllegalStateException("Not allowed to start service: app is in background");
        }
    }

    @Before
    public void setUp() {
        mApp = ApplicationProvider.getApplicationContext();
        mBackground = new BackgroundContext(mApp);
        mCr = mApp.getContentResolver();
        Shadows.shadowOf(mApp).grantPermissions(Manifest.permission.READ_CALENDAR);
        Robolectric.setupContentProvider(CalendarAlarmSyncTest.FakeCalendarProvider.class, CalendarContract.AUTHORITY);
        CalendarAlarmSyncTest.clearEvents();
        final CalendarProfile profile = new CalendarProfile();
        profile.name = "Personal";
        profile.calendarId = 7;
        profile.calendarName = "Personal";
        profile.accountName = "someone@example.com";
        profile.titleRegex = "^Alarm:";
        profile.addProfile(mCr);
    }

    private static long inHours(int hours) {
        final Calendar c = Calendar.getInstance();
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        c.add(Calendar.HOUR_OF_DAY, hours);
        return c.getTimeInMillis();
    }

    /** @return the instances that have a wake-up in AlarmManager */
    private Set<Long> instancesWithWakeUp() {
        final Set<Long> ids = new HashSet<>();
        for (ShadowAlarmManager.ScheduledAlarm alarm
                : Shadows.shadowOf(mApp.getSystemService(AlarmManager.class)).getScheduledAlarms()) {
            final Uri data = Shadows.shadowOf(alarm.operation).getSavedIntent().getData();
            if (data != null && data.toString().startsWith(AlarmInstance.getContentUri(0).toString()
                    .replaceAll("0$", ""))) {
                ids.add(AlarmInstance.getId(data));
            }
        }
        return ids;
    }

    private void assertOnlyAlarmAt(long time) {
        final List<AlarmInstance> instances = AlarmInstance.getInstances(mCr, null);
        assertEquals(1, instances.size());
        assertEquals(time, instances.get(0).getAlarmTime().getTimeInMillis());
        assertEquals(1, Alarm.getAlarms(mCr, null).size());
        assertEquals(Set.of(instances.get(0).mId), instancesWithWakeUp());
    }

    @Test
    public void aMovedEventRingsOnlyAtItsNewTime() {
        final long before = inHours(5);
        final long after = inHours(3);
        CalendarAlarmSyncTest.addEvent(1, 7, before, "Alarm: Dentist");
        CalendarAlarmSync.syncAll(mBackground);
        assertOnlyAlarmAt(before);

        CalendarAlarmSyncTest.clearEvents();
        CalendarAlarmSyncTest.addEvent(1, 7, after, "Alarm: Dentist");
        CalendarAlarmSync.syncAll(mBackground);

        assertTrue("the test refused nothing", ((BackgroundContext) mBackground).refused > 0);
        assertOnlyAlarmAt(after);
    }

    @Test
    public void aDeletedEventDoesNotRing() {
        CalendarAlarmSyncTest.addEvent(1, 7, inHours(5), "Alarm: Dentist");
        CalendarAlarmSync.syncAll(mBackground);
        assertOnlyAlarmAt(inHours(5));

        CalendarAlarmSyncTest.clearEvents();
        CalendarAlarmSync.syncAll(mBackground);

        assertTrue("the test refused nothing", ((BackgroundContext) mBackground).refused > 0);
        assertTrue(AlarmInstance.getInstances(mCr, null).isEmpty());
        assertTrue(Alarm.getAlarms(mCr, null).isEmpty());
        assertTrue(instancesWithWakeUp().isEmpty());
    }
}
