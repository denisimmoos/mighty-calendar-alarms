// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.Manifest;
import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.view.ViewGroup;

import androidx.preference.PreferenceCategory;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.settings.DeletedProfilesFragment;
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
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.io.FileOutputStream;
import java.util.concurrent.TimeUnit;

/** Screenshots of Settings > Deleted profiles. Runs only with -DscreenshotDir=... */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, qualifiers = "en-rGB-w411dp-h891dp-xxhdpi")
public class DeletedProfilesScreenshotTest {

    private static String dir() {
        final String d = System.getProperty("screenshotDir");
        Assume.assumeTrue(d != null);
        return d;
    }

    private static void drain() throws Exception {
        for (int i = 0; i < 4; i++) {
            CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
            com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
            ShadowLooper.idleMainLooper(500, TimeUnit.MILLISECONDS);
        }
    }

    private static void setUp(Application context) {
        Shadows.shadowOf(context).grantPermissions(Manifest.permission.READ_CALENDAR);
        DeskClockApplication.getDefaultSharedPreferences(context).edit()
            .putString("key_accent_color", "11").commit();
        Robolectric.setupContentProvider(CalendarAlarmSyncTest.FakeCalendarProvider.class,
            android.provider.CalendarContract.AUTHORITY);
        CalendarAlarmSyncTest.clearEvents();
        CalendarAlarmSyncTest.CALENDARS.put(3L, "Work");
        final long now = System.currentTimeMillis();
        final String[][] profiles = {
            {"Gym", "Personal", "Gym:", "3"},
            {"Night shift", "Work", "Shift:", "26"},
            {"Dentist", "Personal", "(?i)dentist", "200"},
            {"Work", "Work", "Alarm:", "-1"},
        };
        for (String[] p : profiles) {
            final CalendarProfile profile = new CalendarProfile();
            profile.name = p[0];
            profile.calendarId = 3;
            profile.calendarName = p[1];
            profile.accountName = "name@example.com";
            profile.titleRegex = p[2];
            profile.addProfile(context.getContentResolver());
            final long hours = Long.parseLong(p[3]);
            if (hours >= 0) {
                CalendarProfile.markDeleted(context.getContentResolver(), profile.id, now - hours * 3_600_000L);
            }
        }
    }

    /** 0 main settings, 1 deleted profiles, 2 long press bubbles, 3 clean up dialog, 4 delete dialog */
    private void shoot(String name, int scene) throws Exception {
        final Application context = ApplicationProvider.getApplicationContext();
        setUp(context);
        try (ActivityController<SettingsActivity> c = Robolectric.buildActivity(SettingsActivity.class).setup()) {
            final SettingsActivity activity = c.get();
            final View root = activity.getWindow().getDecorView();
            DeletedProfilesFragment fragment = null;
            if (scene > 0) {
                fragment = new DeletedProfilesFragment();
                activity.getSupportFragmentManager().beginTransaction()
                    .replace(R.id.content_frame, fragment).commitNow();
            }
            drain();
            if (scene == 0) {
                // Scrolled so the new entry is in view.
                final RecyclerView list = root.findViewById(androidx.preference.R.id.recycler_view);
                if (list != null) {
                    list.scrollBy(0, 400);
                    drain();
                }
            }
            View overlay = null;
            if (scene >= 2) {
                final RecyclerView list = fragment.getListView();
                list.scrollToPosition(list.getAdapter().getItemCount() - 1);
                drain();
                layout(root, root.getWidth(), root.getHeight());
                if (scene == 2 || scene == 4) {
                    View row = findRow(list, "Night shift");
                    row.performLongClick();
                    drain();
                    overlay = fragment.getBubbles().getContentView();
                    if (scene == 4) {
                        overlay.findViewById(R.id.profile_action_clone).performClick();
                        drain();
                        overlay = ShadowDialog.getLatestDialog().getWindow().getDecorView();
                    }
                } else {
                    activity.findViewById(R.id.deleted_profiles_cleanup).performClick();
                    drain();
                    overlay = ShadowDialog.getLatestDialog().getWindow().getDecorView();
                }
            }
            save(draw(root, overlay, scene == 3 || scene == 4), name);
        }
    }

    /** The settings of the deleted "Night shift", top (0) or scrolled to the Restore button (1). */
    private void shootSettings(String name, int part) throws Exception {
        final Application context = ApplicationProvider.getApplicationContext();
        setUp(context);
        long id = -1;
        for (CalendarProfile p : CalendarProfile.getDeletedProfiles(context.getContentResolver())) {
            if (p.name.equals("Night shift")) {
                id = p.id;
            }
        }
        try (ActivityController<CalendarProfileEditActivity> c = Robolectric.buildActivity(CalendarProfileEditActivity.class,
            CalendarProfileEditActivity.createDeletedIntent(context, id))) {
            c.get().setTheme(R.style.Theme_DeskClock);
            c.get().getTheme().applyStyle(R.style.BlueAccentColor, true);
            c.setup();
            ProfileEditTestUtil.awaitLoaded();
            drain();
            final View root = c.get().getWindow().getDecorView();
            if (part == 1) {
                layout(root, root.getWidth(), root.getHeight());
                final androidx.core.widget.NestedScrollView scroll = findScroll(root);
                scroll.scrollTo(0, scroll.getChildAt(0).getHeight());
                final com.google.android.material.appbar.AppBarLayout bar = findBar(root);
                if (bar != null) {
                    bar.setExpanded(false, false);
                }
                drain();
            }
            save(draw(root, null, false), name);
        }
    }

