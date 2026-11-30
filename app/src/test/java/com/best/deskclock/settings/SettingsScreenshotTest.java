// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.settings;

import android.Manifest;
import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;

import androidx.preference.PreferenceFragmentCompat;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;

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

/** Screenshots of the settings menus of v0.9.27-beta. Runs only with -DscreenshotDir=... */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, qualifiers = "en-rGB-w411dp-h1000dp-xxhdpi")
public class SettingsScreenshotTest {

    private static final String DE = "de-w411dp-h1000dp-xxhdpi";

    private static String dir() {
        final String d = System.getProperty("screenshotDir");
        Assume.assumeTrue(d != null);
        return d;
    }

    private static void drain() throws Exception {
        for (int i = 0; i < 4; i++) {
            com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
            ShadowLooper.idleMainLooper();
        }
    }

    private void shoot(String name, PreferenceFragmentCompat fragment, int scroll) throws Exception {
        final String dir = dir();
        final Application context = ApplicationProvider.getApplicationContext();
        Shadows.shadowOf(context).grantPermissions(Manifest.permission.READ_CALENDAR,
            Manifest.permission.POST_NOTIFICATIONS);
        com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences(context).edit()
            .putString("key_accent_color", "11").commit();
        try (ActivityController<SettingsActivity> c = Robolectric.buildActivity(SettingsActivity.class).setup()) {
            drain();
            if (fragment != null) {
                c.get().getSupportFragmentManager().beginTransaction()
                    .replace(R.id.content_frame, fragment).commitNow();
                drain();
            }
            final View root = c.get().getWindow().getDecorView();
            if (scroll != 0) {
                final RecyclerView list = root.findViewById(androidx.preference.R.id.recycler_view);
                if (list != null) {
                    list.scrollBy(0, scroll);
                    drain();
                }
            }
            final int w = root.getWidth();
            final int h = root.getHeight();
            root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, w, h);
            final Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            root.draw(new Canvas(bmp));
            try (FileOutputStream out = new FileOutputStream(new File(dir, name))) {
                bmp.compress(Bitmap.CompressFormat.PNG, 100, out);
            }
        }
    }

    @Test
    public void mainEn() throws Exception {
        shoot("settings-main.png", null, 0);
    }

    @Test
    @Config(qualifiers = DE)
    public void mainDe() throws Exception {
        shoot("settings-main-de.png", null, 0);
    }

    @Test
    public void calendarsEn() throws Exception {
        shoot("settings-calendars.png", new CalendarsSettingsFragment(), 0);
    }

    @Test
    @Config(qualifiers = DE)
    public void calendarsDe() throws Exception {
        shoot("settings-calendars-de.png", new CalendarsSettingsFragment(), 0);
    }

    @Test
    public void backupEn() throws Exception {
        shoot("settings-backup-restore.png", new BackupRestoreFragment(), 0);
    }

    @Test
    @Config(qualifiers = DE)
    public void backupDe() throws Exception {
        shoot("settings-backup-restore-de.png", new BackupRestoreFragment(), 0);
    }

    @Test
    public void alarmsEn() throws Exception {
        shoot("settings-alarms.png", new AlarmSettingsFragment(), 0);
    }

    @Test
    @Config(qualifiers = DE)
    public void alarmsDe() throws Exception {
        shoot("settings-alarms-de.png", new AlarmSettingsFragment(), 0);
    }

    @Test
    public void alarmLogEn() throws Exception {
        shoot("settings-alarm-log.png", new AlarmLogFragment(), 0);
    }

    @Test
    @Config(qualifiers = DE)
    public void alarmLogDe() throws Exception {
        shoot("settings-alarm-log-de.png", new AlarmLogFragment(), 0);
    }

    @Test
    public void clockEn() throws Exception {
        shoot("settings-clock.png", new ClockSettingsFragment(), 5000);
    }

    @Test
    @Config(qualifiers = DE)
    public void clockDe() throws Exception {
        shoot("settings-clock-de.png", new ClockSettingsFragment(), 5000);
    }
}
