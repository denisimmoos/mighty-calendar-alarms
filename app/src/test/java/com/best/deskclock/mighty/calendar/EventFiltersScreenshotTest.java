// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.Manifest;
import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.provider.CalendarContract;
import android.view.View;
import android.view.ViewGroup;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.provider.CalendarProfile;

import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.io.FileOutputStream;

/** Screenshots of the location and description filters. Runs only with -DscreenshotDir=... */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, qualifiers = "en-rGB-w411dp-h891dp-xxhdpi")
public class EventFiltersScreenshotTest {

    private static final long HOUR = 3_600_000L;

    private static String dir() {
        final String d = System.getProperty("screenshotDir");
        Assume.assumeTrue(d != null);
        return d;
    }

    private static void drain() throws Exception {
        for (int i = 0; i < 4; i++) {
            CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
            com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
            ShadowLooper.idleMainLooper();
        }
    }

    private CalendarProfile setUp(Application context) {
        Shadows.shadowOf(context).grantPermissions(Manifest.permission.READ_CALENDAR);
        com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences(context).edit()
            .putString("key_accent_color", "11").commit();
        Robolectric.setupContentProvider(CalendarAlarmSyncTest.FakeCalendarProvider.class, CalendarContract.AUTHORITY);
        CalendarAlarmSyncTest.clearEvents();
        CalendarAlarmSyncTest.CALENDARS.put(3L, "name@example.com");
        CalendarProfile meeting = null;
        final String[][] profiles = {
            {"Meeting room", "^Alarm:", "Room 5", ""},
            {"Wake-up calls", "", "", "#wake"},
            {"Work", "Alarm:", "", ""}};
        for (String[] p : profiles) {
            final CalendarProfile profile = new CalendarProfile();
            profile.name = p[0];
            profile.calendarId = 3;
            profile.calendarName = "Work";
            profile.accountName = "name@example.com";
            profile.titleRegex = p[1];
            profile.locationRegex = p[2];
            profile.descriptionRegex = p[3];
            profile.addProfile(context.getContentResolver());
            if (meeting == null) {
                meeting = profile;
            }
        }
        final long now = System.currentTimeMillis() / HOUR * HOUR;
        CalendarAlarmSyncTest.addEvent(1, 3, now + 3 * HOUR, "Board meeting");
        CalendarAlarmSyncTest.EVENT_DETAILS.put(1L, new String[]{"", "Room 5"});
        CalendarAlarmSyncTest.addEvent(2, 3, now + 26 * HOUR, "Alarm: Budget review");
        CalendarAlarmSyncTest.EVENT_DETAILS.put(2L, new String[]{"", "Room 2"});
        CalendarAlarmSyncTest.addEvent(3, 3, now + 5 * HOUR, "Call with Anna");
        CalendarAlarmSyncTest.EVENT_DETAILS.put(3L, new String[]{"#wake me up", ""});
        CalendarAlarmSync.syncAll(context);
        return meeting;
    }

    /** 0: the editor at the filters, 1: the Calendar tab, 2: upcoming alarms of "Meeting room". */
    private void shoot(String name, int scene) throws Exception {
        final Application context = ApplicationProvider.getApplicationContext();
        final CalendarProfile meeting = setUp(context);
        if (scene == 0) {
            try (ActivityController<CalendarProfileEditActivity> c = Robolectric.buildActivity(
                CalendarProfileEditActivity.class, CalendarProfileEditActivity.createIntent(context, meeting.id))) {
                c.get().setTheme(R.style.Theme_DeskClock);
                c.get().getTheme().applyStyle(R.style.BlueAccentColor, true);
                c.setup();
                ProfileEditTestUtil.awaitLoaded();
                drain();
                final View root = c.get().getWindow().getDecorView();
                layout(root, root.getWidth(), root.getHeight());
                final androidx.core.widget.NestedScrollView scroll = find(root, androidx.core.widget.NestedScrollView.class);
                final com.google.android.material.appbar.AppBarLayout bar =
                    find(root, com.google.android.material.appbar.AppBarLayout.class);
                if (bar != null) {
                    bar.setExpanded(false, false);
                }
                final View calendarButton = root.findViewById(R.id.calendar_button);
                scroll.scrollTo(0, Math.max(0, calendarButton.getTop() - 200));
                drain();
                save(draw(root), name);
            }
            return;
        }
        if (scene == 2) {
            try (ActivityController<CalendarProfileEventsActivity> events = Robolectric.buildActivity(
                CalendarProfileEventsActivity.class, CalendarProfileEventsActivity.createIntent(context, meeting.id))) {
                events.get().setTheme(R.style.Theme_DeskClock);
                events.get().getTheme().applyStyle(R.style.BlueAccentColor, true);
                events.setup();
                drain();
                ShadowLooper.idleMainLooper(1000, java.util.concurrent.TimeUnit.MILLISECONDS);
                save(draw(events.get().getWindow().getDecorView()), name);
            }
            return;
        }
        try (ActivityController<androidx.appcompat.app.AppCompatActivity> controller =
                 Robolectric.buildActivity(androidx.appcompat.app.AppCompatActivity.class)) {
            final androidx.appcompat.app.AppCompatActivity activity = controller.get();
            activity.setTheme(R.style.Theme_DeskClock);
            activity.getTheme().applyStyle(R.style.BlueAccentColor, true);
            controller.setup();
            final CalendarAlarmFragment fragment = new CalendarAlarmFragment();
            activity.getSupportFragmentManager().beginTransaction().add(android.R.id.content, fragment).commitNow();
            drain();
            save(draw(activity.getWindow().getDecorView()), name);
        }
    }

    @SuppressWarnings("unchecked")
    private static <T extends View> T find(View v, Class<T> type) {
        if (type.isInstance(v)) {
            return (T) v;
        }
        if (v instanceof ViewGroup g) {
            for (int i = 0; i < g.getChildCount(); i++) {
                final T found = find(g.getChildAt(i), type);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static void layout(View view, int w, int h) {
        view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, w, h);
    }

    private static Bitmap draw(View root) {
        final int w = root.getWidth();
        final int h = root.getHeight();
        layout(root, w, h);
        final Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(bmp));
        return bmp;
    }

    private static void save(Bitmap bmp, String name) throws Exception {
        try (FileOutputStream fos = new FileOutputStream(new File(dir(), name))) {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
        }
    }

    @Test
    public void editorEn() throws Exception {
        shoot("filters-editor.png", 0);
    }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-xxhdpi")
    public void editorDe() throws Exception {
        shoot("filters-editor-de.png", 0);
    }

    @Test
    public void listEn() throws Exception {
        shoot("filters-list.png", 1);
    }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-xxhdpi")
    public void listDe() throws Exception {
        shoot("filters-list-de.png", 1);
    }

    @Test
    public void upcomingEn() throws Exception {
        shoot("filters-upcoming.png", 2);
    }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-xxhdpi")
    public void upcomingDe() throws Exception {
        shoot("filters-upcoming-de.png", 2);
    }
}
