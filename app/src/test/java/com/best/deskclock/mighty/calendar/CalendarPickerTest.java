// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.Application;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.net.Uri;
import android.provider.CalendarContract;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ListAdapter;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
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
import java.util.ArrayList;
import java.util.List;

/** The calendar picker, grouped by account with the source of each (Denis 2026-11-30). */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, qualifiers = "en-rGB-w411dp-h891dp-xxhdpi")
public class CalendarPickerTest {

    /** id, account, type, name, color, access level. */
    static final Object[][] CALENDARS = {
        {1L, "name@gmail.com", "com.google", "name@gmail.com", 0xFF4285F4, 700},
        {2L, "name@gmail.com", "com.google", "Family", 0xFF33B679, 700},
        {3L, "name@gmail.com", "com.google", "Holidays in Switzerland", 0xFF0B8043, 200},
        {8L, "name@gmail.com", "com.google", "Birthdays", 0xFFF6BF26, 200},
        {9L, "name@gmail.com", "com.google", "Shifts", 0xFF039BE5, 700},
        {10L, "name@gmail.com", "com.google", "Sports", 0xFF7986CB, 700},
        {11L, "name@gmail.com", "com.google", "Waste collection", 0xFF795548, 700},
        {12L, "other@gmail.com", "com.google", "other@gmail.com", 0xFFD50000, 700},
        {4L, "name@company.example", "com.microsoft.exchange", "Calendar", 0xFFF4511E, 700},
        {5L, "name@company.example", "com.microsoft.exchange", "Team meetings", 0xFFE67C73, 700},
        {6L, "name@posteo.example", "bitfire.at.davdroid", "Personal", 0xFF8E24AA, 700},
        {7L, "Phone", CalendarContract.ACCOUNT_TYPE_LOCAL, "My calendar", 0xFF616161, 700},
    };

    /** Only the calendars. */
    public static final class Provider extends ContentProvider {
        @Override
        public boolean onCreate() {
            return true;
        }

        @Override
        public Cursor query(@NonNull Uri uri, String[] projection, String selection, String[] args, String sort) {
            final MatrixCursor cursor = new MatrixCursor(projection);
            final List<String> columns = List.of(CalendarContract.Calendars._ID, CalendarContract.Calendars.ACCOUNT_NAME,
                CalendarContract.Calendars.ACCOUNT_TYPE, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
                CalendarContract.Calendars.CALENDAR_COLOR, CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL);
            for (Object[] calendar : CALENDARS) {
                final Object[] row = new Object[projection.length];
                for (int i = 0; i < projection.length; i++) {
                    final int column = columns.indexOf(projection[i]);
                    row[i] = column < 0 ? null : calendar[column];
                }
                cursor.addRow(row);
            }
            return cursor;
        }

        @Override
        public String getType(@NonNull Uri uri) {
            return null;
        }

        @Override
        public Uri insert(@NonNull Uri uri, ContentValues values) {
            return null;
        }

        @Override
        public int delete(@NonNull Uri uri, String selection, String[] args) {
            return 0;
        }

        @Override
        public int update(@NonNull Uri uri, ContentValues values, String selection, String[] args) {
            return 0;
        }
    }

    private static List<DeviceCalendars.CalendarInfo> calendars(Application context) {
        Shadows.shadowOf(context).grantPermissions(Manifest.permission.READ_CALENDAR);
        Robolectric.setupContentProvider(Provider.class, CalendarContract.AUTHORITY);
        return DeviceCalendars.getCalendars(context);
    }

    private static String text(View row, int id) {
        final TextView view = row.findViewById(id);
        return view.getVisibility() == View.VISIBLE ? view.getText().toString() : "";
    }

    @Test
    public void groupsByAccountWithSource() {
        final Application context = ApplicationProvider.getApplicationContext();
        final List<DeviceCalendars.CalendarInfo> calendars = calendars(context);
        assertEquals(12, calendars.size());
        final android.content.Context themed = new android.view.ContextThemeWrapper(context, R.style.Theme_DeskClock);
        final ListAdapter adapter = CalendarPicker.adapter(themed, calendars, 2, false);
        final List<String> rows = new ArrayList<>();
        final FrameLayout parent = new FrameLayout(context);
        for (int i = 0; i < adapter.getCount(); i++) {
            final View row = adapter.getView(i, null, parent);
            if (!adapter.isEnabled(i)) {
                rows.add("# " + text(row, R.id.picker_source) + " / " + text(row, R.id.picker_account));
            } else {
                rows.add(text(row, R.id.picker_name) + (text(row, R.id.picker_note).isEmpty() ? "" : " (read only)")
                    + (row.findViewById(R.id.picker_check).getVisibility() == View.VISIBLE ? " ✓" : ""));
            }
        }
        assertEquals(List.of(
            "# Google / name@gmail.com", "name@gmail.com", "Family ✓", "Holidays in Switzerland (read only)",
            "Birthdays (read only)", "Shifts", "Sports", "Waste collection",
            "# Google / other@gmail.com", "other@gmail.com",
            "# Exchange / Outlook / name@company.example", "Calendar", "Team meetings",
            "# DAVx⁵ (CalDAV) / name@posteo.example", "Personal",
            "# On this phone / Phone", "My calendar"), rows);
    }

