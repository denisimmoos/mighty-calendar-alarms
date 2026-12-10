// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.provider.CalendarContract;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.DeskClock;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowActivity;

/** Taps on a row of the Today widget, as the widget's template and the row's fill-in make them. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class TodayAlarmTapsTest {

    private static final TodayAlarms.Item ITEM =
        new TodayAlarms.Item(1000, "Stand-up", "", "Work", TodayAlarms.STATE_RINGS, 11, 0, 7, 900, 1900);

    private static ShadowActivity tap(Intent fillIn) {
        final Context context = ApplicationProvider.getApplicationContext();
        final Intent intent = TodayAlarmTaps.createIntent(context);
        intent.fillIn(fillIn, 0);
        final ActivityController<TodayAlarmTaps> c = Robolectric.buildActivity(TodayAlarmTaps.class, intent).create();
        assertTrue(c.get().isFinishing());
        return Shadows.shadowOf(c.get());
    }

    @Test
    public void timeOpensTheAlarmsOfTheProfileAboveTheProfileList() {
        final ShadowActivity shadow = tap(TodayAlarmTaps.profileFillIn(ITEM));
        Intent events = shadow.getNextStartedActivity();
        Intent profiles = shadow.getNextStartedActivity();
        if (DeskClock.class.getName().equals(events.getComponent().getClassName())) {
            final Intent swap = events;
            events = profiles;
            profiles = swap;
        }
        assertEquals(CalendarProfileEventsActivity.class.getName(), events.getComponent().getClassName());
        assertEquals(7, events.getLongExtra("extra_profile_id", -1));
        assertEquals(DeskClock.ACTION_SHOW_CALENDAR_ALARMS, profiles.getAction());
    }

    /** #73: the time of an alarm that has passed opens the profile's History. */
    @Test
    public void timeOfAPastAlarmOpensTheHistoryOfTheProfile() {
        final ShadowActivity shadow = tap(TodayAlarmTaps.profileFillIn(
            ITEM.withStatus(TodayAlarms.STATE_RANG, "Rang · 05:55")));
        Intent events = shadow.getNextStartedActivity();
        if (DeskClock.class.getName().equals(events.getComponent().getClassName())) {
            events = shadow.getNextStartedActivity();
        }
        assertEquals(CalendarProfileEventsActivity.class.getName(), events.getComponent().getClassName());
        assertEquals(7, events.getLongExtra("extra_profile_id", -1));
        assertTrue(events.getBooleanExtra("extra_history", false));
    }


    @Test
    public void eventOpensItForEditing() {
        final Intent edit = tap(TodayAlarmTaps.eventFillIn(ITEM)).getNextStartedActivity();
        assertEquals(Intent.ACTION_EDIT, edit.getAction());
        assertEquals(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, 11), edit.getData());
        assertEquals(900, edit.getLongExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, 0));
        assertEquals(1900, edit.getLongExtra(CalendarContract.EXTRA_EVENT_END_TIME, 0));
    }

    /** A past alarm whose event the calendar no longer has: the tap opens the History instead. */
    @Test
    public void eventOfAGoneEventOpensTheHistory() {
        final TodayAlarms.Item gone = new TodayAlarms.Item(1000, "Stand-up", "", "Work", TodayAlarms.STATE_RANG,
            11, 0, 7, 900, 0);
        final ShadowActivity shadow = tap(TodayAlarmTaps.eventFillIn(gone));
        Intent events = shadow.getNextStartedActivity();
        if (DeskClock.class.getName().equals(events.getComponent().getClassName())) {
            events = shadow.getNextStartedActivity();
        }
        assertEquals(CalendarProfileEventsActivity.class.getName(), events.getComponent().getClassName());
        assertTrue(events.getBooleanExtra("extra_history", false));
        // An upcoming alarm with an unknown end still opens its event.
        org.junit.Assert.assertFalse(TodayAlarmTaps.isEventGone(new TodayAlarms.Item(1000, "Stand-up", "", "Work",
            TodayAlarms.STATE_RINGS, 11, 0, 7, 900, 0)));
    }


    @Test
    public void withoutARowItOpensTheProfileList() {
        final Intent profiles = tap(new Intent()).getNextStartedActivity();
        assertEquals(DeskClock.ACTION_SHOW_CALENDAR_ALARMS, profiles.getAction());
    }
}
