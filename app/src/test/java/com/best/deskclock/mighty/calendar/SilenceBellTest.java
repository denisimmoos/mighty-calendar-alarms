// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.Application;
import android.content.ContentResolver;
import android.provider.CalendarContract;
import android.view.View;

import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.provider.CalendarProfile;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.List;

/** #36: the bell on the profile card lets a profile ring silently, for a while or until tapped again. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class SilenceBellTest {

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

    private static void drain() throws Exception {
        // The profile list loads on the disk executor, the checks run on the calendar one.
        for (int i = 0; i < 3; i++) {
            CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
            AppExecutors.getDiskIO().submit(() -> { }).get();
            ShadowLooper.idleMainLooper();
        }
    }

    private CalendarProfile stored() {
        return CalendarProfile.getProfile(mCr, mProfile.id);
    }

    @Test
    public void silenceUntilATimeEndsByItselfAndIsLogged() throws Exception {
        final long now = System.currentTimeMillis();
        CalendarProfilePause.silence(mContext, mProfile.id, now + 2 * HOUR);
        drain();
        CalendarProfile p = stored();
        assertTrue(p.isSilentUntil());
        assertTrue(p.isSilent(now + HOUR));
        assertTrue(p.isSilent(now + HOUR));
        assertFalse(p.isSilent(now + 3 * HOUR));
        // The wake-up at the end of the silence is planned like the end of a pause.
        assertEquals(p.silentUntil, CalendarProfilePause.nextEnd(List.of(p)));
        // The profile stays on: silence and "Off until" are separate.
        assertTrue(p.enabled);

        CalendarProfilePause.resumeDue(mContext, List.of(p), p.silentUntil + 1);
        p = stored();
        assertEquals(0, p.silentUntil);
        final List<String> types = logTypes();
        assertTrue(types.contains(CalendarAlarmLog.SILENCED));
        assertTrue(types.contains(CalendarAlarmLog.SOUND_BACK));
    }

    @Test
    public void tapSilencesUntilTappedAgain() throws Exception {
        CalendarProfilePause.silence(mContext, mProfile.id, CalendarProfile.SILENT_FOREVER);
        drain();
        CalendarProfile p = stored();
        assertEquals(CalendarProfile.SILENT_FOREVER, p.silentUntil);
        assertTrue(p.isSilent(System.currentTimeMillis() + 1000 * HOUR));
        // Never ends by itself.
        assertEquals(0, CalendarProfilePause.nextEnd(List.of(p)));
        CalendarProfilePause.resumeDue(mContext, List.of(p), System.currentTimeMillis() + 1000 * HOUR);
        assertEquals(CalendarProfile.SILENT_FOREVER, stored().silentUntil);

        CalendarProfilePause.unsilence(mContext, mProfile.id);
        drain();
        assertEquals(0, stored().silentUntil);
        assertFalse(stored().isSilent(System.currentTimeMillis()));
    }

    @Test
    public void savingTheProfileScreenKeepsTheSilence() {
        final CalendarProfile current = new CalendarProfile();
        current.silentUntil = CalendarProfile.SILENT_FOREVER;
        final CalendarProfile edited = new CalendarProfile();
        CalendarProfileEditActivity.keepConcurrentChanges(edited, current, edited.enabled, edited.calendarId);
        assertEquals(CalendarProfile.SILENT_FOREVER, edited.silentUntil);
    }

    @Test
    public void profilesWithoutSoundShowADarkBellThatCantBeTapped() throws Exception {
        final CalendarProfile vibrating = new CalendarProfile();
        vibrating.name = "Medication";
        vibrating.calendarId = 3;
        vibrating.titleRegex = "Pill";
        vibrating.vibrateOnly = true;
        vibrating.addProfile(mCr);
        assertTrue(vibrating.hasNoSound());
        assertFalse(mProfile.hasNoSound());

        try (ActivityController<androidx.appcompat.app.AppCompatActivity> controller =
                 Robolectric.buildActivity(androidx.appcompat.app.AppCompatActivity.class)) {
            final androidx.appcompat.app.AppCompatActivity activity = controller.get();
            activity.setTheme(R.style.Theme_DeskClock);
            controller.setup();
            final CalendarAlarmFragment fragment = new CalendarAlarmFragment();
            activity.getSupportFragmentManager().beginTransaction().add(android.R.id.content, fragment).commitNow();
            drain();
            final View root = activity.getWindow().getDecorView();
            root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, 1080, 2000);
            final RecyclerView list = fragment.requireView().findViewById(R.id.profiles_list);
            assertEquals(2, list.getChildCount());
            final View work = list.getChildAt(0);
            final View medication = list.getChildAt(1);
            assertEquals(View.VISIBLE, work.findViewById(R.id.profile_bell).getVisibility());
            // No sound: a dark crossed-out bell that can't be tapped.
            assertEquals(View.VISIBLE, medication.findViewById(R.id.profile_bell).getVisibility());
            assertFalse(medication.findViewById(R.id.profile_bell).isClickable());
            assertFalse(medication.findViewById(R.id.profile_bell).isLongClickable());
            medication.findViewById(R.id.profile_bell).performClick();
            drain();
            assertEquals(0, CalendarProfile.getProfile(mCr, vibrating.id).silentUntil);

            // A tap on the bell silences the profile until it is tapped again.
            work.findViewById(R.id.profile_bell).performClick();
            drain();
            assertEquals(CalendarProfile.SILENT_FOREVER, stored().silentUntil);
        }
    }

    private List<String> logTypes() {
        final List<String> types = new java.util.ArrayList<>();
        for (CalendarAlarmLog.Entry e : CalendarAlarmLog.getEntries(mContext, mProfile.id)) {
            types.add(e.type);
        }
        return types;
    }

    /** The bell keeps every alarm of the profile quiet: start, before start, before the end, end. */
    @Test
    public void allFourRingTimesOfASilencedProfileRingWithoutSound() {
        final com.best.deskclock.provider.CalendarAlarmEvent event =
            new com.best.deskclock.provider.CalendarAlarmEvent(mProfile.id, 7, System.currentTimeMillis() + HOUR, "Alarm: x");
        event.alarmId = 101;
        event.startAlarmId = 102;
        event.beforeEndAlarmId = 103;
        event.endAlarmId = 104;
        event.save(mCr);
        // Set directly: the bell's background sync would drop this hand-made event row.
        mProfile.silentUntil = CalendarProfile.SILENT_FOREVER;
        mProfile.updateProfile(mCr);
        for (long alarmId : new long[]{101, 102, 103, 104}) {
            final com.best.deskclock.provider.AlarmInstance instance =
                new com.best.deskclock.provider.AlarmInstance(java.util.Calendar.getInstance(), alarmId);
            instance.mVibrate = false;
            final CalendarRingMode mode = CalendarRingMode.decide(mContext, instance);
            assertFalse("alarm " + alarmId, mode.sound);
            assertTrue("alarm " + alarmId, mode.vibrate);
            assertEquals(CalendarRingMode.REASON_SILENCED, mode.reason);
        }
        mProfile.silentUntil = 0;
        mProfile.updateProfile(mCr);
        for (long alarmId : new long[]{101, 102, 103, 104}) {
            final com.best.deskclock.provider.AlarmInstance instance =
                new com.best.deskclock.provider.AlarmInstance(java.util.Calendar.getInstance(), alarmId);
            assertTrue("alarm " + alarmId, CalendarRingMode.decide(mContext, instance).sound);
        }
    }
}
