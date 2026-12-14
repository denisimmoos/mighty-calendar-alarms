// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.Manifest;
import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.provider.CalendarContract;
import android.view.View;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.mighty.mute.GlobalMuteController;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.settings.QuietTimeSettingsFragment;
import com.best.deskclock.settings.SettingsActivity;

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

/** Screenshots of Settings > Quiet time (Global mute, Global off). Runs only with -DscreenshotDir=... */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, qualifiers = "en-rGB-w411dp-h891dp-xxhdpi")
public class QuietTimeScreenshotTest {

    private static final String DE = "de-w411dp-h891dp-xxhdpi";
    /** README images: 720x1600, dark, demo data. */
    private static final String README = "en-rUS-w360dp-h800dp-night-xhdpi";

    private boolean mReadme;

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

    private static long nextSunday8() {
        final Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, 8);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        do {
            c.add(Calendar.DAY_OF_YEAR, 1);
        } while (c.get(Calendar.DAY_OF_WEEK) != Calendar.SUNDAY);
        return c.getTimeInMillis();
    }

    /** Two profiles with alarms every morning. */
    private void setUp(Application context) throws Exception {
        Shadows.shadowOf(context).grantPermissions(Manifest.permission.READ_CALENDAR,
            Manifest.permission.POST_NOTIFICATIONS);
        com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences(context).edit()
            .putString("key_accent_color", "11").commit();
        Robolectric.setupContentProvider(CalendarAlarmSyncTest.FakeCalendarProvider.class, CalendarContract.AUTHORITY);
        CalendarAlarmSyncTest.clearEvents();
        final String account = mReadme ? "Demo" : "name@example.com";
        CalendarAlarmSyncTest.CALENDARS.put(3L, account);
        if (mReadme) {
            CalendarAlarmSyncTest.CALENDAR_NAMES.put(3L, "Work");
        }
        final String[][] profiles = mReadme
            ? new String[][]{{"Alarms", "^Alarm:"}, {"Stand-up", "^Stand-up"}}
            : new String[][]{{"Work", "Alarm:"}, {"Medication", "Pill"}};
        for (String[] p : profiles) {
            final CalendarProfile profile = new CalendarProfile();
            profile.name = p[0];
            profile.calendarId = 3;
            profile.calendarName = "Work";
            profile.accountName = account;
            profile.titleRegex = p[1];
            profile.addProfile(context.getContentResolver());
        }
        final Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, 7);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        for (int i = 1; i <= 10; i++) {
            c.add(Calendar.DAY_OF_YEAR, 1);
            CalendarAlarmSyncTest.addEvent(i, 3, c.getTimeInMillis(), mReadme ? "Alarm: Wake up" : "Alarm: Stand-up");
            CalendarAlarmSyncTest.addEvent(100 + i, 3, c.getTimeInMillis() + 60 * 60_000L,
                mReadme ? "Stand-up" : "Pill");
        }
        CalendarAlarmSync.syncAll(context);
    }

    /** scene 0 main menu, 1 submenu off, 2 submenu on, 3 mute sheet, 4 off sheet */
    private void shoot(String name, int scene) throws Exception {
        final Application context = ApplicationProvider.getApplicationContext();
        setUp(context);
        GlobalMuteController.disable(context);
        GlobalMuteController.disableOff(context);
        if (scene == 5) {
            GlobalMuteController.offUntil(context, nextSunday8());
            shootCalendarTab(name, false);
            return;
        }
        if (scene >= 7) {
            if (scene == 8) {
                GlobalMuteController.offUntil(context, nextSunday8());
            }
            shootTab(name, scene == 9);
            return;
        }
        if (scene == 6) {
            shootCalendarTab(name, true);
            return;
        }
        if (scene == 2) {
            GlobalMuteController.enableUntil(context, nextSunday8(), GlobalMuteController.Mode.VIBRATE);
            GlobalMuteController.offUntil(context, GlobalMuteController.FOREVER);
        }
        try (ActivityController<SettingsActivity> c = Robolectric.buildActivity(SettingsActivity.class).setup()) {
            drain();
            QuietTimeSettingsFragment fragment = null;
            if (scene != 0) {
                fragment = new QuietTimeSettingsFragment();
                c.get().getSupportFragmentManager().beginTransaction()
                    .replace(R.id.content_frame, fragment).commitNow();
                drain();
            }
            final View root = c.get().getWindow().getDecorView();
            View sheet = null;
            if (scene == 0) {
                final androidx.recyclerview.widget.RecyclerView list =
                    root.findViewById(androidx.preference.R.id.recycler_view);
                list.scrollBy(0, mReadme ? 10000 : 1300);
                drain();
                if (mReadme) {
                    // The release build's title, not "Settings debug version".
                    final com.google.android.material.appbar.CollapsingToolbarLayout toolbar =
                        root.findViewById(R.id.collapsing_toolbar);
                    toolbar.setTitle(c.get().getString(R.string.settings));
                    final com.google.android.material.appbar.AppBarLayout appBar = root.findViewById(R.id.app_bar);
                    appBar.setExpanded(false, false);
                    drain();
                }
            }
            if (scene == 3 || scene == 4) {
                final androidx.recyclerview.widget.RecyclerView list =
                    root.findViewById(androidx.preference.R.id.recycler_view);
                layout(root, root.getWidth(), root.getHeight());
                // Rows: category, Global mute, Global off.
                list.getChildAt(scene == 3 ? 1 : 2).performLongClick();
                drain();
                sheet = fragment.getSheet().getDialog().getWindow().getDecorView();
            }
            save(draw(root, sheet), name);
            if (sheet != null) {
                fragment.getSheet().getDialog().dismiss();
            }
        }
        drain();
    }

    /** The Calendar tab with the red note while Global off is on. */
    private void shootCalendarTab(String name, boolean pauseSheet) throws Exception {
        try (ActivityController<androidx.appcompat.app.AppCompatActivity> controller =
                 Robolectric.buildActivity(androidx.appcompat.app.AppCompatActivity.class)) {
            final androidx.appcompat.app.AppCompatActivity activity = controller.get();
            activity.setTheme(R.style.Theme_DeskClock);
            activity.getTheme().applyStyle(R.style.BlueAccentColor, true);
            controller.setup();
            final CalendarAlarmFragment fragment = new CalendarAlarmFragment();
            activity.getSupportFragmentManager().beginTransaction().add(android.R.id.content, fragment).commitNow();
            drain();
            View sheet = null;
            if (pauseSheet) {
                // "Turn off until" of the first profile: long press its switch.
                final View root = activity.getWindow().getDecorView();
                layout(root, root.getWidth(), root.getHeight());
                final androidx.recyclerview.widget.RecyclerView list = fragment.requireView().findViewById(R.id.profiles_list);
                list.getChildAt(0).findViewById(R.id.profile_switch).performLongClick();
                drain();
                sheet = fragment.getPauseSheet().getDialog().getWindow().getDecorView();
            }
            save(draw(activity.getWindow().getDecorView(), sheet), name);
        }
        drain();
    }

    /** The black and white "All" switch on the Calendar tab. 7 on, 8 off until, 9 long press sheet. */
    private void shootTab(String name, boolean sheet) throws Exception {
        try (ActivityController<androidx.appcompat.app.AppCompatActivity> controller =
                 Robolectric.buildActivity(androidx.appcompat.app.AppCompatActivity.class)) {
            final androidx.appcompat.app.AppCompatActivity activity = controller.get();
            activity.setTheme(R.style.Theme_DeskClock);
            activity.getTheme().applyStyle(R.style.BlueAccentColor, true);
            controller.setup();
            final CalendarAlarmFragment fragment = new CalendarAlarmFragment();
            activity.getSupportFragmentManager().beginTransaction().add(android.R.id.content, fragment).commitNow();
            drain();
            View dialog = null;
            if (sheet) {
                final View root = activity.getWindow().getDecorView();
                layout(root, root.getWidth(), root.getHeight());
                fragment.requireView().findViewById(R.id.all_alarms_switch).performLongClick();
                drain();
                dialog = fragment.getPauseSheet().getDialog().getWindow().getDecorView();
            }
            save(draw(activity.getWindow().getDecorView(), dialog), name);
        }
        drain();
    }

    @Test @Config(qualifiers = README) public void allOnEn() throws Exception { mReadme = true; shoot("1-tab-all-on.png", 7); }
    @Test @Config(qualifiers = "de-w360dp-h800dp-night-xhdpi") public void allOnDe() throws Exception { mReadme = true; shoot("1-tab-all-on-de.png", 7); }
    @Test @Config(qualifiers = README) public void allOffEn() throws Exception { mReadme = true; shoot("2-tab-all-off.png", 8); }
    @Test @Config(qualifiers = "de-w360dp-h800dp-night-xhdpi") public void allOffDe() throws Exception { mReadme = true; shoot("2-tab-all-off-de.png", 8); }
    @Test @Config(qualifiers = README) public void allSheetEn() throws Exception { mReadme = true; shoot("3-tab-all-sheet.png", 9); }
    @Test @Config(qualifiers = "de-w360dp-h800dp-night-xhdpi") public void allSheetDe() throws Exception { mReadme = true; shoot("3-tab-all-sheet-de.png", 9); }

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

    @Test @Config(qualifiers = README) public void readmeSettings() throws Exception {
        mReadme = true;
        shoot("readme-settings.png", 0);
    }
    @Test @Config(qualifiers = README) public void readmeOffUntilPicker() throws Exception {
        mReadme = true;
        shoot("readme-off-until-picker.png", 6);
    }
    @Test @Config(qualifiers = README) public void readmeQuietTime() throws Exception {
        mReadme = true;
        shoot("readme-quiet-time.png", 2);
    }
    @Test @Config(qualifiers = README) public void readmeOffSheet() throws Exception {
        mReadme = true;
        shoot("readme-quiet-time-sheet.png", 4);
    }
    @Test @Config(qualifiers = README) public void readmeCalendarNote() throws Exception {
        mReadme = true;
        shoot("readme-quiet-time-note.png", 5);
    }
    @Test public void mainEn() throws Exception { shoot("1-settings-main.png", 0); }
    @Test @Config(qualifiers = DE) public void mainDe() throws Exception { shoot("1-settings-main-de.png", 0); }
    @Test public void offEn() throws Exception { shoot("2-quiet-time-off.png", 1); }
    @Test @Config(qualifiers = DE) public void offDe() throws Exception { shoot("2-quiet-time-off-de.png", 1); }
    @Test public void onEn() throws Exception { shoot("3-quiet-time-on.png", 2); }
    @Test @Config(qualifiers = DE) public void onDe() throws Exception { shoot("3-quiet-time-on-de.png", 2); }
    @Test public void muteSheetEn() throws Exception { shoot("4-global-mute-sheet.png", 3); }
    @Test @Config(qualifiers = DE) public void muteSheetDe() throws Exception { shoot("4-global-mute-sheet-de.png", 3); }
    @Test public void calendarTabEn() throws Exception { shoot("6-calendar-tab-note.png", 5); }
    @Test @Config(qualifiers = DE) public void calendarTabDe() throws Exception { shoot("6-calendar-tab-note-de.png", 5); }
    @Test public void offSheetEn() throws Exception { shoot("5-global-off-sheet.png", 4); }
    @Test @Config(qualifiers = DE) public void offSheetDe() throws Exception { shoot("5-global-off-sheet-de.png", 4); }
}
