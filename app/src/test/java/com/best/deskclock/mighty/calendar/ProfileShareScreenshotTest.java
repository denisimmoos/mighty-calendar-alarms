// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.Manifest;
import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.provider.CalendarContract;
import android.view.View;
import android.view.ViewGroup;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.provider.CalendarProfile;

import org.json.JSONObject;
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

/** Screenshots of Share profile and Import profile (#115). Runs only with -DscreenshotDir=... */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, qualifiers = "en-rGB-w411dp-h891dp-xxhdpi")
public class ProfileShareScreenshotTest {

    private static final String DE = "de-w411dp-h891dp-xxhdpi";

    @Test
    public void shotsEn() throws Exception {
        shoot("en");
    }

    @Test
    @Config(qualifiers = DE)
    public void shotsDe() throws Exception {
        shoot("de");
    }

    private static void shoot(String lang) throws Exception {
        final String d = System.getProperty("screenshotDir");
        Assume.assumeTrue(d != null);
        final Application context = ApplicationProvider.getApplicationContext();
        Shadows.shadowOf(context).grantPermissions(Manifest.permission.READ_CALENDAR);
        com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences(context).edit()
            .putString("key_accent_color", "11").commit();
        Robolectric.setupContentProvider(CalendarAlarmSyncTest.FakeCalendarProvider.class, CalendarContract.AUTHORITY);
        CalendarAlarmSyncTest.clearEvents();
        CalendarAlarmSyncTest.CALENDARS.put(3L, "Work account");
        CalendarProfile work = null;
        for (String[] p : new String[][]{{"Work", "^Alarm:"}, {"Dentist", "Dentist"}, {"Gym", "^Gym"}}) {
            final CalendarProfile profile = new CalendarProfile();
            profile.name = p[0];
            profile.calendarId = 3;
            profile.calendarName = "Work";
            profile.accountName = "Work account";
            profile.titleRegex = p[1];
            profile.addProfile(context.getContentResolver());
            if (work == null) {
                work = profile;
            }
        }
        try (ActivityController<AppCompatActivity> c = Robolectric.buildActivity(AppCompatActivity.class)) {
            c.get().setTheme(R.style.Theme_DeskClock);
            c.get().getTheme().applyStyle(R.style.BlueAccentColor, true);
            c.setup();
            final AppCompatActivity activity = c.get();
            final CalendarAlarmFragment fragment = new CalendarAlarmFragment();
            activity.getSupportFragmentManager().beginTransaction().add(android.R.id.content, fragment).commitNow();
            final com.google.android.material.floatingactionbutton.FloatingActionButton fab =
                new com.google.android.material.floatingactionbutton.FloatingActionButton(
                    new android.view.ContextThemeWrapper(activity, R.style.FloatingActionButton));
            final float density = activity.getResources().getDisplayMetrics().density;
            fab.setCustomSize(Math.round(75 * density));
            fab.setScaleType(android.widget.ImageView.ScaleType.CENTER);
            fab.setShapeAppearanceModel(com.google.android.material.shape.ShapeAppearanceModel.builder()
                .setAllCornerSizes(com.google.android.material.shape.ShapeAppearanceModel.PILL).build());
            final android.widget.FrameLayout.LayoutParams params = new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.Gravity.BOTTOM | android.view.Gravity.CENTER_HORIZONTAL);
            params.bottomMargin = Math.round(40 * density);
            ((ViewGroup) activity.findViewById(android.R.id.content)).addView(fab, params);
            fragment.onUpdateFab(fab);
            drain();
            final View root = activity.getWindow().getDecorView();
            layout(root, root.getWidth(), root.getHeight());
            drain();
            layout(root, root.getWidth(), root.getHeight());

            // 1: long press on a profile.
            final RecyclerView list = root.findViewById(R.id.profiles_list);
            list.getChildAt(0).performLongClick();
            drain();
            save(drawWithOverlay(root, fragment.getActionBubbles().getContentView()), d, "1-share-bubble-" + lang + ".png");
            fragment.getActionBubbles().dismiss();

            // 2: Share profile asks Send or Save as file.
            fragment.getShare().share(work);
            drain();
            save(drawWithDialog(root, ShadowDialog.getLatestDialog().getWindow().getDecorView()), d,
                "2-share-dialog-" + lang + ".png");
            ShadowDialog.getLatestDialog().dismiss();

            // 3: long press on +.
            fab.performLongClick();
            drain();
            save(drawWithOverlay(root, fragment.getFabBubbles().getContentView()), d, "3-import-bubble-" + lang + ".png");
            fragment.getFabBubbles().dismiss();

            // 4: a profile of the same name exists.
            final JSONObject imported = ProfileFile.parse(ProfileFile.toText(context, work));
            fragment.getShare().askOverwrite(imported, work);
            drain();
            save(drawWithDialog(root, ShadowDialog.getLatestDialog().getWindow().getDecorView()), d,
                "4-same-name-" + lang + ".png");
        }
    }

    private static void drain() throws Exception {
        for (int i = 0; i < 4; i++) {
            CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
            com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
            ShadowLooper.idleMainLooper();
        }
    }

    private static Bitmap drawWithOverlay(View root, View overlay) {
        final int w = root.getWidth();
        final int h = root.getHeight();
        final Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        final Canvas canvas = new Canvas(bmp);
        root.draw(canvas);
        layout(overlay, w, h);
        ShadowLooper.idleMainLooper();
        layout(overlay, w, h);
        overlay.draw(canvas);
        return bmp;
    }

    private static Bitmap drawWithDialog(View root, View dialog) {
        final int w = root.getWidth();
        final int h = root.getHeight();
        final Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        final Canvas canvas = new Canvas(bmp);
        root.draw(canvas);
        canvas.drawColor(0x99000000);
        final int dw = Math.round(w * 0.88f);
        for (int i = 0; i < 2; i++) {
            dialog.measure(View.MeasureSpec.makeMeasureSpec(dw, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(Math.round(h * 0.9f), View.MeasureSpec.AT_MOST));
            dialog.layout(0, 0, dw, dialog.getMeasuredHeight());
            ShadowLooper.idleMainLooper();
        }
        canvas.save();
        canvas.translate((w - dw) / 2f, (h - dialog.getMeasuredHeight()) / 2f);
        dialog.draw(canvas);
        canvas.restore();
        return bmp;
    }

    private static void layout(View view, int w, int h) {
        view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, w, h);
    }

    private static void save(Bitmap bmp, String dir, String name) throws Exception {
        new File(dir).mkdirs();
        try (FileOutputStream fos = new FileOutputStream(new File(dir, name))) {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
        }
    }
}
