// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.provider.CalendarContract;
import android.view.LayoutInflater;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;
import androidx.test.core.app.ApplicationProvider;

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
import java.util.TimeZone;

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

    /** The Close button stays above Android's navigation bar (back button), also on Android 15+. */
    @Test
    public void windowKeepsClearOfTheNavigationBar() {
        try (ActivityController<AppCompatActivity> c = Robolectric.buildActivity(AppCompatActivity.class)) {
            final AppCompatActivity activity = c.get();
            activity.setTheme(R.style.Theme_DeskClock);
            c.setup();
            final View view = window(activity);
            final int before = view.getPaddingBottom();
            MorningAgendaActivity.keepClearOfSystemBars(view);
            final androidx.core.view.WindowInsetsCompat insets = new androidx.core.view.WindowInsetsCompat.Builder()
                .setInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars(),
                    androidx.core.graphics.Insets.of(0, 0, 0, 48))
                .setInsets(androidx.core.view.WindowInsetsCompat.Type.statusBars(),
                    androidx.core.graphics.Insets.of(0, 24, 0, 0))
                .build();
            androidx.core.view.ViewCompat.dispatchApplyWindowInsets(view, insets);
            assertEquals("room for the navigation bar", before + 48, view.getPaddingBottom());
            assertEquals("room for the status bar", before + 24, view.getPaddingTop());
            // A second pass (rotation, keyboard) doesn't add up.
            androidx.core.view.ViewCompat.dispatchApplyWindowInsets(view, insets);
            assertEquals(before + 48, view.getPaddingBottom());
        }
    }

    /** Many alarms: the list scrolls, the buttons stay on screen above the navigation bar. */
    @Test
    public void longListScrollsAndTheButtonsStayVisible() {
        try (ActivityController<AppCompatActivity> c = Robolectric.buildActivity(AppCompatActivity.class)) {
            final AppCompatActivity activity = c.get();
            activity.setTheme(R.style.Theme_DeskClock);
            c.setup();
            final java.util.List<TodayAlarms.Item> many = new java.util.ArrayList<>();
            for (int i = 0; i < 30; i++) {
                many.add(new TodayAlarms.Item(1000 + i, "Event " + i, "", "Work", TodayAlarms.STATE_RINGS,
                    11, 0, 7, 900 + i, 0));
            }
            final View view = LayoutInflater.from(activity).inflate(R.layout.morning_agenda_popup, null);
            MorningAgendaActivity.bind(view, many);
            MorningAgendaActivity.keepClearOfSystemBars(view);
            androidx.core.view.ViewCompat.dispatchApplyWindowInsets(view,
                new androidx.core.view.WindowInsetsCompat.Builder()
                    .setInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars(),
                        androidx.core.graphics.Insets.of(0, 0, 0, 126))
                    .build());
            final int width = 1080;
            final int height = 2400;
            view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
            view.layout(0, 0, width, height);
            final View rows = view.findViewById(R.id.agendaPopupRows);
            final android.widget.ScrollView scroll = (android.widget.ScrollView) rows.getParent();
            assertTrue("the list is longer than its window, so it scrolls",
                rows.getHeight() > scroll.getHeight());
            assertTrue(scroll.canScrollVertically(1));
            final View close = view.findViewById(R.id.agendaPopupClose);
            final int[] at = new int[2];
            final int[] rootAt = new int[2];
            close.getLocationInWindow(at);
            view.getLocationInWindow(rootAt);
            final int closeBottom = at[1] - rootAt[1] + close.getHeight();
            assertTrue("Close ends above the navigation bar: " + closeBottom,
                closeBottom <= height - 126);
        }
    }

    /** #73: a past alarm from the history shows what became of it on its own line, gray. */
    @Test
    public void pastAlarmShowsItsStatusLine() {
        try (ActivityController<AppCompatActivity> c = Robolectric.buildActivity(AppCompatActivity.class)) {
            final AppCompatActivity activity = c.get();
            activity.setTheme(R.style.Theme_DeskClock);
            c.setup();
            final List<TodayAlarms.Item> items = List.of(
                new TodayAlarms.Item(1000, "Stand-up", "", "Work", TodayAlarms.STATE_RANG, 11, 0, 7, 900, 1900)
                    .withStatus(TodayAlarms.STATE_RANG, "Rang · 05:55"),
                ITEMS.get(0));
            final View view = LayoutInflater.from(activity).inflate(R.layout.morning_agenda_popup, null);
            MorningAgendaActivity.bind(view, items);
            final android.widget.TextView status = row(view, 0).findViewById(R.id.agendaPopupStatus);
            assertEquals(View.VISIBLE, status.getVisibility());
            assertEquals("Rang · 05:55", status.getText().toString());
            assertEquals(androidx.core.content.ContextCompat.getColor(activity, R.color.today_widget_off_color),
                status.getCurrentTextColor());
            assertEquals(View.GONE, row(view, 1).findViewById(R.id.agendaPopupStatus).getVisibility());
        }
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

    @Test
    @Config(qualifiers = "en-rGB")
    public void spanShowsWhenTheEventRunsButNotForAllDayEvents() {
        final Context context = ApplicationProvider.getApplicationContext();
        final TimeZone zone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        try {
            final long ten = 10 * 3_600_000L;
            assertEquals("10:00–11:30", TodayAlarms.span(context, item(ten, ten + 90 * 60_000L)));
            assertEquals("", TodayAlarms.span(context, item(ten, 0)));
            assertEquals("", TodayAlarms.span(context, item(0, 86_400_000L)));
        } finally {
            TimeZone.setDefault(zone);
        }
    }

    private static TodayAlarms.Item item(long begin, long end) {
        return new TodayAlarms.Item(begin, "Stand-up", "", "Work", TodayAlarms.STATE_RINGS, 1, 0, 1, begin, end);
    }
}
