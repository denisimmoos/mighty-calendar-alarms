// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.app.Application;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.text.format.DateUtils;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.provider.CalendarProfile;
import com.google.android.material.chip.Chip;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.shape.MaterialShapeDrawable;
import com.google.android.material.shape.ShapeAppearanceModel;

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
import java.util.Calendar;

/** UI preview of the "Off until" picker. Runs only with -DscreenshotDir=... */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, qualifiers = "en-rGB-w411dp-h891dp-xxhdpi")
public class PauseUntilPreviewTest {

    private static String dir() {
        final String d = System.getProperty("screenshotDir");
        Assume.assumeTrue(d != null);
        return d;
    }

    private static int attr(Context c, int attr) {
        final TypedValue v = new TypedValue();
        c.getTheme().resolveAttribute(attr, v, true);
        return v.resourceId != 0 ? ContextCompat.getColor(c, v.resourceId) : v.data;
    }

    /** End of the pause for a preset: Monday 00:00 after this Sunday. */
    private static long untilSunday() {
        final Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        do {
            c.add(Calendar.DAY_OF_YEAR, 1);
        } while (c.get(Calendar.DAY_OF_WEEK) != Calendar.MONDAY);
        return c.getTimeInMillis();
    }

    private static String when(Context c, long t) {
        return DateUtils.formatDateTime(c, t, DateUtils.FORMAT_SHOW_WEEKDAY | DateUtils.FORMAT_ABBREV_WEEKDAY
            | DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_ABBREV_MONTH | DateUtils.FORMAT_SHOW_TIME | DateUtils.FORMAT_NO_YEAR);
    }

    private void shoot(String name, boolean sheet, boolean german) throws Exception {
        shoot(name, sheet, german, false);
    }

