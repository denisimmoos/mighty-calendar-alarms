// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.Manifest;
import android.app.Application;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.PowerManager;
import android.provider.CalendarContract;
import android.provider.Settings;
import android.view.View;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.mighty.mute.GlobalMuteController;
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
import java.util.Calendar;

/**
 * The README's Calendar tab and profile editor: 720x1600, dark, demo data.
 * Saved only with -DscreenshotDir, so CI skips them.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, qualifiers = "en-rUS-w360dp-h800dp-night-xhdpi")
public class ReadmeScreenshotTest {

    private final Application mContext = ApplicationProvider.getApplicationContext();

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

    private static void layout(View root) {
        root.measure(View.MeasureSpec.makeMeasureSpec(root.getWidth(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(root.getHeight(), View.MeasureSpec.EXACTLY));
        root.layout(0, 0, root.getWidth(), root.getHeight());
    }

    private static void save(View root, String name) throws Exception {
        layout(root);
        final Bitmap bmp = Bitmap.createBitmap(root.getWidth(), root.getHeight(), Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(bmp));
        try (FileOutputStream fos = new FileOutputStream(new File(dir(), name))) {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
        }
    }

    /** Three demo profiles on the calendars Personal and Work, nothing that warns. */
    private CalendarProfile setUp() throws Exception {
        dir();
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.READ_CALENDAR,
            Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.USE_FULL_SCREEN_INTENT);
        com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences(mContext).edit()
            .putString("key_accent_color", "11").putString("key_night_accent_color", "11").commit();
        Shadows.shadowOf((PowerManager) mContext.getSystemService(Context.POWER_SERVICE))
            .setIgnoringBatteryOptimizations(mContext.getPackageName(), true);
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(true);
        Shadows.shadowOf((android.app.NotificationManager) mContext.getSystemService(Context.NOTIFICATION_SERVICE))
            .setNotificationsEnabled(true);
        Settings.System.putString(mContext.getContentResolver(), Settings.System.ALARM_ALERT,
            "content://media/internal/audio/media/1");
        Robolectric.setupContentProvider(CalendarAlarmSyncTest.FakeCalendarProvider.class, CalendarContract.AUTHORITY);
        CalendarAlarmSyncTest.clearEvents();
        CalendarAlarmSyncTest.CALENDARS.put(1L, "Demo");
        CalendarAlarmSyncTest.CALENDAR_NAMES.put(1L, "Personal");
        CalendarAlarmSyncTest.CALENDARS.put(2L, "Demo");
        CalendarAlarmSyncTest.CALENDAR_NAMES.put(2L, "Work");
        final String[][] profiles = {
            {"Alarms", "^Alarm:", "1", "Personal"},
            {"Stand-up", "^Stand-up$", "2", "Work"},
            {"Meetings", "^Meeting:", "2", "Work"},
        };
        CalendarProfile first = null;
        for (String[] p : profiles) {
            final CalendarProfile profile = new CalendarProfile();
            profile.name = p[0];
            profile.titleRegex = p[1];
            profile.calendarId = Long.parseLong(p[2]);
            profile.calendarName = p[3];
            profile.accountName = "Demo";
            profile.addProfile(mContext.getContentResolver());
            if (first == null) {
                first = profile;
            }
        }
        final Calendar c = Calendar.getInstance();
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        int id = 1;
        for (int day = 1; day <= 6; day++) {
            c.add(Calendar.DAY_OF_YEAR, 1);
            c.set(Calendar.HOUR_OF_DAY, 7);
            if (day % 2 == 1) {
                CalendarAlarmSyncTest.addEvent(id++, 1, c.getTimeInMillis(), "Alarm: Wake up");
            }
            if (day <= 5) {
                c.set(Calendar.HOUR_OF_DAY, 9);
                CalendarAlarmSyncTest.addEvent(id++, 2, c.getTimeInMillis(), "Stand-up");
            }
            if (day % 3 == 1) {
                c.set(Calendar.HOUR_OF_DAY, 10);
                c.set(Calendar.MINUTE, 30);
                CalendarAlarmSyncTest.addEvent(id++, 2, c.getTimeInMillis(), "Meeting: Team call");
                c.set(Calendar.MINUTE, 0);
            }
        }
        CalendarAlarmSync.syncAll(mContext);
        drain();
        return first;
    }

    @Test
    public void readmeCalendarTab() throws Exception {
        setUp();
        GlobalMuteController.disable(mContext);
        GlobalMuteController.disableOff(mContext);
        final com.best.deskclock.DeskClock activity = QuietTimeTest.openCalendarTab(mContext);
        drain();
        ShadowLooper.idleMainLooper(500, java.util.concurrent.TimeUnit.MILLISECONDS);
        // Robolectric can't allow full screen notifications, so the permission warning would show.
        final androidx.appcompat.widget.Toolbar toolbar = activity.findViewById(R.id.toolbar);
        toolbar.getMenu().removeItem(android.view.Menu.FIRST);
        drain();
        save(activity.getWindow().getDecorView(), "readme-calendar-tab.png");
        drain();
    }

    @Test
    public void readmeEditor() throws Exception {
        final CalendarProfile profile = setUp();
        try (ActivityController<CalendarProfileEditActivity> c = Robolectric.buildActivity(
                CalendarProfileEditActivity.class, CalendarProfileEditActivity.createIntent(mContext, profile.id))) {
            c.get().setTheme(R.style.Theme_DeskClock);
            c.get().getTheme().applyStyle(R.style.BlueAccentColor, true);
            c.setup();
            ProfileEditTestUtil.awaitLoaded();
            drain();
            save(c.get().getWindow().getDecorView(), "readme-editor.png");
        }
        drain();
    }
}