    @Test
    public void writableOnlyLeavesOutReadOnly() {
        final Application context = ApplicationProvider.getApplicationContext();
        final android.content.Context themed = new android.view.ContextThemeWrapper(context, R.style.Theme_DeskClock);
        final ListAdapter adapter = CalendarPicker.adapter(themed, calendars(context), -1, true);
        for (int i = 0; i < adapter.getCount(); i++) {
            if (adapter.isEnabled(i)) {
                final View row = adapter.getView(i, null, new FrameLayout(context));
                assertFalse(text(row, R.id.picker_name), text(row, R.id.picker_name).startsWith("Holidays"));
                assertTrue(text(row, R.id.picker_note).isEmpty());
            }
        }
    }

    @Test
    public void tapChoosesTheCalendar() {
        final Application context = ApplicationProvider.getApplicationContext();
        final List<DeviceCalendars.CalendarInfo> calendars = calendars(context);
        try (ActivityController<androidx.appcompat.app.AppCompatActivity> c =
                 Robolectric.buildActivity(androidx.appcompat.app.AppCompatActivity.class)) {
            c.get().setTheme(R.style.Theme_DeskClock);
            c.setup();
            final DeviceCalendars.CalendarInfo[] chosen = new DeviceCalendars.CalendarInfo[1];
            final AlertDialog dialog = CalendarPicker.show(c.get(), calendars, 2, false, info -> chosen[0] = info);
            ShadowLooper.idleMainLooper();
            // Row 2 is "Family" (row 0 is the Google header).
            dialog.getListView().performItemClick(null, 2, 2);
            ShadowLooper.idleMainLooper();
            assertEquals(2L, chosen[0].id);
            assertFalse(dialog.isShowing());
            assertEquals("Exchange / Outlook", CalendarPicker.source(context, "com.microsoft.exchange"));
            assertEquals("com.example.other", CalendarPicker.source(context, "com.example.other"));
        }
    }

    // Screenshots, only with -DscreenshotDir=...

    private void shoot(String name) throws Exception {
        final String dir = System.getProperty("screenshotDir");
        Assume.assumeTrue(dir != null && !dir.isEmpty());
        final Application context = ApplicationProvider.getApplicationContext();
        com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences(context).edit()
            .putString("key_accent_color", "11").commit();
        final List<DeviceCalendars.CalendarInfo> calendars = calendars(context);
        try (ActivityController<androidx.appcompat.app.AppCompatActivity> c =
                 Robolectric.buildActivity(androidx.appcompat.app.AppCompatActivity.class)) {
            c.get().setTheme(R.style.Theme_DeskClock);
            c.get().getTheme().applyStyle(R.style.BlueAccentColor, true);
            c.setup();
            final AlertDialog dialog = CalendarPicker.show(c.get(), calendars, 2, false, info -> { });
            ShadowLooper.idleMainLooper();
            final View root = c.get().getWindow().getDecorView();
            final View overlay = dialog.getWindow().getDecorView();
            final int w = root.getWidth();
            final int h = root.getHeight();
            final Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            final Canvas canvas = new Canvas(bmp);
            root.draw(canvas);
            canvas.drawColor(0x99000000);
            final int dw = Math.round(w * 0.88f);
            for (int i = 0; i < 2; i++) {
                overlay.measure(View.MeasureSpec.makeMeasureSpec(dw, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(Math.round(h * 0.9f), View.MeasureSpec.AT_MOST));
                overlay.layout(0, 0, dw, overlay.getMeasuredHeight());
                ShadowLooper.idleMainLooper();
            }
            canvas.translate((w - dw) / 2f, (h - overlay.getMeasuredHeight()) / 2f);
            overlay.draw(canvas);
            try (FileOutputStream out = new FileOutputStream(new File(dir, name))) {
                bmp.compress(Bitmap.CompressFormat.PNG, 100, out);
            }
        }
    }

    @Test
    public void screenshotEn() throws Exception {
        shoot("calendar-picker.png");
    }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-xxhdpi")
    public void screenshotDe() throws Exception {
        shoot("calendar-picker-de.png");
    }
}