    private void shoot(String name, boolean sheet, boolean german, boolean hours) throws Exception {
        final Application context = ApplicationProvider.getApplicationContext();
        org.robolectric.Shadows.shadowOf(context).grantPermissions(android.Manifest.permission.READ_CALENDAR);
        final String[][] profiles = {{"Work", "Alarm:"}, {"Private", "Wecker:"}, {"Medication", "Pill"}};
        for (String[] p : profiles) {
            final CalendarProfile profile = new CalendarProfile();
            profile.name = p[0];
            profile.calendarId = 3;
            profile.calendarName = "Work";
            profile.accountName = "name@example.com";
            profile.titleRegex = p[1];
            profile.addProfile(context.getContentResolver());
        }
        final long start = System.currentTimeMillis() / 60_000L * 60_000L;
        final long end = hours ? start + 2 * 3_600_000L : untilSunday();
        try (ActivityController<androidx.appcompat.app.AppCompatActivity> controller =
                 Robolectric.buildActivity(androidx.appcompat.app.AppCompatActivity.class)) {
            final androidx.appcompat.app.AppCompatActivity activity = controller.get();
            activity.setTheme(R.style.Theme_DeskClock);
            activity.getTheme().applyStyle(R.style.BlueAccentColor, true);
            controller.setup();
            final CalendarAlarmFragment fragment = new CalendarAlarmFragment();
            activity.getSupportFragmentManager().beginTransaction()
                .add(android.R.id.content, fragment).commitNow();
            for (int i = 0; i < 5; i++) {
                CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
                com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
                ShadowLooper.idleMainLooper();
            }
            final View root = activity.getWindow().getDecorView();
            final int w = root.getWidth();
            final int h = root.getHeight();
            root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, w, h);

            // Mock: rows with fake upcoming alarms; "Work" is off until Sunday when the sheet is closed.
            final RecyclerView list = fragment.requireView().findViewById(R.id.profiles_list);
            final String[] counts = german
                ? new String[]{"4 Wecker in den nächsten 7 Tagen", "2 Wecker in den nächsten 7 Tagen", "7 Wecker in den nächsten 7 Tagen"}
                : new String[]{"4 alarms in the next 7 days", "2 alarms in the next 7 days", "7 alarms in the next 7 days"};
            final long[] next = {end + 8 * 3_600_000L, System.currentTimeMillis() / 3_600_000L * 3_600_000L + 30 * 3_600_000L,
                System.currentTimeMillis() / 3_600_000L * 3_600_000L + 9 * 3_600_000L};
            for (int i = 0; i < list.getChildCount(); i++) {
                final View row = list.getChildAt(i);
                final TextView count = row.findViewById(R.id.profile_event_count);
                final TextView nextView = row.findViewById(R.id.profile_next);
                final MaterialSwitch sw = row.findViewById(R.id.profile_switch);
                count.setText(counts[i]);
                nextView.setText(context.getString(R.string.calendar_alarm_next, when(activity, next[i])));
                if (i == 0) {
                    if (!sheet) {
                        sw.setChecked(false);
                        sw.jumpDrawablesToCurrentState();
                        count.setText(context.getString(R.string.calendar_pause_off_until, when(activity, end)));
                        count.setTextColor(attr(activity, androidx.appcompat.R.attr.colorPrimary));
                        count.setTypeface(null, android.graphics.Typeface.BOLD);
                        count.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_fab_pause, 0, 0, 0);
                        count.setCompoundDrawablePadding((int) (4 * activity.getResources().getDisplayMetrics().density));
                        count.setCompoundDrawableTintList(ColorStateList.valueOf(attr(activity, androidx.appcompat.R.attr.colorPrimary)));
                        final float d = activity.getResources().getDisplayMetrics().density;
                        final android.graphics.drawable.Drawable icon = count.getCompoundDrawablesRelative()[0];
                        icon.setBounds(0, 0, (int) (18 * d), (int) (18 * d));
                        count.setCompoundDrawablesRelative(icon, null, null, null);
                        nextView.setText(context.getString(R.string.calendar_alarm_next, when(activity, next[0])));
                        row.setAlpha(0.75f);
                    } else {
                        row.setPressed(true);
                    }
                }
            }
            root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, w, h);

            if (sheet) {
                final View scrim = new View(activity);
                scrim.setBackgroundColor(0x99000000);
                ((android.view.ViewGroup) root).addView(scrim, new android.widget.FrameLayout.LayoutParams(-1, -1));
                final View s = LayoutInflater.from(activity).inflate(R.layout.calendar_pause_sheet, null);
                final float d = activity.getResources().getDisplayMetrics().density;
                final MaterialShapeDrawable bg = new MaterialShapeDrawable(ShapeAppearanceModel.builder()
                    .setTopLeftCornerSize(28 * d).setTopRightCornerSize(28 * d).build());
                bg.setFillColor(ColorStateList.valueOf(attr(activity, com.google.android.material.R.attr.colorSurfaceContainerLow)));
                s.setBackground(bg);
                final int[][] icons = {{R.id.pause_minus, R.drawable.ic_slider_remove}, {R.id.pause_plus, R.drawable.ic_slider_add},
                    {R.id.pause_pick_date, R.drawable.ic_tab_calendar_alarm}, {R.id.pause_pick_time, R.drawable.ic_tab_clock_static}};
                for (int[] ic : icons) {
                    final com.google.android.material.button.MaterialButton b = s.findViewById(ic[0]);
                    final android.graphics.drawable.Drawable dr = androidx.appcompat.content.res.AppCompatResources.getDrawable(activity, ic[1]).mutate();
                    b.setIcon(dr);
                }
                ((TextView) s.findViewById(R.id.pause_title)).setText(german ? "„Work“ ausschalten bis…" : "Turn off “Work” until…");
                ((Chip) s.findViewById(hours ? R.id.pause_2_hours : R.id.pause_this_week)).setChecked(true);
                ((TextView) s.findViewById(R.id.pause_end_date)).setText(DateUtils.formatDateTime(activity, end,
                    DateUtils.FORMAT_SHOW_WEEKDAY | DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_ABBREV_MONTH | DateUtils.FORMAT_NO_YEAR));
                ((TextView) s.findViewById(R.id.pause_end_time)).setText(DateUtils.formatDateTime(activity, end,
                    DateUtils.FORMAT_SHOW_TIME));
                final long ms = end - start;
                final long days = ms / 86_400_000L;
                                final long mins = (ms % 3_600_000L) / 60_000L;
                final String dur = hours
                    ? (german ? (ms / 3_600_000L) + " Std." : (ms / 3_600_000L) + " h")
                    : (german ? days + " Tage, " + (ms % 86_400_000L) / 3_600_000L + " Std." : days + " days, " + (ms % 86_400_000L) / 3_600_000L + " h");
                ((TextView) s.findViewById(R.id.pause_duration)).setText(context.getString(R.string.calendar_pause_duration, dur));
                ((TextView) s.findViewById(R.id.pause_skipped)).setText(context.getResources()
                    .getQuantityString(R.plurals.calendar_pause_skipped, hours ? 1 : 4, hours ? 1 : 4, "Work"));
                ((android.view.ViewGroup) root).addView(s, new android.widget.FrameLayout.LayoutParams(-1, -2, android.view.Gravity.BOTTOM));
                ShadowLooper.idleMainLooper();
                root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
                root.layout(0, 0, w, h);
                ShadowLooper.idleMainLooper();
                root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
                root.layout(0, 0, w, h);
            }
            final Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            final Canvas canvas = new Canvas(bmp);
            root.draw(canvas);
            try (FileOutputStream fos = new FileOutputStream(new File(dir(), name))) {
                bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
            }
        }
        CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
    }

    @Test
    public void sheetEn() throws Exception {
        shoot("off-until-picker.png", true, false);
    }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-xxhdpi")
    public void sheetDe() throws Exception {
        shoot("off-until-picker-de.png", true, true);
    }

    @Test
    public void sheetHoursEn() throws Exception {
        shoot("off-until-picker-hours.png", true, false, true);
    }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-xxhdpi")
    public void sheetHoursDe() throws Exception {
        shoot("off-until-picker-hours-de.png", true, true, true);
    }

    @Test
    public void cardEn() throws Exception {
        shoot("off-until-card.png", false, false);
    }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-xxhdpi")
    public void cardDe() throws Exception {
        shoot("off-until-card-de.png", false, true);
    }
}
