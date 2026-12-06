// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;

import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;
import com.best.deskclock.settings.SettingsActivity;
import com.best.deskclock.settings.WifiSettingsFragment;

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
import java.util.concurrent.TimeUnit;

/** Screenshots of Settings > Wi-Fi. Runs only with -DscreenshotDir=... */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, qualifiers = "en-rGB-w411dp-h891dp-xxhdpi")
public class WifiSettingsScreenshotTest {

    private static String dir() {
        final String d = System.getProperty("screenshotDir");
        Assume.assumeTrue(d != null);
        return d;
    }

    private static void drain() throws Exception {
        for (int i = 0; i < 4; i++) {
            com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
            ShadowLooper.idleMainLooper(500, TimeUnit.MILLISECONDS);
        }
    }

    /** submenu false: the main settings scrolled to the end; true: Settings > Wi-Fi. */
    private void shoot(String name, boolean submenu) throws Exception {
        final String dir = dir();
        final Application context = ApplicationProvider.getApplicationContext();
        DeskClockApplication.getDefaultSharedPreferences(context).edit()
            .putString("key_accent_color", "11").commit();
        try (ActivityController<SettingsActivity> c = Robolectric.buildActivity(SettingsActivity.class).setup()) {
            final SettingsActivity activity = c.get();
            final View root = activity.getWindow().getDecorView();
            if (submenu) {
                activity.getSupportFragmentManager().beginTransaction()
                    .replace(R.id.content_frame, new WifiSettingsFragment()).commitNow();
            }
            drain();
            if (!submenu) {
                final RecyclerView list = root.findViewById(androidx.preference.R.id.recycler_view);
                if (list != null) {
                    list.scrollBy(0, 2000);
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
            try (FileOutputStream fos = new FileOutputStream(new File(dir, name))) {
                bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
            }
        }
    }

    @Test
    public void mainSettings() throws Exception {
        shoot("wifi-main-settings.png", false);
    }

    @Test
    @Config(qualifiers = "en-rGB-w411dp-h1300dp-xxhdpi")
    public void wifiSubmenu() throws Exception {
        shoot("wifi-submenu.png", true);
    }

    @Test
    @Config(qualifiers = "de-rDE-w411dp-h891dp-xxhdpi")
    public void mainSettingsGerman() throws Exception {
        shoot("wifi-main-settings-de.png", false);
    }

    @Test
    @Config(qualifiers = "de-rDE-w411dp-h1300dp-xxhdpi")
    public void wifiSubmenuGerman() throws Exception {
        shoot("wifi-submenu-de.png", true);
    }
}