    private static androidx.core.widget.NestedScrollView findScroll(View v) {
        if (v instanceof androidx.core.widget.NestedScrollView s) {
            return s;
        }
        if (v instanceof ViewGroup g) {
            for (int i = 0; i < g.getChildCount(); i++) {
                final androidx.core.widget.NestedScrollView s = findScroll(g.getChildAt(i));
                if (s != null) {
                    return s;
                }
            }
        }
        return null;
    }

    private static com.google.android.material.appbar.AppBarLayout findBar(View v) {
        if (v instanceof com.google.android.material.appbar.AppBarLayout b) {
            return b;
        }
        if (v instanceof ViewGroup g) {
            for (int i = 0; i < g.getChildCount(); i++) {
                final com.google.android.material.appbar.AppBarLayout b = findBar(g.getChildAt(i));
                if (b != null) {
                    return b;
                }
            }
        }
        return null;
    }

    @Test
    public void viewTopEn() throws Exception {
        shootSettings("view-settings.png", 0);
    }

    @Test
    public void viewBottomEn() throws Exception {
        shootSettings("view-restore.png", 1);
    }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-xxhdpi")
    public void viewTopDe() throws Exception {
        shootSettings("view-settings-de.png", 0);
    }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-xxhdpi")
    public void viewBottomDe() throws Exception {
        shootSettings("view-restore-de.png", 1);
    }

    private static View findRow(RecyclerView list, String title) {
        for (int i = 0; i < list.getChildCount(); i++) {
            final View child = list.getChildAt(i);
            final android.widget.TextView t = child.findViewById(android.R.id.title);
            if (t != null && title.contentEquals(t.getText())) {
                return child;
            }
        }
        throw new AssertionError("no row " + title);
    }

    private static void layout(View view, int w, int h) {
        view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, w, h);
    }

    private static Bitmap draw(View root, View overlay, boolean dim) {
        final int w = root.getWidth();
        final int h = root.getHeight();
        layout(root, w, h);
        final Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        final Canvas canvas = new Canvas(bmp);
        root.draw(canvas);
        if (overlay != null) {
            if (!dim) {
                layout(overlay, w, h);
                ShadowLooper.idleMainLooper();
                layout(overlay, w, h);
                overlay.draw(canvas);
            } else {
                // A dialog: as tall as its content, in the middle of the screen.
                canvas.drawColor(0x99000000);
                final int dw = Math.round(w * 0.88f);
                for (int i = 0; i < 2; i++) {
                    overlay.measure(View.MeasureSpec.makeMeasureSpec(dw, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.AT_MOST));
                    overlay.layout(0, 0, dw, overlay.getMeasuredHeight());
                    ShadowLooper.idleMainLooper();
                }
                canvas.save();
                canvas.translate((w - dw) / 2f, (h - overlay.getMeasuredHeight()) / 2f);
                overlay.draw(canvas);
                canvas.restore();
            }
        }
        return bmp;
    }

    private static void save(Bitmap bmp, String name) throws Exception {
        try (FileOutputStream fos = new FileOutputStream(new File(dir(), name))) {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
        }
    }

    @Test
    public void settingsEn() throws Exception {
        shoot("settings.png", 0);
    }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-xxhdpi")
    public void settingsDe() throws Exception {
        shoot("settings-de.png", 0);
    }

    @Test
    public void listEn() throws Exception {
        shoot("deleted-profiles.png", 1);
    }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-xxhdpi")
    public void listDe() throws Exception {
        shoot("deleted-profiles-de.png", 1);
    }

    @Test
    public void bubblesEn() throws Exception {
        shoot("long-press.png", 2);
    }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-xxhdpi")
    public void bubblesDe() throws Exception {
        shoot("long-press-de.png", 2);
    }

    @Test
    public void cleanupEn() throws Exception {
        shoot("clean-up.png", 3);
    }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-xxhdpi")
    public void cleanupDe() throws Exception {
        shoot("clean-up-de.png", 3);
    }

    @Test
    public void deleteEn() throws Exception {
        shoot("delete-permanently.png", 4);
    }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-xxhdpi")
    public void deleteDe() throws Exception {
        shoot("delete-permanently-de.png", 4);
    }
}
