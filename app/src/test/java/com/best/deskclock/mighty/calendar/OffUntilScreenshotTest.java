// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.Manifest;
import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.provider.CalendarContract;
import android.view.View;

import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.provider.CalendarProfile;
import com.google.android.material.chip.ChipGroup;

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
import java.util.Calendar;

/** Screenshots of "Off until". Runs only with -DscreenshotDir=... */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, qualifiers = "en-rGB-w411dp-h891dp-xxhdpi")
public class OffUntilScreenshotTest {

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

    private static long hoursFromNow(int hours) {
        final Calendar c = Calendar.getInstance();
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        c.add(Calendar.HOUR_OF_DAY, hours);
        return c.getTimeInMillis();
    }

    /** Three profiles; "Work" has alarms every morning at 08:00. */
    private CalendarProfile setUp(Application context, boolean paused) throws Exception {
        Shadows.shadowOf(context).grantPermissions(Manifest.permission.READ_CALENDAR);
        // Release colors.
        com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences(context).edit()
            .putString("key_accent_color", "11").commit();
        Robolectric.setupContentProvider(CalendarAlarmSyncTest.FakeCalendarProvider.class, CalendarContract.AUTHORITY);
        CalendarAlarmSyncTest.clearEvents();
        CalendarAlarmSyncTest.CALENDARS.put(3L, "name@example.com");
        CalendarProfile work = null;
        for (String[] p : new String[][]{{"Work", "Alarm:"}, {"Private", "Wecker:"}, {"Medication", "Pill"}}) {
            final CalendarProfile profile = new CalendarProfile();
            profile.name = p[0];
            profile.calendarId = 3;
            profile.calendarName = "Work";
            profile.accountName = "name@example.com";
            profile.titleRegex = p[1];
            profile.addProfile(context.getContentResolver());
            if (work == null) {
                work = profile;
            }
        }
        final Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, 8);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        for (int i = 1; i <= 7; i++) {
            c.add(Calendar.DAY_OF_YEAR, 1);
            CalendarAlarmSyncTest.addEvent(i, 3, c.getTimeInMillis(), "Alarm: Stand-up");
        }
        CalendarAlarmSyncTest.addEvent(20, 3, hoursFromNow(30) + 17 * 60_000L, "Wecker: Yoga");
        CalendarAlarmSyncTest.addEvent(21, 3, hoursFromNow(5), "Pill");
        CalendarAlarmSyncTest.addEvent(22, 3, hoursFromNow(29), "Pill");
        CalendarAlarmSync.syncAll(context);
        if (paused) {
            work.enabled = false;
            work.offUntil = CalendarProfilePause.workWeeks(System.currentTimeMillis(), 1);
            work.updateProfile(context.getContentResolver());
            CalendarAlarmSync.syncAll(context);
        }
        return work;
    }

    private void shoot(String name, int scene) throws Exception {
        final Application context = ApplicationProvider.getApplicationContext();
        final CalendarProfile work = setUp(context, scene == 2 || scene == 3);
        try (ActivityController<androidx.appcompat.app.AppCompatActivity> controller =
                 Robolectric.buildActivity(androidx.appcompat.app.AppCompatActivity.class)) {
            final androidx.appcompat.app.AppCompatActivity activity = controller.get();
            activity.setTheme(R.style.Theme_DeskClock);
            activity.getTheme().applyStyle(R.style.BlueAccentColor, true);
            controller.setup();
            final View root = activity.getWindow().getDecorView();
            final int w = root.getWidth();
            final int h = root.getHeight();
            if (scene == 3) {
                // The upcoming alarms of the paused profile.
                activity.finish();
                try (ActivityController<CalendarProfileEventsActivity> events = Robolectric.buildActivity(
                    CalendarProfileEventsActivity.class, CalendarProfileEventsActivity.createIntent(context, work.id))) {
                    events.get().setTheme(R.style.Theme_DeskClock);
                    events.get().getTheme().applyStyle(R.style.BlueAccentColor, true);
                    events.setup();
                    drain();
                    ShadowLooper.idleMainLooper(1000, java.util.concurrent.TimeUnit.MILLISECONDS);
                    save(draw(events.get().getWindow().getDecorView(), null), name);
                }
                return;
            }
            final CalendarAlarmFragment fragment = new CalendarAlarmFragment();
            activity.getSupportFragmentManager().beginTransaction().add(android.R.id.content, fragment).commitNow();
            drain();
            layout(root, w, h);
            View sheet = null;
            if (scene == 0 || scene == 1) {
                final RecyclerView list = fragment.requireView().findViewById(R.id.profiles_list);
                list.getChildAt(0).findViewById(R.id.profile_switch).performLongClick();
                drain();
                final CalendarPauseSheet pause = fragment.getPauseSheet();
                final var b = pause.getBinding();
                if (scene == 0) {
                    click(b.pauseHours, 0);
                    click(b.pauseHours, 1);
                } else {
                    click(b.pauseWorkWeeks, 0);
                    click(b.pauseWorkWeeks, 1);
                }
                drain();
                sheet = pause.getDialog().getWindow().getDecorView();
            }
            save(draw(root, sheet), name);
            if (sheet != null) {
                fragment.getPauseSheet().getDialog().dismiss();
            }
        }
        drain();
    }

    private static void click(ChipGroup group, int index) {
        group.getChildAt(index).performClick();
    }

    private static void layout(View view, int w, int h) {
        view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, w, h);
    }

    private static Bitmap draw(View root, View dialog) {
        final int w = root.getWidth();
        final int h = root.getHeight();
        layout(root, w, h);
        final Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        final Canvas canvas = new Canvas(bmp);
        root.draw(canvas);
        if (dialog != null) {
            canvas.drawColor(0x99000000);
            layout(dialog, w, h);
            ShadowLooper.idleMainLooper();
            layout(dialog, w, h);
            dialog.draw(canvas);
        }
        return bmp;
    }

    private static void save(Bitmap bmp, String name) throws Exception {
        try (FileOutputStream fos = new FileOutputStream(new File(dir(), name))) {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
        }
    }

    @Test
    public void hoursEn() throws Exception {
        shoot("off-until-hours.png", 0);
    }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-xxhdpi")
    public void hoursDe() throws Exception {
        shoot("off-until-hours-de.png", 0);
    }

    @Test
    public void workWeekEn() throws Exception {
        shoot("off-until-work-week.png", 1);
    }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-xxhdpi")
    public void workWeekDe() throws Exception {
        shoot("off-until-work-week-de.png", 1);
    }

    @Test
    public void cardEn() throws Exception {
        shoot("off-until-card.png", 2);
    }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-xxhdpi")
    public void cardDe() throws Exception {
        shoot("off-until-card-de.png", 2);
    }

    @Test
    public void upcomingEn() throws Exception {
        shoot("off-until-upcoming.png", 3);
    }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-xxhdpi")
    public void upcomingDe() throws Exception {
        shoot("off-until-upcoming-de.png", 3);
    }
}
