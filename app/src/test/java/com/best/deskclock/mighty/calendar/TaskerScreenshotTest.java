// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.Manifest;
import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.mighty.tasker.CalendarTasker;
import com.best.deskclock.mighty.tasker.TaskerBridgeTest;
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

/**
 * Pictures of the Tasker section of the profile editor (#77) for the README and for review.
 * Saved only when -DscreenshotDir is set, so CI skips them.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, qualifiers = "en-rUS-w360dp-h800dp-night-xhdpi")
public class TaskerScreenshotTest {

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

    private static void layout(View view, int w, int h) {
        view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, w, h);
    }

    private void shoot(String name, boolean tasker) throws Exception {
        final String dir = dir();
        final Application context = ApplicationProvider.getApplicationContext();
        Shadows.shadowOf(context).grantPermissions(Manifest.permission.READ_CALENDAR);
        // Blue, the release default, also for the night theme.
        com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences(context).edit()
            .putString("key_accent_color", "11").putString("key_night_accent_color", "11").commit();
        if (tasker) {
            TaskerBridgeTest.installTasker(context, true);
        }
        final CalendarProfile profile = new CalendarProfile();
        profile.name = "Alarms";
        profile.calendarId = 1;
        profile.calendarName = "Personal";
        profile.accountName = "Demo";
        profile.titleRegex = "^Alarm:";
        profile.offsetEnabled = true;
        profile.offsetMinutes = 10;
        profile.ringAtStart = true;
        profile.snoozeDuration = 5;
        if (tasker) {
            profile.taskerEnabled = true;
            profile.taskerTask = "Lights on";
            profile.taskerWhen = CalendarTasker.WHEN_BEFORE_START | CalendarTasker.WHEN_START;
            profile.taskerOnSnoozeRing = true;
        }
        profile.addProfile(context.getContentResolver());
        try (ActivityController<CalendarProfileEditActivity> c = Robolectric.buildActivity(
            CalendarProfileEditActivity.class, CalendarProfileEditActivity.createIntent(context, profile.id))) {
            c.get().setTheme(R.style.Theme_DeskClock);
            c.get().getTheme().applyStyle(R.style.BlueAccentColor, true);
            c.setup();
            ProfileEditTestUtil.awaitLoaded();
            drain();
            final View root = c.get().getWindow().getDecorView();
            layout(root, root.getWidth(), root.getHeight());
            final com.google.android.material.appbar.AppBarLayout bar = root.findViewById(R.id.app_bar);
            if (bar != null) {
                bar.setExpanded(false, false);
            }
            View scroll = root.findViewById(R.id.tasker_intro);
            int top = 0;
            while (!(scroll instanceof androidx.core.widget.NestedScrollView)) {
                top += scroll.getTop();
                scroll = (View) scroll.getParent();
            }
            scroll.scrollTo(0, Math.max(0, top - (tasker ? 60 : 420)));
            drain();
            layout(root, root.getWidth(), root.getHeight());
            final Bitmap bmp = Bitmap.createBitmap(root.getWidth(), root.getHeight(), Bitmap.Config.ARGB_8888);
            root.draw(new Canvas(bmp));
            try (FileOutputStream fos = new FileOutputStream(new File(dir, name))) {
                bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
            }
        }
        drain();
    }

    @Test
    public void readmeTasker() throws Exception {
        shoot("tasker-section.png", true);
    }

    @Test
    public void readmeTaskerMissing() throws Exception {
        shoot("tasker-missing.png", false);
    }

    @Test
    @Config(qualifiers = "de-w360dp-h800dp-night-xhdpi")
    public void taskerDe() throws Exception {
        shoot("tasker-section-de.png", true);
    }
}
