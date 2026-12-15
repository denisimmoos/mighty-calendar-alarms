// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import android.app.Application;
import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.provider.CalendarProfile;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

/**
 * Opens the calendar alarm screens to catch layout and setup errors.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class CalendarAlarmScreensTest {

    @org.junit.After
    public void drainBackgroundWork() throws Exception {
        com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
        // Calendar checks started by a screen run on their own thread; let them finish so they
        // can't change the next test's database.
        CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
        com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
    }


    @Test
    public void editScreenOpensForNewAndExistingProfile() {
        final Application context = ApplicationProvider.getApplicationContext();

        try (ActivityController<CalendarProfileEditActivity> controller = Robolectric.buildActivity(
            CalendarProfileEditActivity.class,
            CalendarProfileEditActivity.createIntent(context, CalendarProfile.INVALID_ID)).setup()) {
            ProfileEditTestUtil.awaitLoaded();
            assertNotNull(controller.get().findViewById(R.id.save_button));
        }

        final CalendarProfile profile = new CalendarProfile();
        profile.name = "Work";
        profile.calendarId = 3;
        profile.calendarName = "Work";
        profile.accountName = "someone@example.com";
        profile.addProfile(context.getContentResolver());

        try (ActivityController<CalendarProfileEditActivity> controller = Robolectric.buildActivity(
            CalendarProfileEditActivity.class,
            CalendarProfileEditActivity.createIntent(context, profile.id)).setup()) {
            ProfileEditTestUtil.awaitLoaded();
            final TextView name = controller.get().findViewById(R.id.name_input);
            assertEquals("Work", name.getText().toString());
        }
    }

    @Test
    public void cloneKeepsTheSettingsWithAnEmptyPatternAndSavesAsNewProfile() throws Exception {
        final Application context = ApplicationProvider.getApplicationContext();
        final CalendarProfile profile = new CalendarProfile();
        profile.name = "Work";
        profile.calendarId = 3;
        profile.calendarName = "Work";
        profile.accountName = "someone@example.com";
        profile.titleRegex = "^Alarm:";
        profile.ringAtEnd = true;
        profile.offsetEnabled = true;
        profile.snoozeDuration = 7;
        profile.addProfile(context.getContentResolver());

        try (ActivityController<CalendarProfileEditActivity> controller = Robolectric.buildActivity(
            CalendarProfileEditActivity.class,
            CalendarProfileEditActivity.createCloneIntent(context, profile.id)).setup()) {
            ProfileEditTestUtil.awaitLoaded();
            final CalendarProfileEditActivity activity = controller.get();
            final TextView name = activity.findViewById(R.id.name_input);
            final TextView regex = activity.findViewById(R.id.regex_input);
            assertEquals("Work (clone)", name.getText().toString());
            assertEquals("", regex.getText().toString());
            org.junit.Assert.assertTrue(regex.hasFocus());

            regex.setText("^Meeting:");
            activity.findViewById(R.id.save_button).performClick();
            CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
        }

        final java.util.List<CalendarProfile> profiles = CalendarProfile.getProfiles(context.getContentResolver());
        assertEquals(2, profiles.size());
        final CalendarProfile original = CalendarProfile.getProfile(context.getContentResolver(), profile.id);
        assertEquals("^Alarm:", original.titleRegex);
        final CalendarProfile clone = profiles.get(0).id == profile.id ? profiles.get(1) : profiles.get(0);
        assertEquals("Work (clone)", clone.name);
        assertEquals("^Meeting:", clone.titleRegex);
        assertEquals(3, clone.calendarId);
        org.junit.Assert.assertTrue(clone.ringAtEnd);
        org.junit.Assert.assertTrue(clone.offsetEnabled);
        assertEquals(7, clone.snoozeDuration);
    }

    @Test
    public void eventsScreenOpens() {
        final Application context = ApplicationProvider.getApplicationContext();
        final CalendarProfile profile = new CalendarProfile();
        profile.name = "Work";
        profile.calendarId = 3;
        profile.addProfile(context.getContentResolver());

        try (ActivityController<CalendarProfileEventsActivity> controller = Robolectric.buildActivity(
            CalendarProfileEventsActivity.class,
            CalendarProfileEventsActivity.createIntent(context, profile.id)).setup()) {
            ShadowLooper.idleMainLooper();
            assertNotNull(controller.get().findViewById(R.id.events_list));
        }
    }

    @Test
    public void tabFragmentOpens() {
        try (ActivityController<androidx.fragment.app.FragmentActivity> controller =
                 Robolectric.buildActivity(androidx.fragment.app.FragmentActivity.class).setup()) {
            controller.get().setTheme(R.style.Theme_DeskClock);
            final CalendarAlarmFragment fragment = new CalendarAlarmFragment();
            controller.get().getSupportFragmentManager().beginTransaction()
                .add(android.R.id.content, fragment).commitNow();
            assertNotNull(fragment.getView());
        }
    }

    @Test
    public void permissionsScreenListsCalendarAccess() {
        try (ActivityController<com.best.deskclock.settings.PermissionsManagementActivity> controller =
                 Robolectric.buildActivity(com.best.deskclock.settings.PermissionsManagementActivity.class).setup()) {
            ShadowLooper.idleMainLooper();
            final androidx.preference.PreferenceFragmentCompat fragment = (androidx.preference.PreferenceFragmentCompat)
                controller.get().getSupportFragmentManager().findFragmentById(R.id.content_frame);
            assertNotNull(fragment);
            final androidx.preference.Preference pref = fragment.findPreference(
                com.best.deskclock.settings.PreferencesKeys.KEY_CALENDAR_PERMISSION);
            assertNotNull(pref);
            org.junit.Assert.assertTrue(pref.isVisible());
        }
    }

    /**
     * "Display over other apps" and "Run Tasker tasks" stay hidden until a profile shows a task
     * list or runs a Tasker task, and then say they are optional.
     */
    @Test
    public void taskListAndTaskerPermissionsShowOnlyWhenUsed() {
        final Application context = ApplicationProvider.getApplicationContext();
        // With notifications off, "Display over other apps" shows anyway (see below).
        org.robolectric.Shadows.shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS);
        assertOptionalRows(false, false);

        final CalendarProfile profile = new CalendarProfile();
        profile.name = "Flight";
        profile.calendarId = 3;
        profile.taskListEnabled = true;
        profile.addProfile(context.getContentResolver());
        assertOptionalRows(true, false);

        profile.taskerEnabled = true;
        profile.updateProfile(context.getContentResolver());
        assertOptionalRows(true, true);
    }

    /** "Read contacts" shows once a task list has a picked contact, or while it is allowed. */
    @Test
    public void contactsPermissionShowsOnlyWhenUsed() {
        final Application context = ApplicationProvider.getApplicationContext();
        assertContactsRow(false);
        com.best.deskclock.mighty.tasklist.TaskLists.save(context, new com.best.deskclock.mighty.tasklist.TaskLists.TaskList(
            0, "Calls", java.util.List.of("Mum: +41 44 777 77 77"), java.util.List.of(),
            java.util.Map.of("+41447777777", "content://com.android.contacts/contacts/lookup/k/1")));
        assertContactsRow(true);
    }

    /** A tap on "Read contacts" asks for it; the row was shown but did nothing on a tap. */
    @Test
    public void contactsPermissionTapAsksForIt() {
        final Application context = ApplicationProvider.getApplicationContext();
        org.robolectric.Shadows.shadowOf(context).denyPermissions(android.Manifest.permission.READ_CONTACTS,
            android.Manifest.permission.READ_CALENDAR);
        com.best.deskclock.mighty.tasklist.TaskLists.save(context, new com.best.deskclock.mighty.tasklist.TaskLists.TaskList(
            0, "Calls", java.util.List.of("Mum: +41 44 777 77 77"), java.util.List.of(),
            java.util.Map.of("+41447777777", "content://com.android.contacts/contacts/lookup/k/1")));
        try (ActivityController<com.best.deskclock.settings.PermissionsManagementActivity> controller =
                 Robolectric.buildActivity(com.best.deskclock.settings.PermissionsManagementActivity.class).setup()) {
            ShadowLooper.idleMainLooper();
            final androidx.preference.PreferenceFragmentCompat fragment = (androidx.preference.PreferenceFragmentCompat)
                controller.get().getSupportFragmentManager().findFragmentById(R.id.content_frame);
            final androidx.preference.Preference row = fragment.findPreference(
                com.best.deskclock.settings.PreferencesKeys.KEY_CONTACTS_PERMISSION);
            assertNotNull(row);
            row.performClick();
            ShadowLooper.idleMainLooper();
            final org.robolectric.shadows.ShadowActivity.PermissionsRequest request =
                org.robolectric.Shadows.shadowOf(controller.get()).getLastRequestedPermission();
            assertNotNull("a tap asks for the permission", request);
            org.junit.Assert.assertArrayEquals(new String[]{android.Manifest.permission.READ_CONTACTS},
                request.requestedPermissions);
        }
    }

    /** Every permission row reacts to a tap, so no row can be shown without doing anything. */
    @Test
    public void everyPermissionRowHasATapAction() {
        try (ActivityController<com.best.deskclock.settings.PermissionsManagementActivity> controller =
                 Robolectric.buildActivity(com.best.deskclock.settings.PermissionsManagementActivity.class).setup()) {
            ShadowLooper.idleMainLooper();
            final androidx.preference.PreferenceFragmentCompat fragment = (androidx.preference.PreferenceFragmentCompat)
                controller.get().getSupportFragmentManager().findFragmentById(R.id.content_frame);
            final java.util.ArrayDeque<androidx.preference.PreferenceGroup> groups = new java.util.ArrayDeque<>();
            groups.add(fragment.getPreferenceScreen());
            int rows = 0;
            while (!groups.isEmpty()) {
                final androidx.preference.PreferenceGroup group = groups.poll();
                for (int i = 0; i < group.getPreferenceCount(); i++) {
                    final androidx.preference.Preference p = group.getPreference(i);
                    if (p instanceof androidx.preference.PreferenceGroup g) {
                        groups.add(g);
                    } else if (p instanceof com.best.deskclock.settings.custompreference.PermissionsManagementPreference) {
                        rows++;
                        assertNotNull(p.getKey() + " reacts to a tap", p.getOnPreferenceClickListener());
                    }
                }
            }
            org.junit.Assert.assertTrue(rows > 5);
        }
    }

    /** #102: with notifications off, "Display over other apps" lets the ringing screens open. */
    @Test
    public void displayOverOtherAppsShowsWhileNotificationsAreOff() {
        org.robolectric.Shadows.shadowOf((Application) ApplicationProvider.getApplicationContext())
            .denyPermissions(android.Manifest.permission.POST_NOTIFICATIONS);
        assertOptionalRows(true, false);
    }

    private static void assertContactsRow(boolean visible) {
        try (ActivityController<com.best.deskclock.settings.PermissionsManagementActivity> controller =
                 Robolectric.buildActivity(com.best.deskclock.settings.PermissionsManagementActivity.class).setup()) {
            ShadowLooper.idleMainLooper();
            final androidx.preference.PreferenceFragmentCompat fragment = (androidx.preference.PreferenceFragmentCompat)
                controller.get().getSupportFragmentManager().findFragmentById(R.id.content_frame);
            final androidx.preference.Preference row = fragment.findPreference(
                com.best.deskclock.settings.PreferencesKeys.KEY_CONTACTS_PERMISSION);
            assertNotNull(row);
            org.junit.Assert.assertEquals(visible, row.isVisible());
        }
    }

    private static void assertOptionalRows(boolean overlay, boolean tasker) {
        try (ActivityController<com.best.deskclock.settings.PermissionsManagementActivity> controller =
                 Robolectric.buildActivity(com.best.deskclock.settings.PermissionsManagementActivity.class).setup()) {
            ShadowLooper.idleMainLooper();
            final androidx.preference.PreferenceFragmentCompat fragment = (androidx.preference.PreferenceFragmentCompat)
                controller.get().getSupportFragmentManager().findFragmentById(R.id.content_frame);
            assertNotNull(fragment);
            final androidx.preference.Preference overlayPref = fragment.findPreference(
                com.best.deskclock.settings.PreferencesKeys.KEY_OVERLAY_PERMISSION);
            final androidx.preference.Preference taskerPref = fragment.findPreference(
                com.best.deskclock.settings.PreferencesKeys.KEY_TASKER_PERMISSION);
            assertNotNull(overlayPref);
            assertNotNull(taskerPref);
            org.junit.Assert.assertEquals(overlay, overlayPref.isVisible());
            org.junit.Assert.assertEquals(tasker, taskerPref.isVisible());
        }
    }

    /** Holding the drag handle starts a drag and never opens Clone/Test; a long press on the row opens them and never drags. */
    @Test
    public void dragHandleAndLongPressDoNotGetInTheWayOfEachOther() throws Exception {
        final Application context = ApplicationProvider.getApplicationContext();
        org.robolectric.Shadows.shadowOf(context).grantPermissions(android.Manifest.permission.READ_CALENDAR);
        for (String name : new String[] {"First", "Second"}) {
            final CalendarProfile profile = new CalendarProfile();
            profile.name = name;
            profile.calendarId = 3;
            profile.addProfile(context.getContentResolver());
        }
        try (ActivityController<androidx.appcompat.app.AppCompatActivity> controller =
                 Robolectric.buildActivity(androidx.appcompat.app.AppCompatActivity.class)) {
            controller.get().setTheme(R.style.Theme_DeskClock);
            controller.setup();
            final CalendarAlarmFragment fragment = new CalendarAlarmFragment();
            controller.get().getSupportFragmentManager().beginTransaction()
                .add(android.R.id.content, fragment).commitNow();
            for (int i = 0; i < 5; i++) {
                CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
                com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
                ShadowLooper.idleMainLooper();
            }
            final androidx.recyclerview.widget.RecyclerView list =
                fragment.requireView().findViewById(R.id.profiles_list);
            list.measure(android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(1920, android.view.View.MeasureSpec.EXACTLY));
            list.layout(0, 0, 1080, 1920);
            assertEquals(2, list.getAdapter().getItemCount());
            final android.view.View row = list.getChildAt(0);
            final android.view.View handle = row.findViewById(R.id.profile_drag_handle);
            assertEquals(android.view.View.VISIBLE, handle.getVisibility());

            // Hold the handle well past the long-press time: a drag starts, no Clone/Test bubbles.
            final long down = android.os.SystemClock.uptimeMillis();
            final android.view.MotionEvent press = android.view.MotionEvent.obtain(down, down,
                android.view.MotionEvent.ACTION_DOWN, handle.getWidth() / 2f, handle.getHeight() / 2f, 0);
            org.junit.Assert.assertTrue("the handle keeps its touch", handle.dispatchTouchEvent(press));
            ShadowLooper.idleMainLooper();
            ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS);
            org.junit.Assert.assertTrue("holding the handle drags", fragment.isDraggingProfile());
            org.junit.Assert.assertFalse("holding the handle opens no bubbles", fragment.isShowingProfileActions());
            org.junit.Assert.assertFalse("the row saw no long press", row.isPressed());
            press.recycle();
            final android.view.MotionEvent up = android.view.MotionEvent.obtain(down, down + 2000,
                android.view.MotionEvent.ACTION_UP, handle.getWidth() / 2f, handle.getHeight() / 2f, 0);
            list.dispatchTouchEvent(up);
            up.recycle();
            for (int i = 0; i < 3; i++) {
                CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
                ShadowLooper.idleMainLooper();
            }

            // A long press on the row opens Clone/Test and starts no drag.
            org.junit.Assert.assertTrue(list.getChildAt(0).performLongClick());
            ShadowLooper.idleMainLooper();
            org.junit.Assert.assertTrue("long press opens Clone/Test", fragment.isShowingProfileActions());
            org.junit.Assert.assertFalse("long press does not drag", fragment.isDraggingProfile());
        }
    }
}
