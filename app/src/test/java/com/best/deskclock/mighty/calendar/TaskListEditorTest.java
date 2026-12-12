// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.Application;
import android.content.ContentResolver;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.mighty.tasker.CalendarTasker;
import com.best.deskclock.mighty.tasklist.TaskLists;
import com.best.deskclock.provider.CalendarProfile;
import com.google.android.material.chip.Chip;
import com.google.android.material.materialswitch.MaterialSwitch;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

/** The Task list section of the profile editor. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "en-rUS")
public class TaskListEditorTest {

    private Application mContext;
    private ContentResolver mCr;
    private CalendarProfile mProfile;

    @Before
    public void setUp() {
        mContext = ApplicationProvider.getApplicationContext();
        mCr = mContext.getContentResolver();
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.READ_CALENDAR);
        mProfile = new CalendarProfile();
        mProfile.name = "Flights";
        mProfile.calendarId = 3;
        mProfile.calendarName = "Travel";
        mProfile.titleRegex = "^Flight";
        mProfile.ringAtStart = true;
        mProfile.addProfile(mCr);
    }

    @After
    public void drain() throws Exception {
        CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
        com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
    }

    private static void settle() throws Exception {
        for (int i = 0; i < 3; i++) {
            com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
            ShadowLooper.idleMainLooper();
        }
    }

    private ActivityController<CalendarProfileEditActivity> open() throws Exception {
        final ActivityController<CalendarProfileEditActivity> c = Robolectric.buildActivity(
            CalendarProfileEditActivity.class, CalendarProfileEditActivity.createIntent(mContext, mProfile.id)).setup();
        ProfileEditTestUtil.awaitLoaded();
        settle();
        return c;
    }

    @Test
    public void offByDefaultThenPickTheListAndSave() throws Exception {
        final long preset = TaskLists.getAll(mContext).get(0).id();
        try (ActivityController<CalendarProfileEditActivity> c = open()) {
            final MaterialSwitch on = c.get().findViewById(R.id.task_list_switch);
            assertFalse(on.isChecked());
            assertEquals(View.GONE, c.get().findViewById(R.id.task_list_fields).getVisibility());
            on.setChecked(true);
            settle();
            assertEquals(View.VISIBLE, c.get().findViewById(R.id.task_list_fields).getVisibility());
            // Switched on, the start is chosen; only alarms switched on under Timing can be picked.
            assertTrue(((Chip) c.get().findViewById(R.id.task_list_when_start)).isChecked());
            assertFalse(c.get().findViewById(R.id.task_list_when_end).isEnabled());

            // Without a list, Save says so and keeps the editor open.
            c.get().findViewById(R.id.save_button).performClick();
            settle();
            assertFalse(c.get().isFinishing());

            c.get().findViewById(R.id.task_list_button).performClick();
            settle();
            final AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
            dialog.getListView().performItemClick(null, 0, 0);
            settle();
            assertEquals("Task list: Pre-flight checklist",
                ((TextView) c.get().findViewById(R.id.task_list_button)).getText().toString());
            c.get().findViewById(R.id.save_button).performClick();
            settle();
        }
        drain();
        final CalendarProfile saved = CalendarProfile.getProfile(mCr, mProfile.id);
        assertTrue(saved.taskListEnabled);
        assertEquals(preset, saved.taskListId);
        assertEquals(CalendarTasker.WHEN_START, saved.taskListWhen);
    }
}
