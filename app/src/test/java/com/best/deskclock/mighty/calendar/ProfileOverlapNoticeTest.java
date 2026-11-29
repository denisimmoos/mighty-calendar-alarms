// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.Application;
import android.provider.CalendarContract;
import android.view.View;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.provider.CalendarProfile;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.concurrent.TimeUnit;

/** The red note on a profile whose matching events ring with a profile higher in the list. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class ProfileOverlapNoticeTest {

    private static final long CALENDAR_ID = 7;
    private Application mContext;

    @Before
    public void setUp() {
        mContext = ApplicationProvider.getApplicationContext();
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.READ_CALENDAR);
        Robolectric.setupContentProvider(CalendarAlarmSyncTest.FakeCalendarProvider.class, CalendarContract.AUTHORITY);
        CalendarAlarmSyncTest.clearEvents();
    }

    @After
    public void tearDown() throws Exception {
        drain();
    }

    private CalendarProfile profile(String name, String regex) {
        final CalendarProfile profile = new CalendarProfile();
        profile.name = name;
        profile.titleRegex = regex;
        profile.calendarId = CALENDAR_ID;
        profile.accountName = "someone@example.com";
        profile.addProfile(mContext.getContentResolver());
        return profile;
    }

    private static void drain() throws Exception {
        for (int i = 0; i < 5; i++) {
            CalendarAlarmSync.EXECUTOR.submit(() -> { }).get(10, TimeUnit.SECONDS);
            com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get(10, TimeUnit.SECONDS);
            ShadowLooper.idleMainLooper();
        }
    }

    private TextView notice(CalendarAlarmFragment fragment, int position) {
        final RecyclerView list = fragment.requireView().findViewById(R.id.profiles_list);
        list.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY));
        list.layout(0, 0, 1080, 1920);
        return list.getChildAt(position).findViewById(R.id.profile_overlap);
    }

    @Test
    public void profileBelowAnotherOneThatTakesItsEventsShowsTheNote() throws Exception {
        final CalendarProfile work = profile("Work", "^Alarm:");
        final CalendarProfile important = profile("Important", "Important Meeting");
        final long now = System.currentTimeMillis();
        CalendarAlarmSyncTest.addEvent(1, CALENDAR_ID, now + TimeUnit.HOURS.toMillis(3), "Alarm: Important Meeting board");
        CalendarAlarmSyncTest.addEvent(2, CALENDAR_ID, now + TimeUnit.HOURS.toMillis(5), "Alarm: Important Meeting budget");
        CalendarAlarmSyncTest.addEvent(3, CALENDAR_ID, now + TimeUnit.HOURS.toMillis(7), "Important Meeting review");
        CalendarAlarmSync.syncAll(mContext);

        try (ActivityController<androidx.appcompat.app.AppCompatActivity> controller =
                 Robolectric.buildActivity(androidx.appcompat.app.AppCompatActivity.class)) {
            controller.get().setTheme(R.style.Theme_DeskClock);
            controller.setup();
            final CalendarAlarmFragment fragment = new CalendarAlarmFragment();
            controller.get().getSupportFragmentManager().beginTransaction()
                .add(android.R.id.content, fragment).commitNow();
            drain();

            // Work is on top and takes nothing from anyone: no note.
            assertEquals(View.GONE, notice(fragment, 0).getVisibility());
            // Important loses two events to Work: the note names the count, Work and its regex.
            final TextView note = notice(fragment, 1);
            assertEquals(View.VISIBLE, note.getVisibility());
            final String text = note.getText().toString();
            assertTrue(text, text.startsWith("2 matching events ring with “Work” instead"));
            assertTrue(text, text.contains("regex “Important Meeting”"));
            assertTrue(text, text.contains("drag the profile above “Work”"));

            // Moving Important to the top lets it take the events: its note goes away and
            // Work, which now loses them, shows it.
            com.best.deskclock.provider.CalendarProfile.saveOrder(mContext.getContentResolver(),
                java.util.Arrays.asList(important.id, work.id));
            CalendarAlarmSync.syncAll(mContext);
            fragment.onResume();
            drain();
            assertEquals(View.GONE, notice(fragment, 0).getVisibility());
            assertEquals(View.VISIBLE, notice(fragment, 1).getVisibility());
            assertTrue(notice(fragment, 1).getText().toString().contains("“Important”"));
        }
    }
}
