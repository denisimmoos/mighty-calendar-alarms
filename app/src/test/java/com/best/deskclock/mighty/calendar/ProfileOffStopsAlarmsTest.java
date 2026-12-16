// SPDX-License-Identifier: GPL-3.0-only
package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.ContentResolver;
import android.os.Looper;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.provider.Alarm;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.util.Calendar;
import java.util.concurrent.TimeUnit;

/**
 * #109: switching one profile off, also "Off until", stops its ringing and snoozed alarms at
 * once, as dismissed with "profile switched off" in the log. Other profiles keep ringing.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ProfileOffStopsAlarmsTest {

    private final Application mContext = ApplicationProvider.getApplicationContext();
    private final ContentResolver mCr = mContext.getContentResolver();
    private long mEventId = 1000;

    /**
     * Waits until the background work of the switch is done, as SilenceBellTest does. One pass
     * can miss work that the main looper queues on the executors again; read after the test,
     * the database provider of the next test can be made without its database (seen once in a
     * full run).
     */
    @After
    public void drain() throws Exception {
        for (int i = 0; i < 3; i++) {
            CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
            AppExecutors.getDiskIO().submit(() -> { }).get();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
        }
    }

    private CalendarProfile profile(String name) {
        final CalendarProfile profile = new CalendarProfile();
        profile.name = name;
        profile.calendarId = 7;
        profile.calendarName = "Calendar 7";
        profile.titleRegex = "^Alarm:";
        profile.ringAtStart = true;
        profile.enabled = true;
        profile.addProfile(mCr);
        return profile;
    }

    /** A calendar alarm of the profile, in the given state. */
    private AlarmInstance alarmOf(CalendarProfile profile, int state) {
        final Calendar now = Calendar.getInstance();
        final Alarm alarm = new Alarm(now.get(Calendar.YEAR), now.get(Calendar.MONTH),
            now.get(Calendar.DAY_OF_MONTH), now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE));
        alarm.enabled = true;
        alarm.addAlarm(mCr);
        final CalendarAlarmEvent event = new CalendarAlarmEvent(profile.id, mEventId++,
            now.getTimeInMillis(), "Alarm: Stand-up");
        event.startAlarmId = alarm.id;
        event.save(mCr);
        final AlarmInstance instance = alarm.createInstanceAfter(Calendar.getInstance());
        instance.setAlarmTime(now);
        instance.mAlarmState = state;
        instance.addInstance(mCr);
        return instance;
    }

    private void assertStoppedForProfileOff(AlarmInstance instance, CalendarProfile profile) {
        assertNull("alarm " + instance.mId + " still there", AlarmInstance.getInstance(mCr, instance.mId));
        boolean logged = false;
        for (CalendarAlarmLog.Entry entry : CalendarAlarmLog.getEntries(mContext, profile.id)) {
            logged |= CalendarAlarmLog.DISMISSED.equals(entry.type)
                && CalendarAlarmLog.DISMISSED_PROFILE_OFF.equals(entry.details);
        }
        assertTrue("no 'profile switched off' entry in the alarm log", logged);
    }

    @Test
    public void switchingTheProfileOffStopsItsRingingAlarm() throws Exception {
        final CalendarProfile work = profile("Work");
        final AlarmInstance ringing = alarmOf(work, AlarmInstance.FIRED_STATE);

        NextAlarmMenuActivity.setProfileEnabled(mContext, work.id, false);

        assertStoppedForProfileOff(ringing, work);
    }

    @Test
    public void switchingTheProfileOffCancelsItsSnoozedAlarm() throws Exception {
        final CalendarProfile work = profile("Work");
        final AlarmInstance snoozed = alarmOf(work, AlarmInstance.SNOOZE_STATE);

        NextAlarmMenuActivity.setProfileEnabled(mContext, work.id, false);

        assertStoppedForProfileOff(snoozed, work);
    }

    @Test
    public void offUntilStopsItsRingingAlarm() throws Exception {
        final CalendarProfile work = profile("Work");
        final AlarmInstance ringing = alarmOf(work, AlarmInstance.FIRED_STATE);

        CalendarProfilePause.pause(mContext, work.id,
            System.currentTimeMillis() + TimeUnit.HOURS.toMillis(1));
        drain();

        assertStoppedForProfileOff(ringing, work);
    }

    @Test
    public void anotherProfileKeepsRinging() throws Exception {
        final CalendarProfile work = profile("Work");
        final CalendarProfile personal = profile("Personal");
        final AlarmInstance other = alarmOf(personal, AlarmInstance.FIRED_STATE);

        NextAlarmMenuActivity.setProfileEnabled(mContext, work.id, false);

        final AlarmInstance still = AlarmInstance.getInstance(mCr, other.mId);
        assertNotNull(still);
        assertEquals(AlarmInstance.FIRED_STATE, still.mAlarmState);
    }

    @Test
    public void switchingTheProfileOnStopsNothing() throws Exception {
        final CalendarProfile work = profile("Work");
        final AlarmInstance ringing = alarmOf(work, AlarmInstance.FIRED_STATE);

        NextAlarmMenuActivity.setProfileEnabled(mContext, work.id, true);

        assertNotNull(AlarmInstance.getInstance(mCr, ringing.mId));
    }
}
