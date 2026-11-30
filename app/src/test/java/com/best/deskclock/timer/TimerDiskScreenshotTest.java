// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.timer;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.DeskClock;
import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.Timer;
import com.best.deskclock.uidata.UiDataModel;

import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.io.FileOutputStream;

/** Renders the Timer tab for review. Runs only with -DscreenshotDir=... */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, qualifiers = "w411dp-h891dp-xxhdpi")
public class TimerDiskScreenshotTest {

    private static String dir() {
        final String d = System.getProperty("screenshotDir");
        Assume.assumeTrue(d != null);
        return d;
    }

    private void shoot(String style, String name) throws Exception {
        final String out = dir();
        final Application context = ApplicationProvider.getApplicationContext();
        DeskClockApplication.getDefaultSharedPreferences(context).edit()
            .putString("key_timer_style", style)
            .putBoolean("key_display_low_alarm_volume_warning", false)
            .putBoolean("key_timer_disk_vibrate_every_minute", true)
            .putString("key_timer_disk_vibrate_count", "left").commit();
        for (Timer t : new java.util.ArrayList<>(DataModel.getDataModel().getTimers())) {
            DataModel.getDataModel().removeTimer(t);
        }
        try (ActivityController<androidx.fragment.app.FragmentActivity> c =
                 Robolectric.buildActivity(androidx.fragment.app.FragmentActivity.class)) {
            c.get().setTheme(com.best.deskclock.R.style.Theme_DeskClock);
            c.setup();
            final DataModel model = DataModel.getDataModel();
            Timer a = model.addTimer(25 * 60_000L, "Tea", "60", false);
            Timer b = model.addTimer(45 * 60_000L, "Pasta", "60", false);
            Timer d = model.addTimer(90 * 60_000L, "Bread", "60", false);
            model.startTimer(a);
            new TimerDiskVibrationChoice(true, true, true, true).save(
                DeskClockApplication.getDefaultSharedPreferences(context), a.getId());
            ShadowLooper.idleMainLooper(7 * 60_000L + 18_000L, java.util.concurrent.TimeUnit.MILLISECONDS);
            model.pauseTimer(model.getTimer(a.getId()));
            model.startTimer(d);
            UiDataModel.getUiDataModel().setSelectedTab(UiDataModel.Tab.TIMERS);
            c.get().getSupportFragmentManager().beginTransaction()
                .add(android.R.id.content, new TimerFragment()).commitNow();
            ShadowLooper.idleMainLooper(2000, java.util.concurrent.TimeUnit.MILLISECONDS);
            save(c.get().getWindow().getDecorView(), out, name);
        }
    }

    private static void save(View root, String out, String name) throws Exception {
        {
            root.measure(View.MeasureSpec.makeMeasureSpec(root.getWidth(), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(root.getHeight(), View.MeasureSpec.EXACTLY));
            root.layout(0, 0, root.getWidth(), root.getHeight());
            final Bitmap bmp = Bitmap.createBitmap(root.getWidth(), root.getHeight(), Bitmap.Config.ARGB_8888);
            root.draw(new Canvas(bmp));
            try (FileOutputStream fos = new FileOutputStream(new File(out, name))) {
                bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
            }
        }
    }

    private void settings(String name) throws Exception {
        final String out = dir();
        final Application context = ApplicationProvider.getApplicationContext();
        DeskClockApplication.getDefaultSharedPreferences(context).edit()
            .putString("key_timer_style", "disk")
            .putBoolean("key_timer_disk_vibrate_every_minute", true).commit();
        try (ActivityController<com.best.deskclock.settings.SettingsActivity> c =
                 Robolectric.buildActivity(com.best.deskclock.settings.SettingsActivity.class).setup()) {
            c.get().getSupportFragmentManager().beginTransaction()
                .replace(com.best.deskclock.R.id.content_frame,
                    new com.best.deskclock.settings.TimerSettingsFragment()).commitNow();
            ShadowLooper.idleMainLooper(1000, java.util.concurrent.TimeUnit.MILLISECONDS);
            save(c.get().getWindow().getDecorView(), out, name);
        }
    }

    @Test
    public void settingsEn() throws Exception {
        settings("settings-timer-style.png");
    }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-xxhdpi")
    public void settingsDe() throws Exception {
        settings("settings-timer-style-de.png");
    }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-xxhdpi")
    public void diskDe() throws Exception {
        shoot("disk", "timer-disk-de.png");
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-night-xxhdpi")
    public void diskDark() throws Exception {
        shoot("disk", "timer-disk-dark.png");
    }

    @Test
    public void disk() throws Exception {
        shoot("disk", "timer-disk.png");
    }

    @Test
    public void digital() throws Exception {
        shoot("digital", "timer-digital.png");
    }

    @Test
    public void ring() throws Exception {
        shoot("ring", "timer-ring.png");
    }
}
