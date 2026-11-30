// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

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

import androidx.annotation.NonNull;
import androidx.core.widget.NestedScrollView;
import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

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
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Screenshots of the word board and the calendar picker. Runs only with -DscreenshotDir=... */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, qualifiers = "en-rGB-w411dp-h891dp-xxhdpi")
public class AlarmSeriesScreenshotTest {

    private static final String DE = "de-w411dp-h891dp-xxhdpi";

    /** Calendars of several sources: id, account, type, name, color, access level. */
    private static final Object[][] CALENDARS = {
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
            if (!uri.getPathSegments().get(0).equals("calendars")) {
                return cursor;
            }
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

    private static Application setUp() {
        final Application context = ApplicationProvider.getApplicationContext();
        Shadows.shadowOf(context).grantPermissions(Manifest.permission.READ_CALENDAR);
        com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences(context).edit()
            .putString("key_accent_color", "11").commit();
        Robolectric.setupContentProvider(Provider.class, CalendarContract.AUTHORITY);
        return context;
    }

    /** Words of each scene; a negative TIME is set as from the time picker. */
    private static void build(AlarmSeries s, int scene) {
        switch (scene) {
            case 1 -> {
                s.add(AlarmSeries.HOW, 1);
                s.add(AlarmSeries.ORDINAL, AlarmSeries.LAST);
                s.add(AlarmSeries.UNIT, java.util.Calendar.WEDNESDAY);
            }
            case 2 -> {
                s.add(AlarmSeries.HOW, 1);
                s.add(AlarmSeries.UNIT, java.util.Calendar.MONDAY);
                s.add(AlarmSeries.UNIT, java.util.Calendar.THURSDAY);
            }
            case 3 -> {
                s.add(AlarmSeries.HOW, 1);
                s.add(AlarmSeries.ORDINAL, AlarmSeries.LAST);
                s.add(AlarmSeries.UNIT, java.util.Calendar.WEDNESDAY);
                s.add(AlarmSeries.TIME, 9 * 60);
                s.add(AlarmSeries.DURATION, 60);
                s.add(AlarmSeries.END, AlarmSeries.FOREVER);
            }
            case 4, 5 -> {
                s.add(AlarmSeries.HOW, AlarmSeries.ON);
                s.add(AlarmSeries.MONTH_DAY, 7);
                s.add(AlarmSeries.MONTH_DAY, 9);
                s.add(AlarmSeries.MONTH_DAY, 12);
                if (scene == 5) {
                    s.add(AlarmSeries.MONTH_NAME, java.util.Calendar.OCTOBER);
                    s.add(AlarmSeries.TIME, 9 * 60 + 30);
                    s.add(AlarmSeries.DURATION, 60);
                    s.add(AlarmSeries.END, AlarmSeries.ONCE);
                }
            }
            case 7 -> {
                s.add(AlarmSeries.HOW, 3);
                s.add(AlarmSeries.UNIT, AlarmSeries.WEEK);
                s.add(AlarmSeries.UNIT, java.util.Calendar.MONDAY);
                s.add(AlarmSeries.UNIT, java.util.Calendar.THURSDAY);
                s.add(AlarmSeries.TIME, 8 * 60);
                s.add(AlarmSeries.DURATION, 90);
                s.add(AlarmSeries.END, 10);
            }
            case 8 -> {
                s.add(AlarmSeries.HOW, 1);
                s.add(AlarmSeries.UNIT, AlarmSeries.MONTH);
                s.add(AlarmSeries.MONTH_DAY, 27);
            }
            case 9 -> {
                s.add(AlarmSeries.HOW, 1);
                s.add(AlarmSeries.ORDINAL, 1);
                s.add(AlarmSeries.ORDINAL, 3);
                s.add(AlarmSeries.UNIT, java.util.Calendar.TUESDAY);
                s.add(AlarmSeries.TIME, AlarmSeries.ALL_DAY);
            }
            case 10 -> {
                s.add(AlarmSeries.HOW, 1);
                s.add(AlarmSeries.UNIT, AlarmSeries.MONTH);
                s.add(AlarmSeries.MONTH_DAY, 31);
                s.add(AlarmSeries.TIME, 9 * 60);
                s.add(AlarmSeries.DURATION, 60);
                s.add(AlarmSeries.END, AlarmSeries.FOREVER);
            }
            default -> {
            }
        }
    }

    private void shootBoard(String name, int scene, String title) throws Exception {
        final Application context = setUp();
        if (scene == 3) {
            // A profile for every "Alarm:" event is first in the list.
            final com.best.deskclock.provider.CalendarProfile work = new com.best.deskclock.provider.CalendarProfile();
            work.name = "Work";
            work.calendarId = 1;
            work.calendarName = "name@gmail.com";
            work.accountName = "name@gmail.com";
            work.titleRegex = "^Alarm:";
            work.addProfile(context.getContentResolver());
        }
        try (ActivityController<AlarmSeriesActivity> c = Robolectric.buildActivity(AlarmSeriesActivity.class)) {
            c.get().setTheme(R.style.Theme_DeskClock);
            c.get().getTheme().applyStyle(R.style.BlueAccentColor, true);
            c.setup();
            final AlarmSeriesActivity activity = c.get();
            drain();
            build(activity.getSeries(), scene);
            activity.update();
            if (title != null) {
                activity.getBinding().seriesTitleInput.setText(title);
                activity.getBinding().seriesTitleInput.clearFocus();
            }
            drain();
            final View root = activity.getWindow().getDecorView();
            View overlay = null;
            if (scene == 6) {
                activity.chooseCalendar();
                drain();
                overlay = org.robolectric.shadows.ShadowDialog.getLatestDialog().getWindow().getDecorView();
            }
            save(drawFull(root, overlay, scene != 6), name);
        }
    }

    /** The calendar picker of the profile editor, before (old list) or after. */
    private void shootPicker(String name, boolean before) throws Exception {
        final Application context = setUp();
        try (ActivityController<androidx.appcompat.app.AppCompatActivity> c =
                 Robolectric.buildActivity(androidx.appcompat.app.AppCompatActivity.class)) {
            c.get().setTheme(R.style.Theme_DeskClock);
            c.get().getTheme().applyStyle(R.style.BlueAccentColor, true);
            c.setup();
            final androidx.appcompat.app.AppCompatActivity activity = c.get();
            final List<DeviceCalendars.CalendarInfo> calendars = DeviceCalendars.getCalendars(context);
            if (before) {
                // As in v0.9.24-beta.
                final CharSequence[] labels = new CharSequence[calendars.size()];
                for (int i = 0; i < calendars.size(); i++) {
                    final DeviceCalendars.CalendarInfo info = calendars.get(i);
                    labels[i] = info.accountName.isEmpty() || info.accountName.equals(info.displayName)
                        ? info.displayName : info.displayName + " (" + info.accountName + ")";
                }
                new MaterialAlertDialogBuilder(activity).setTitle(R.string.calendar_alarm_choose_calendar)
                    .setSingleChoiceItems(labels, 1, null)
                    .setNegativeButton(android.R.string.cancel, null).show();
            } else {
                CalendarPicker.show(activity, calendars, 2, false, info -> { });
            }
            drain();
            final View overlay = org.robolectric.shadows.ShadowDialog.getLatestDialog().getWindow().getDecorView();
            save(drawFull(activity.getWindow().getDecorView(), overlay, false), name);
        }
    }

    /** Long press on + in the Calendar tab. */
    private void shootBubbles(String name) throws Exception {
        final Application context = setUp();
        com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences(context).edit()
            .putInt("selected_tab", com.best.deskclock.uidata.UiDataModel.Tab.CALENDAR_ALARM.ordinal()).commit();
        Robolectric.setupContentProvider(CalendarAlarmSyncTest.FakeCalendarProvider.class, CalendarContract.AUTHORITY);
        CalendarAlarmSyncTest.clearEvents();
        CalendarAlarmSyncTest.CALENDARS.put(3L, "name@example.com");
        for (String[] p : new String[][]{{"Work", "^Alarm:"}, {"Team review", "^Alarm: Team review$"}}) {
            final com.best.deskclock.provider.CalendarProfile profile = new com.best.deskclock.provider.CalendarProfile();
            profile.name = p[0];
            profile.calendarId = 3;
            profile.calendarName = "Work";
            profile.accountName = "name@example.com";
            profile.titleRegex = p[1];
            profile.addProfile(context.getContentResolver());
        }
        try (ActivityController<androidx.appcompat.app.AppCompatActivity> c =
                 Robolectric.buildActivity(androidx.appcompat.app.AppCompatActivity.class)) {
            c.get().setTheme(R.style.Theme_DeskClock);
            c.get().getTheme().applyStyle(R.style.BlueAccentColor, true);
            c.setup();
            final androidx.appcompat.app.AppCompatActivity activity = c.get();
            final CalendarAlarmFragment fragment = new CalendarAlarmFragment();
            activity.getSupportFragmentManager().beginTransaction().add(android.R.id.content, fragment).commitNow();
            // The + button as in the main screen (DeskClock itself does not start in Robolectric).
            final com.google.android.material.floatingactionbutton.FloatingActionButton fab =
                new com.google.android.material.floatingactionbutton.FloatingActionButton(
                    new android.view.ContextThemeWrapper(activity, R.style.FloatingActionButton));
            final float density = activity.getResources().getDisplayMetrics().density;
            fab.setCustomSize(Math.round(75 * density));
            fab.setScaleType(android.widget.ImageView.ScaleType.CENTER);
            // Round, as the app's + button (its style is not applied by the wrapper above).
            fab.setShapeAppearanceModel(com.google.android.material.shape.ShapeAppearanceModel.builder()
                .setAllCornerSizes(com.google.android.material.shape.ShapeAppearanceModel.PILL).build());
            final android.widget.FrameLayout.LayoutParams params = new android.widget.FrameLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.Gravity.BOTTOM | android.view.Gravity.CENTER_HORIZONTAL);
            // The tab bar below it, as in the main screen: the bubbles must not cover it.
            final com.google.android.material.bottomnavigation.BottomNavigationView tabs =
                new com.google.android.material.bottomnavigation.BottomNavigationView(activity);
            tabs.inflateMenu(R.menu.bottom_navigation_menu);
            tabs.setLabelVisibilityMode(com.google.android.material.navigation.NavigationBarView.LABEL_VISIBILITY_LABELED);
            final android.widget.FrameLayout.LayoutParams tabParams = new android.widget.FrameLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, Math.round(80 * density),
                android.view.Gravity.BOTTOM);
            ((android.view.ViewGroup) activity.findViewById(android.R.id.content)).addView(tabs, tabParams);
            params.bottomMargin = Math.round(90 * density);
            ((android.view.ViewGroup) activity.findViewById(android.R.id.content)).addView(fab, params);
            fragment.onUpdateFab(fab);
            drain();
            final View root = activity.getWindow().getDecorView();
            layout(root, root.getWidth(), root.getHeight());
            fab.performLongClick();
            drain();
            final View overlay = fragment.getFabBubbles().getContentView();
            final int w = root.getWidth();
            final int h = root.getHeight();
            final Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            final Canvas canvas = new Canvas(bmp);
            root.draw(canvas);
            layout(overlay, w, h);
            ShadowLooper.idleMainLooper();
            layout(overlay, w, h);
            // The bubbles sit above the + button, clear of the tab bar.
            final View bubbleRow = ((android.view.ViewGroup) overlay).getChildAt(0);
            final int[] fabAt = new int[2];
            fab.getLocationOnScreen(fabAt);
            org.junit.Assert.assertTrue(bubbleRow.getTranslationY() + bubbleRow.getHeight() <= fabAt[1]);
            overlay.draw(canvas);
            pixelateEmails(bmp, root, 0, 0);
            save(bmp, name);
        }
    }

    private static void layout(View view, int w, int h) {
        view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, w, h);
    }

    /** The whole screen; with {@code tall} as tall as the scrolling content needs. */
    private static Bitmap drawFull(View root, View dialog, boolean tall) {
        final int w = root.getWidth();
        int h = root.getHeight();
        layout(root, w, h);
        if (tall) {
            final NestedScrollView scroll = root.findViewById(R.id.series_scroll);
            if (scroll != null) {
                final int needed = scroll.getChildAt(0).getHeight() - scroll.getHeight();
                if (needed > 0) {
                    h += needed + Math.round(48 * root.getResources().getDisplayMetrics().density);
                    layout(root, w, h);
                    layout(root, w, h);
                }
            }
        }
        final Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        final Canvas canvas = new Canvas(bmp);
        root.draw(canvas);
        pixelateEmails(bmp, root, 0, 0);
        if (dialog != null) {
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
            pixelateEmails(bmp, dialog, (w - dw) / 2f, (h - dialog.getMeasuredHeight()) / 2f);
        }
        return bmp;
    }

    private static final java.util.regex.Pattern EMAIL =
        java.util.regex.Pattern.compile("[\\w.+…-]+@[\\w.-]+\\.[a-z]+");

    /** Email addresses are always pixelated in screenshots (project rule), only the address itself. */
    private static void pixelateEmails(Bitmap bmp, View view, float dx, float dy) {
        if (view.getVisibility() != View.VISIBLE) {
            return;
        }
        final int[] at = new int[2];
        if (view instanceof android.widget.TextView text && text.getLayout() != null) {
            final android.text.Layout layout = text.getLayout();
            final String value = text.getLayout().getText().toString();
            final java.util.regex.Matcher m = EMAIL.matcher(value);
            while (m.find()) {
                final int line = layout.getLineForOffset(m.start());
                final float left = layout.getPrimaryHorizontal(m.start());
                final float right = layout.getLineForOffset(m.end()) == line
                    ? layout.getPrimaryHorizontal(m.end()) : layout.getLineRight(line);
                final int[] origin = new int[2];
                view.getRootView().getLocationInWindow(origin);
                text.getLocationInWindow(at);
                final float x = dx + at[0] - origin[0] + text.getTotalPaddingLeft() - text.getScrollX();
                final float y = dy + at[1] - origin[1] + text.getTotalPaddingTop() - text.getScrollY();
                // Only what is on screen: a row scrolled out of a list must not cover a button.
                final android.graphics.Rect visible = new android.graphics.Rect();
                if (!text.getGlobalVisibleRect(visible)) {
                    continue;
                }
                final int top = Math.max(Math.round(y + layout.getLineTop(line)),
                    Math.round(dy + visible.top - origin[1]));
                final int bottom = Math.min(Math.round(y + layout.getLineBottom(line)),
                    Math.round(dy + visible.bottom - origin[1]));
                if (bottom > top) {
                    pixelate(bmp, Math.round(x + left), top, Math.round(x + right), bottom);
                }
            }
        }
        if (view instanceof android.view.ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                pixelateEmails(bmp, group.getChildAt(i), dx, dy);
            }
        }
    }

    private static void pixelate(Bitmap bmp, int left, int top, int right, int bottom) {
        left = Math.max(0, left);
        top = Math.max(0, top);
        right = Math.min(bmp.getWidth(), right);
        bottom = Math.min(bmp.getHeight(), bottom);
        final int block = 14;
        for (int y = top; y < bottom; y += block) {
            for (int x = left; x < right; x += block) {
                final int color = bmp.getPixel(Math.min(x + block / 2, right - 1), Math.min(y + block / 2, bottom - 1));
                for (int yy = y; yy < Math.min(y + block, bottom); yy++) {
                    for (int xx = x; xx < Math.min(x + block, right); xx++) {
                        bmp.setPixel(xx, yy, color);
                    }
                }
            }
        }
    }

    private static void save(Bitmap bmp, String name) throws Exception {
        try (FileOutputStream fos = new FileOutputStream(new File(dir(), name))) {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
        }
    }

    @Test
    public void bubblesEn() throws Exception {
        shootBubbles("1-long-press-plus.png");
    }

    @Test
    @Config(qualifiers = DE)
    public void bubblesDe() throws Exception {
        shootBubbles("1-long-press-plus-de.png");
    }

    @Test
    public void startEn() throws Exception {
        shootBoard("2-board-start.png", 0, null);
    }

    @Test
    @Config(qualifiers = DE)
    public void startDe() throws Exception {
        shootBoard("2-board-start-de.png", 0, null);
    }

    @Test
    public void lastWednesdayEn() throws Exception {
        shootBoard("3-board-last-wednesday.png", 1, null);
    }

    @Test
    @Config(qualifiers = DE)
    public void lastWednesdayDe() throws Exception {
        shootBoard("3-board-last-wednesday-de.png", 1, null);
    }

    @Test
    public void weekdaysEn() throws Exception {
        shootBoard("4-board-monday-thursday.png", 2, null);
    }

    @Test
    @Config(qualifiers = DE)
    public void weekdaysDe() throws Exception {
        shootBoard("4-board-monday-thursday-de.png", 2, null);
    }

    @Test
    public void completeEn() throws Exception {
        shootBoard("5-series-complete.png", 3, "Alarm: Team review");
    }

    @Test
    @Config(qualifiers = DE)
    public void completeDe() throws Exception {
        shootBoard("5-series-complete-de.png", 3, "Alarm: Team-Review");
    }

    @Test
    public void datesPickEn() throws Exception {
        shootBoard("6-dates-pick-month.png", 4, null);
    }

    @Test
    @Config(qualifiers = DE)
    public void datesPickDe() throws Exception {
        shootBoard("6-dates-pick-month-de.png", 4, null);
    }

    @Test
    public void datesEn() throws Exception {
        shootBoard("7-dates-complete.png", 5, "Alarm: Dentist");
    }

    @Test
    @Config(qualifiers = DE)
    public void datesDe() throws Exception {
        shootBoard("7-dates-complete-de.png", 5, "Alarm: Zahnarzt");
    }

    @Test
    public void seriesPickerEn() throws Exception {
        shootBoard("8-series-calendar-picker.png", 6, null);
    }

    @Test
    @Config(qualifiers = DE)
    public void seriesPickerDe() throws Exception {
        shootBoard("8-series-calendar-picker-de.png", 6, null);
    }

    @Test
    public void pickerBeforeEn() throws Exception {
        shootPicker("9-profile-calendar-picker-before.png", true);
    }

    @Test
    public void pickerAfterEn() throws Exception {
        shootPicker("9-profile-calendar-picker-after.png", false);
    }

    @Test
    @Config(qualifiers = DE)
    public void pickerAfterDe() throws Exception {
        shootPicker("9-profile-calendar-picker-after-de.png", false);
    }

    @Test
    public void everyThirdWeekEn() throws Exception {
        shootBoard("7-every-third-week.png", 7, "Alarm: Physio");
    }

    @Test
    @Config(qualifiers = DE)
    public void everyThirdWeekDe() throws Exception {
        shootBoard("7-every-third-week-de.png", 7, "Alarm: Physio");
    }

    @Test
    public void every27thEn() throws Exception {
        shootBoard("8-every-27th.png", 8, null);
    }

    @Test
    public void firstAndThirdAllDayEn() throws Exception {
        shootBoard("9-first-third-tuesday-all-day.png", 9, null);
    }

    @Test
    public void the31stNoteEn() throws Exception {
        shootBoard("10-the-31st-note.png", 10, "Alarm: Rent");
    }

    @Test
    @Config(qualifiers = DE)
    public void the31stNoteDe() throws Exception {
        shootBoard("10-the-31st-note-de.png", 10, "Alarm: Miete");
    }

    /** "Edit an existing series…": grouped like the calendar picker. */
    private void shootSeriesList(String name) throws Exception {
        final Application context = setUp();
        try (ActivityController<AlarmSeriesActivity> c = Robolectric.buildActivity(AlarmSeriesActivity.class)) {
            c.get().setTheme(R.style.Theme_DeskClock);
            c.get().getTheme().applyStyle(R.style.BlueAccentColor, true);
            c.setup();
            final AlarmSeriesActivity activity = c.get();
            drain();
            final List<DeviceCalendars.CalendarInfo> calendars = DeviceCalendars.getCalendars(context);
            final long now = System.currentTimeMillis();
            final java.util.Calendar nine = java.util.Calendar.getInstance();
            nine.add(java.util.Calendar.DAY_OF_YEAR, -200);
            nine.set(java.util.Calendar.HOUR_OF_DAY, 9);
            nine.set(java.util.Calendar.MINUTE, 0);
            final long start = nine.getTimeInMillis();
            final List<AlarmSeriesActivity.SeriesEvent> events = List.of(
                new AlarmSeriesActivity.SeriesEvent(1, 1, "Alarm: Team review", "FREQ=MONTHLY;BYDAY=-1WE", start,
                    "PT60M", false, "", "", null),
                new AlarmSeriesActivity.SeriesEvent(2, 1, "Alarm: Physio", "FREQ=WEEKLY;INTERVAL=3;BYDAY=MO,TH;WKST=MO",
                    start, "PT90M", false, "", "", null),
                new AlarmSeriesActivity.SeriesEvent(3, 2, "Alarm: Rent", "FREQ=MONTHLY;BYMONTHDAY=-1", start,
                    "PT15M", false, "", "", null),
                new AlarmSeriesActivity.SeriesEvent(4, 2, "Alarm: Swimming course", "FREQ=WEEKLY;BYDAY=TU;COUNT=8",
                    start, "PT60M", false, "", "", null, now - 12L * 86_400_000L),
                new AlarmSeriesActivity.SeriesEvent(5, 4, "Alarm: Standup", "FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR", start,
                    "PT15M", false, "", "", null),
                new AlarmSeriesActivity.SeriesEvent(6, 6, "Alarm: Bins", "FREQ=WEEKLY;INTERVAL=2;BYDAY=TH;WKST=MO",
                    start, "PT15M", false, "", "", null));
            new MaterialAlertDialogBuilder(activity).setTitle(R.string.series_choose_series)
                .setAdapter(AlarmSeriesActivity.seriesAdapter(activity, events, calendars, now), null)
                .setNegativeButton(android.R.string.cancel, null).show();
            drain();
            final View overlay = org.robolectric.shadows.ShadowDialog.getLatestDialog().getWindow().getDecorView();
            save(drawFull(activity.getWindow().getDecorView(), overlay, false), name);
        }
    }

    @Test
    public void seriesListEn() throws Exception {
        shootSeriesList("11-edit-series-list.png");
    }

    @Test
    @Config(qualifiers = DE)
    public void seriesListDe() throws Exception {
        shootSeriesList("11-edit-series-list-de.png");
    }

    /** Settings with the default calendar entry. */
    private void shootDefaultCalendar(String name, boolean picker) throws Exception {
        final Application context = setUp();
        DefaultCalendar.set(context, new DeviceCalendars.CalendarInfo(2, "name@gmail.com", "com.google", "Family",
            0xFF33B679, true));
        try (ActivityController<com.best.deskclock.settings.SettingsActivity> c =
                 Robolectric.buildActivity(com.best.deskclock.settings.SettingsActivity.class).setup()) {
            drain();
            final View root = c.get().getWindow().getDecorView();
            final androidx.recyclerview.widget.RecyclerView list =
                root.findViewById(androidx.preference.R.id.recycler_view);
            if (list != null) {
                list.scrollBy(0, 400);
                drain();
            }
            View overlay = null;
            if (picker) {
                final com.best.deskclock.settings.CalendarsSettingsFragment fragment =
                    new com.best.deskclock.settings.CalendarsSettingsFragment();
                c.get().getSupportFragmentManager().beginTransaction().replace(R.id.content_frame, fragment)
                    .commitNow();
                drain();
                save(drawFull(root, null, false), name.replace(".png", "-submenu.png"));
                fragment.chooseDefaultCalendar();
                drain();
                overlay = org.robolectric.shadows.ShadowDialog.getLatestDialog().getWindow().getDecorView();
            }
            save(drawFull(root, overlay, false), name);
        }
    }

    @Test
    public void defaultCalendarEn() throws Exception {
        shootDefaultCalendar("12-settings-default-calendar.png", false);
    }

    @Test
    @Config(qualifiers = DE)
    public void defaultCalendarDe() throws Exception {
        shootDefaultCalendar("12-settings-default-calendar-de.png", false);
    }

    @Test
    public void defaultCalendarPickerEn() throws Exception {
        shootDefaultCalendar("13-default-calendar-picker.png", true);
    }

    @Test
    @Config(qualifiers = DE)
    public void defaultCalendarPickerDe() throws Exception {
        shootDefaultCalendar("13-default-calendar-picker-de.png", true);
    }
}
