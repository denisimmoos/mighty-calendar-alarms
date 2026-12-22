// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static com.best.deskclock.mighty.calendar.AlarmSeriesTest.at;
import static com.best.deskclock.mighty.calendar.AlarmSeriesTest.context;
import static com.best.deskclock.mighty.calendar.AlarmSeriesTest.lastWednesday;
import static com.best.deskclock.mighty.calendar.AlarmSeriesTest.now;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.provider.CalendarContract;

import androidx.annotation.NonNull;
import androidx.fragment.app.FragmentManager;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.google.android.material.chip.Chip;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.timepicker.MaterialTimePicker;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/** The alarm series screen: rotation, a missing permission, and a change that fails halfway (#142). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "en-rGB")
public class AlarmSeriesRecreateTest {

    /** What happened to the calendar, in order. */
    private static final List<String> CHANGES = new ArrayList<>();
    private static int sInserts;
    private static int sFailingInsert;
    private static boolean sUpdateFails;

    /** Two calendars; inserting or changing events can fail. */
    public static final class Provider extends ContentProvider {
        @Override
        public boolean onCreate() {
            return true;
        }

        @Override
        public Cursor query(@NonNull Uri uri, String[] projection, String selection, String[] args, String sort) {
            final MatrixCursor cursor = new MatrixCursor(projection == null ? new String[]{"_id"} : projection);
            if (uri.getPathSegments().get(0).equals("calendars") && projection != null && projection.length == 6) {
                cursor.addRow(new Object[]{1L, "me@example.com", "com.google", "Personal", 0, 700});
                cursor.addRow(new Object[]{2L, "me@example.com", "com.google", "Work", 0, 700});
            }
            return cursor;
        }

        @Override
        public String getType(@NonNull Uri uri) {
            return null;
        }

        @Override
        public Uri insert(@NonNull Uri uri, ContentValues values) {
            if (++sInserts == sFailingInsert) {
                return null;
            }
            CHANGES.add("add " + sInserts);
            return Uri.withAppendedPath(uri, String.valueOf(sInserts));
        }

        @Override
        public int delete(@NonNull Uri uri, String selection, String[] args) {
            CHANGES.add("remove " + uri.getLastPathSegment());
            return 1;
        }

        @Override
        public int update(@NonNull Uri uri, ContentValues values, String selection, String[] args) {
            if (sUpdateFails) {
                return 0;
            }
            CHANGES.add("change " + uri.getLastPathSegment());
            return 1;
        }
    }

    @Before
    public void setUp() {
        CHANGES.clear();
        sInserts = 0;
        sFailingInsert = 0;
        sUpdateFails = false;
        shadowOf(context()).grantPermissions(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR);
        Robolectric.setupContentProvider(Provider.class, CalendarContract.AUTHORITY);
    }

    private static void settle() throws Exception {
        for (int i = 0; i < 3; i++) {
            AppExecutors.getDiskIO().submit(() -> { }).get();
            ShadowLooper.idleMainLooper();
        }
    }

    private static ActivityController<AlarmSeriesActivity> open() throws Exception {
        final ActivityController<AlarmSeriesActivity> c = Robolectric.buildActivity(AlarmSeriesActivity.class);
        AlarmSeriesTest.startScreen(c);
        settle();
        return c;
    }

    private static void fill(AlarmSeriesActivity activity) {
        for (AlarmSeries.Word word : lastWednesday().words()) {
            activity.getSeries().add(word.type(), word.value());
        }
        activity.getBinding().seriesTitleInput.setText("Alarm: Team review");
        activity.update();
    }

    private static String calendar(ActivityController<AlarmSeriesActivity> c) {
        return c.get().getBinding().seriesCalendar.getText().toString();
    }

    @Test
    public void calendarAndOffsetSurviveARotation() throws Exception {
        try (ActivityController<AlarmSeriesActivity> c = open()) {
            fill(c.get());
            assertTrue(calendar(c), calendar(c).startsWith("Personal"));
            // Work, without making it the one used last.
            c.get().chooseCalendar().getListView().performItemClick(null, 2, 2);
            com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences(context()).edit()
                .remove(AlarmSeriesActivity.KEY_LAST_CALENDAR).commit();
            settle();
            assertTrue(calendar(c), calendar(c).startsWith("Work"));
            ((Chip) c.get().getBinding().seriesOffset.getChildAt(2)).performClick();
            c.recreate();
            // Rotated again before the calendars are read.
            c.recreate();
            settle();
            assertTrue(calendar(c), calendar(c).startsWith("Work"));
            for (int i = 0; i < c.get().getBinding().seriesOffset.getChildCount(); i++) {
                assertEquals(i == 2, ((Chip) c.get().getBinding().seriesOffset.getChildAt(i)).isChecked());
            }
            c.get().getBinding().seriesCreate.performClick();
            settle();
        }
        final List<com.best.deskclock.provider.CalendarProfile> profiles =
            com.best.deskclock.provider.CalendarProfile.getProfiles(context().getContentResolver());
        final com.best.deskclock.provider.CalendarProfile profile = profiles.get(profiles.size() - 1);
        assertEquals(2, profile.calendarId);
        assertEquals(10, profile.offsetMinutes);
    }

    @Test
    public void openPickersWorkAfterARotation() throws Exception {
        try (ActivityController<AlarmSeriesActivity> c = open()) {
            final AlarmSeries s = c.get().getSeries();
            s.add(AlarmSeries.HOW, 1);
            s.add(AlarmSeries.UNIT, AlarmSeries.WORKDAY);
            s.add(AlarmSeries.TIME, 6 * 60);
            c.get().update();
            c.get().pickLength();
            ShadowLooper.idleMainLooper();
            c.recreate();
            settle();
            final FragmentManager fragments = c.get().getSupportFragmentManager();
            ((MaterialTimePicker) fragments.findFragmentByTag("series_length")).requireDialog().findViewById(
                com.google.android.material.R.id.material_timepicker_ok_button).performClick();
            ShadowLooper.idleMainLooper();
            assertEquals(60, c.get().getSeries().durationMinutes());

            c.get().pickUntil();
            ShadowLooper.idleMainLooper();
            c.recreate();
            settle();
            ((MaterialDatePicker<?>) c.get().getSupportFragmentManager().findFragmentByTag("series_until"))
                .requireDialog().findViewById(com.google.android.material.R.id.confirm_button).performClick();
            ShadowLooper.idleMainLooper();
            assertTrue(c.get().getSeries().hasUntil());
        }
    }

    @Test
    public void withoutThePermissionTheScreenAsksForIt() throws Exception {
        shadowOf(context()).denyPermissions(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR);
        try (ActivityController<AlarmSeriesActivity> c = open()) {
            fill(c.get());
            for (int id : new int[]{R.id.series_calendar, R.id.series_edit_existing, R.id.series_create}) {
                assertTrue(c.get().findViewById(id).isEnabled());
                c.get().findViewById(id).performClick();
                assertNotNull(shadowOf(c.get()).getLastRequestedPermission());
                assertEquals(Manifest.permission.READ_CALENDAR,
                    shadowOf(c.get()).getLastRequestedPermission().requestedPermissions[0]);
            }
            // Allowed: the calendars show up.
            final int request = shadowOf(c.get()).getLastRequestedPermission().requestCode;
            shadowOf(context()).grantPermissions(Manifest.permission.READ_CALENDAR);
            c.get().onRequestPermissionsResult(request, new String[]{Manifest.permission.READ_CALENDAR},
                new int[]{android.content.pm.PackageManager.PERMISSION_GRANTED});
            settle();
            assertTrue(calendar(c), calendar(c).startsWith("Personal"));
        }
    }

    private static boolean saveBegun(List<ContentValues> events) {
        return AlarmSeriesActivity.saveNow(context(), 42, at(2026, Calendar.JANUARY, 28, 9, 0),
            "FREQ=MONTHLY;BYDAY=-1WE", false, events, now());
    }

    private static List<ContentValues> threeEvents() {
        final ContentValues event = lastWednesday().eventValues(1, "Alarm: Team review", null, null, now()).get(0);
        return List.of(event, event, event);
    }

    /** The new series is there before the old one ends. */
    @Test
    public void theOldSeriesEndsLast() {
        assertTrue(saveBegun(threeEvents()));
        assertEquals(List.of("add 1", "add 2", "add 3", "change 42"), CHANGES);
    }

    @Test
    public void aFailedInsertLeavesTheOldSeries() {
        sFailingInsert = 2;
        assertFalse(saveBegun(threeEvents()));
        assertEquals(List.of("add 1", "remove 1"), CHANGES);
    }

    @Test
    public void whenTheOldSeriesCannotEndTheNewOneGoes() {
        sUpdateFails = true;
        assertFalse(saveBegun(threeEvents()));
        assertEquals(List.of("add 1", "add 2", "add 3", "remove 1", "remove 2", "remove 3"), CHANGES);
    }

    /** Not begun yet: the same for a series changed in place into several events. */
    @Test
    public void aSeriesThatHasNotBegunIsChangedLast() {
        final long start = at(2027, Calendar.JANUARY, 1, 9, 0);
        assertTrue(AlarmSeriesActivity.saveNow(context(), 42, start, "FREQ=WEEKLY", false, threeEvents(), now()));
        assertEquals(List.of("add 1", "add 2", "change 42"), CHANGES);
    }
}
