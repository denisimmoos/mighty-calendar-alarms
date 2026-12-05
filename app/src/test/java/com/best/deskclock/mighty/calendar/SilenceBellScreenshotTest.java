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

/** Screenshots of the bell on the profile cards (#36). Runs only with -DscreenshotDir=... */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, qualifiers = "en-rGB-w411dp-h891dp-xxhdpi")
public class SilenceBellScreenshotTest {

    private static final long HOUR = 3_600_000L;

    /** README screenshots: demo names (no e-mail address), like the other README images. */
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

    private static long hoursFromNow(int hours) {
        final Calendar c = Calendar.getInstance();
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        c.add(Calendar.HOUR_OF_DAY, hours);
        return c.getTimeInMillis();
    }

    /** Three profiles; "Work" has alarms every morning at 08:00. */
    private CalendarProfile setUp(Application context, int scene) throws Exception {
        final boolean paused = scene == 1 || scene == 2;
        Shadows.shadowOf(context).grantPermissions(Manifest.permission.READ_CALENDAR);
        // Release colors.
        com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences(context).edit()
            .putString("key_accent_color", "11").commit();
        Robolectric.setupContentProvider(CalendarAlarmSyncTest.FakeCalendarProvider.class, CalendarContract.AUTHORITY);
        CalendarAlarmSyncTest.clearEvents();
        CalendarAlarmSyncTest.CALENDARS.put(3L, "name@example.com");
        CalendarProfile work = null;
        for (String[] p : mReadme
            ? new String[][]{{"Work", "^Alarm:"}, {"Private", "^Stand-up"}, {"Medication", "^Meeting:"}}
            : new String[][]{{"Work", "Alarm:"}, {"Private", "Wecker:"}, {"Medication", "Pill"}}) {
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
        CalendarAlarmSyncTest.addEvent(20, 3, hoursFromNow(30) + 17 * 60_000L, mReadme ? "Stand-up" : "Wecker: Yoga");
        CalendarAlarmSyncTest.addEvent(21, 3, hoursFromNow(5), mReadme ? "Meeting: Review" : "Pill");
        CalendarAlarmSyncTest.addEvent(22, 3, hoursFromNow(29), mReadme ? "Meeting: Planning" : "Pill");
        CalendarAlarmSync.syncAll(context);
        if (paused) {
            // Work silent until Saturday, Private silent until the bell is tapped, Medication
            // vibrates only (no sound: the bell is grayed out).
            final android.content.ContentResolver cr = context.getContentResolver();
            for (CalendarProfile p : CalendarProfile.getProfiles(cr)) {
                if (p.name.equals("Work")) {
                    p.silentUntil = CalendarProfilePause.workWeeks(System.currentTimeMillis(), 1);
                } else if (p.name.equals("Private")) {
                    p.silentUntil = CalendarProfile.SILENT_FOREVER;
                } else {
                    p.vibrateOnly = true;
                }
                p.updateProfile(cr);
            }
            CalendarAlarmSync.syncAll(context);
        }
        if (scene == 4) {
            // README: Alarms silent until Monday, Stand-up vibrates only near the office,
            // Meetings vibrates near home and flashes near the office.
            final android.content.ContentResolver cr = context.getContentResolver();
            final String office = CalendarWifi.toJson(java.util.List.of(new CalendarWifi.Network("Office-WLAN", "")));
            final String home = CalendarWifi.toJson(java.util.List.of(new CalendarWifi.Network("Home", "")));
            for (CalendarProfile p : CalendarProfile.getProfiles(cr)) {
                if (p.name.equals("Work")) {
                    p.silentUntil = CalendarProfilePause.workWeeks(System.currentTimeMillis(), 1);
                } else if (p.name.equals("Private")) {
                    p.vibrateWifi = true;
                    p.vibrateWifiNetworks = office;
                } else {
                    p.vibrateWifi = p.flashWifi = true;
                    p.vibrateWifiNetworks = home;
                    p.flashWifiNetworks = office;
                }
                p.updateProfile(cr);
            }
        }
        if (mReadme) {
            final android.content.ContentResolver cr = context.getContentResolver();
            CalendarAlarmSyncTest.CALENDARS.put(3L, "Demo");
            CalendarAlarmSyncTest.CALENDAR_NAMES.put(3L, "Work");
            for (CalendarProfile p : CalendarProfile.getProfiles(cr)) {
                p.accountName = "Demo";
                p.calendarName = "Work";
                switch (p.name) {
                    case "Work" -> p.name = "Alarms";
                    case "Private" -> p.name = "Stand-up";
                    default -> p.name = "Meetings";
                }
                p.updateProfile(cr);
            }
        }
        if (scene == 3) {
            // #35 on the cards: Work vibrates and flashes near Office, Private only vibrates
            // near Home, Medication flashes near Office and vibrates near Home.
            final android.content.ContentResolver cr = context.getContentResolver();
            final String office = CalendarWifi.toJson(java.util.List.of(new CalendarWifi.Network("Office-WLAN", "")));
            final String home = CalendarWifi.toJson(java.util.List.of(new CalendarWifi.Network("Home", "")));
            for (CalendarProfile p : CalendarProfile.getProfiles(cr)) {
                if (p.name.equals("Work")) {
                    p.vibrateWifi = p.flashWifi = true;
                    p.vibrateWifiNetworks = p.flashWifiNetworks = office;
                } else if (p.name.equals("Private")) {
                    p.vibrateWifi = true;
                    p.vibrateWifiNetworks = home;
                } else {
                    p.vibrateWifi = p.flashWifi = true;
                    p.vibrateWifiNetworks = home;
                    p.flashWifiNetworks = office;
                }
                p.updateProfile(cr);
            }
        }
        return work;
    }

    private void shoot(String name, int scene) throws Exception {
        final Application context = ApplicationProvider.getApplicationContext();
        final CalendarProfile work = setUp(context, scene);
        try (ActivityController<androidx.appcompat.app.AppCompatActivity> controller =
                 Robolectric.buildActivity(androidx.appcompat.app.AppCompatActivity.class)) {
            final androidx.appcompat.app.AppCompatActivity activity = controller.get();
            activity.setTheme(R.style.Theme_DeskClock);
            activity.getTheme().applyStyle(R.style.BlueAccentColor, true);
            controller.setup();
            final View root = activity.getWindow().getDecorView();
            final int w = root.getWidth();
            final int h = root.getHeight();
            final CalendarAlarmFragment fragment = new CalendarAlarmFragment();
            activity.getSupportFragmentManager().beginTransaction().add(android.R.id.content, fragment).commitNow();
            drain();
            layout(root, w, h);
            View sheet = null;
            if (scene == 2) {
                final RecyclerView list = fragment.requireView().findViewById(R.id.profiles_list);
                list.getChildAt(0).findViewById(R.id.profile_bell).performLongClick();
                drain();
                sheet = fragment.getPauseSheet().getDialog().getWindow().getDecorView();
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
    public void bellsEn() throws Exception {
        shoot("bell-cards.png", 0);
    }

    @Test
    public void silentEn() throws Exception {
        shoot("bell-silent-cards.png", 1);
    }

    @Test
    public void quietCardsEn() throws Exception {
        shoot("wifi-quiet-cards.png", 3);
    }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-xxhdpi")
    public void quietCardsDe() throws Exception {
        shoot("wifi-quiet-cards-de.png", 3);
    }

    @Test
    @Config(qualifiers = "en-rUS-w360dp-h800dp-night-xhdpi")
    public void readmeCards() throws Exception {
        mReadme = true;
        shoot("readme-silent-wifi-cards.png", 4);
    }

    @Test
    @Config(qualifiers = "en-rUS-w360dp-h800dp-night-xhdpi")
    public void readmeSheet() throws Exception {
        mReadme = true;
        shoot("readme-silence-sheet.png", 2);
    }

    @Test
    @Config(qualifiers = "en-rUS-w360dp-h800dp-night-xhdpi")
    public void readmeEditor() throws Exception {
        mReadme = true;
        shootEditor("readme-wifi-sound-editor.png");
    }

    @Test
    public void sheetEn() throws Exception {
        shoot("bell-silence-sheet.png", 2);
    }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-xxhdpi")
    public void silentDe() throws Exception {
        shoot("bell-silent-cards-de.png", 1);
    }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-xxhdpi")
    public void sheetDe() throws Exception {
        shoot("bell-silence-sheet-de.png", 2);
    }

    /** #35: the sound section of the profile screen with both Wi-Fi options on. */
    private void shootEditor(String name) throws Exception {
        final Application context = ApplicationProvider.getApplicationContext();
        final CalendarProfile work = CalendarProfile.getProfile(context.getContentResolver(), setUp(context, 0).id);
        work.vibrateWifi = true;
        work.vibrateWifiNetworks = CalendarWifi.toJson(java.util.List.of(new CalendarWifi.Network("Office-WLAN", "")));
        work.flashWifi = true;
        work.flashWifiNetworks = CalendarWifi.toJson(java.util.List.of(
            new CalendarWifi.Network("Library", ""), new CalendarWifi.Network("", "AA:BB:CC:DD:EE:FF")));
        work.updateProfile(context.getContentResolver());
        try (ActivityController<CalendarProfileEditActivity> c = Robolectric.buildActivity(
            CalendarProfileEditActivity.class, CalendarProfileEditActivity.createIntent(context, work.id))) {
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
            final View target = root.findViewById(R.id.wifi_switch);
            View scroll = target;
            int top = 0;
            while (!(scroll instanceof androidx.core.widget.NestedScrollView)) {
                top += scroll.getTop();
                scroll = (View) scroll.getParent();
            }
            scroll.scrollTo(0, Math.max(0, top - (mReadme ? 110 : 150)));
            drain();
            save(draw(root, null), name);
        }
    }

    @Test
    public void wifiSoundEditorEn() throws Exception {
        shootEditor("wifi-sound-editor.png");
    }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-xxhdpi")
    public void wifiSoundEditorDe() throws Exception {
        shootEditor("wifi-sound-editor-de.png");
    }
}
