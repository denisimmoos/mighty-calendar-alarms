// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.ContentUris;
import android.content.Intent;
import android.provider.CalendarContract;
import android.view.LayoutInflater;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;

import com.best.deskclock.DeskClock;
import com.best.deskclock.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowActivity;

import java.util.List;

/** Taps in the Today's alarms window: time → the profile's alarms, event → edit in the calendar. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class MorningAgendaWindowTest {

    private static final List<TodayAlarms.Item> ITEMS = List.of(
        new TodayAlarms.Item(1000, "Stand-up", "", "Work", TodayAlarms.STATE_RINGS, 11, 0, 7, 900, 1900),
        new TodayAlarms.Item(2000, "Dentist", "", "Personal", TodayAlarms.STATE_OFF, 22, 0, 8, 2000, 0));

    private static View window(AppCompatActivity activity) {
        final View view = LayoutInflater.from(activity).inflate(R.layout.morning_agenda_popup, null);
        MorningAgendaActivity.bind(view, ITEMS);
        MorningAgendaActivity.bindTaps(activity, view, ITEMS);
        return view;
    }

    private static View row(View view, int index) {
        return ((android.view.ViewGroup) view.findViewById(R.id.agendaPopupRows)).getChildAt(index);
    }

    @Test
    public void timeOpensTheAlarmsOfTheProfileAboveTheProfileList() {
        try (ActivityController<AppCompatActivity> c = Robolectric.buildActivity(AppCompatActivity.class)) {
            final AppCompatActivity activity = c.get();
            activity.setTheme(R.style.Theme_DeskClock);
            c.setup();
            row(window(activity), 1).findViewById(R.id.agendaPopupTimeArea).performClick();
            final ShadowActivity shadow = Shadows.shadowOf(activity);
            Intent events = shadow.getNextStartedActivity();
            Intent profiles = shadow.getNextStartedActivity();
            if (events.getComponent().getClassName().equals(DeskClock.class.getName())) {
                final Intent swap = events;
                events = profiles;
                profiles = swap;
            }
            assertEquals(CalendarProfileEventsActivity.class.getName(), events.getComponent().getClassName());
            assertEquals(8, events.getLongExtra("extra_profile_id", -1));
            assertEquals(DeskClock.ACTION_SHOW_CALENDAR_ALARMS, profiles.getAction());
            assertTrue(activity.isFinishing());
        }
    }

    @Test
    public void eventOpensItForEditing() {
        try (ActivityController<AppCompatActivity> c = Robolectric.buildActivity(AppCompatActivity.class)) {
            final AppCompatActivity activity = c.get();
            activity.setTheme(R.style.Theme_DeskClock);
            c.setup();
            row(window(activity), 0).findViewById(R.id.agendaPopupEventArea).performClick();
            final Intent edit = Shadows.shadowOf(activity).getNextStartedActivity();
            assertEquals(Intent.ACTION_EDIT, edit.getAction());
            assertEquals(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, 11), edit.getData());
            assertEquals(900, edit.getLongExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, 0));
            assertEquals(1900, edit.getLongExtra(CalendarContract.EXTRA_EVENT_END_TIME, 0));
            assertTrue(activity.isFinishing());
        }
    }
}
