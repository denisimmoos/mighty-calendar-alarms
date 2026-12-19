// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Bundle;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.RemoteViews;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.mighty.stats.DeviceStats;
import com.best.deskclock.widgets.NextAlarmAppWidgetProvider;
import com.best.deskclock.widgets.TodayWidgetScreenshots;

import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.util.concurrent.TimeUnit;

/**
 * Images of the empty widgets with statistics (#113) at small and large sizes, to check that
 * nothing is cut off. Runs only with -DscreenshotDir=...
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, qualifiers = "w411dp-h891dp-night-xxhdpi")
public class WidgetStatsScreenshotTest {

    private static final long DAY = TimeUnit.DAYS.toMillis(1);
    private final Context context = ApplicationProvider.getApplicationContext();

    private static String dir() {
        final String d = System.getProperty("screenshotDir");
        Assume.assumeTrue(d != null);
        new File(d).mkdirs();
        return d;
    }

    private void log(String type, long time, String profile, int seconds) {
        final CalendarAlarmLog.Entry e = new CalendarAlarmLog.Entry();
        e.type = type;
        e.time = time;
        e.title = "Stand-up";
        e.profileId = profile.equals("Work") ? 1 : 2;
        e.profileName = profile;
        e.eventKey = "k" + time;
        e.rangSeconds = seconds;
        CalendarAlarmLog.insert(context, e);
    }

    @Before
    public void setUp() {
        dir();
        final long now = System.currentTimeMillis();
        final long today = TodayAlarms.startOfDay(now);
        for (int day = 1; day <= 7; day++) {
            log(CalendarAlarmLog.RANG, today - day * DAY + 7 * 3600_000L, "Work", 0);
            log(CalendarAlarmLog.DISMISSED, today - day * DAY + 7 * 3600_000L + 80_000, "Work", 80);
            log(CalendarAlarmLog.RANG, today - day * DAY + 13 * 3600_000L, day % 2 == 0 ? "Work" : "Home", 0);
        }
        log(CalendarAlarmLog.SNOOZED, today - 2 * DAY + 7 * 3600_000L, "Work", 30);
        log(CalendarAlarmLog.SNOOZED, today - 3 * DAY + 7 * 3600_000L, "Work", 30);
        log(CalendarAlarmLog.SNOOZED, today - 5 * DAY + 7 * 3600_000L, "Work", 30);
        DeskClockApplication.getDeviceSharedPreferences(context, "device_stats").edit().clear().commit();
        for (int i = 0; i < 40; i++) {
            DeviceStats.onAlarmFired(context);
        }
        DeskClockApplication.getDefaultSharedPreferences(context).edit()
            .putLong(CalendarAlarmSync.KEY_LAST_CHECK, now - 600_000L).apply();
    }

    private void save(View view, int widthDp, int heightDp, String name) throws Exception {
        final float density = context.getResources().getDisplayMetrics().density;
        final int w = (int) (widthDp * density);
        final int h = (int) (heightDp * density);
        final FrameLayout parent = new FrameLayout(context);
        parent.setBackgroundColor(0xFF3A4A5A);
        parent.addView(view, new FrameLayout.LayoutParams(w, h));
        parent.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        parent.layout(0, 0, w, h);
        final Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        parent.draw(new Canvas(bmp));
        try (FileOutputStream out = new FileOutputStream(new File(dir(), name))) {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    private void today(String lang, String state, int widthDp, int heightDp) throws Exception {
        final long now = System.currentTimeMillis();
        final boolean upcoming = !state.equals("today");
        final WidgetStats.Today stats = WidgetStats.forToday(context, now, upcoming, state.equals("over"));
        save(TodayWidgetScreenshots.widgetWithStats(context, stats, upcoming, widthDp, heightDp), widthDp, heightDp,
            "today-" + state + "-" + widthDp + "x" + heightDp + "-" + lang + ".png");
    }

    private void statsScreen(String lang, int widthDp, int heightDp) throws Exception {
        save(TodayWidgetScreenshots.statsScreen(context, WidgetStats.forStatsScreen(context, System.currentTimeMillis()),
            widthDp, heightDp), widthDp, heightDp, "stats-" + widthDp + "x" + heightDp + "-" + lang + ".png");
    }

    private void next(String lang, int widthDp, int heightDp) throws Exception {
        final Bundle options = new Bundle();
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, widthDp);
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, widthDp);
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, heightDp);
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, heightDp);
        final java.lang.reflect.Method build = com.best.deskclock.widgets.BaseDigitalAppWidgetProvider.class
            .getDeclaredMethod("buildRemoteViewsForOrientation", Context.class, AppWidgetManager.class,
                int.class, Bundle.class, boolean.class, java.util.List.class);
        build.setAccessible(true);
        final RemoteViews rv = (RemoteViews) build.invoke(new NextAlarmAppWidgetProvider(), context,
            AppWidgetManager.getInstance(context), 1, options, true, new java.util.ArrayList<>());
        save(rv.apply(context, new FrameLayout(context)), widthDp, heightDp,
            "next-" + widthDp + "x" + heightDp + "-" + lang + ".png");
    }

    private void all(String lang) throws Exception {
        for (int[] size : new int[][]{{180, 200}, {250, 180}, {340, 260}}) {
            today(lang, "today", size[0], size[1]);
            today(lang, "upcoming", size[0], size[1]);
            today(lang, "over", size[0], size[1]);
            statsScreen(lang, size[0], size[1]);
        }
        for (int[] size : new int[][]{{110, 50}, {180, 70}, {250, 110}, {340, 120}}) {
            next(lang, size[0], size[1]);
        }
    }

    @Test
    public void english() throws Exception {
        all("en");
    }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-night-xxhdpi")
    public void german() throws Exception {
        all("de");
    }
}
