// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.Application;
import android.content.ContentResolver;
import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.mighty.tasker.CalendarTasker;
import com.best.deskclock.mighty.tasker.TaskerBridgeTest;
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
import org.robolectric.shadows.ShadowLooper;

/** The Tasker section of the profile editor (#77), with and without Tasker on the phone. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class TaskerEditorTest {

    private Application mContext;
    private ContentResolver mCr;
    private CalendarProfile mProfile;

    @Before
    public void setUp() {
        mContext = ApplicationProvider.getApplicationContext();
        mCr = mContext.getContentResolver();
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.READ_CALENDAR);
        mProfile = new CalendarProfile();
        mProfile.name = "Work";
        mProfile.calendarId = 3;
        mProfile.calendarName = "Work";
        mProfile.titleRegex = "^Alarm:";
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
    public void withoutTaskerTheSwitchIsGrayedOutAndTheWebsiteIsLinked() throws Exception {
        try (ActivityController<CalendarProfileEditActivity> c = open()) {
            final MaterialSwitch taskerSwitch = c.get().findViewById(R.id.tasker_switch);
            assertFalse(taskerSwitch.isChecked());
            assertFalse(taskerSwitch.isEnabled());
            assertEquals(View.GONE, c.get().findViewById(R.id.tasker_fields).getVisibility());
            assertEquals(View.VISIBLE, c.get().findViewById(R.id.tasker_status_fields).getVisibility());
            assertEquals(mContext.getString(R.string.tasker_missing),
                ((TextView) c.get().findViewById(R.id.tasker_status_text)).getText().toString());
            c.get().findViewById(R.id.tasker_status_button).performClick();
            final Intent opened = Shadows.shadowOf(mContext).getNextStartedActivity();
            assertEquals(Intent.ACTION_VIEW, opened.getAction());
            assertEquals("https://tasker.joaoapps.com", opened.getDataString());
        }
    }

    @Test
    public void withTaskerTheOptionsShowWhenSwitchedOnAndAreSaved() throws Exception {
        TaskerBridgeTest.installTasker(mContext, true);
        try (ActivityController<CalendarProfileEditActivity> c = open()) {
            final MaterialSwitch taskerSwitch = c.get().findViewById(R.id.tasker_switch);
            assertTrue(taskerSwitch.isEnabled());
            assertEquals(View.GONE, c.get().findViewById(R.id.tasker_status_fields).getVisibility());
            taskerSwitch.setChecked(true);
            settle();
            assertEquals(View.VISIBLE, c.get().findViewById(R.id.tasker_fields).getVisibility());
            // Every option starts off.
            assertFalse(((Chip) c.get().findViewById(R.id.tasker_when_start)).isChecked());
            assertFalse(((MaterialSwitch) c.get().findViewById(R.id.tasker_on_snooze_switch)).isChecked());
            assertFalse(((MaterialSwitch) c.get().findViewById(R.id.tasker_on_snooze_ring_switch)).isChecked());
            // Only the alarms switched on under Timing can be picked.
            assertTrue(c.get().findViewById(R.id.tasker_when_start).isEnabled());
            assertFalse(c.get().findViewById(R.id.tasker_when_before_start).isEnabled());
            assertFalse(c.get().findViewById(R.id.tasker_when_end).isEnabled());

            // The task button opens Tasker's list; the picked name comes back.
            c.get().findViewById(R.id.tasker_task_button).performClick();
            final Intent pick = Shadows.shadowOf(mContext).getNextStartedActivity();
            assertEquals("net.dinglisch.android.tasker.ACTION_TASK_SELECT", pick.getAction());
            Shadows.shadowOf(c.get()).receiveResult(pick, android.app.Activity.RESULT_OK,
                new Intent().setData(Uri.parse("Lights on")));
            settle();
            assertEquals(mContext.getString(R.string.tasker_task_button, "Lights on"),
                ((TextView) c.get().findViewById(R.id.tasker_task_button)).getText().toString());

            ((Chip) c.get().findViewById(R.id.tasker_when_start)).setChecked(true);
            ((MaterialSwitch) c.get().findViewById(R.id.tasker_on_snooze_switch)).setChecked(true);
            c.get().findViewById(R.id.save_button).performClick();
            settle();
        }
        drain();
        final CalendarProfile saved = CalendarProfile.getProfile(mCr, mProfile.id);
        assertTrue(saved.taskerEnabled);
        assertEquals("Lights on", saved.taskerTask);
        assertEquals(CalendarTasker.WHEN_START, saved.taskerWhen);
        assertTrue(saved.taskerOnSnooze);
        assertFalse(saved.taskerOnSnoozeRing);
    }

    @Test
    public void switchedOnWithoutTaskOrAlarmItIsNotSaved() throws Exception {
        TaskerBridgeTest.installTasker(mContext, true);
        try (ActivityController<CalendarProfileEditActivity> c = open()) {
            ((MaterialSwitch) c.get().findViewById(R.id.tasker_switch)).setChecked(true);
            settle();
            c.get().findViewById(R.id.save_button).performClick();
            settle();
            assertFalse(c.get().isFinishing());
        }
        assertFalse(CalendarProfile.getProfile(mCr, mProfile.id).taskerEnabled);
    }

    @Test
    public void longPressTurnsTheTaskOffUntilASetTime() throws Exception {
        TaskerBridgeTest.installTasker(mContext, true);
        mProfile.taskerEnabled = true;
        mProfile.taskerTask = "Lights on";
        mProfile.taskerWhen = CalendarTasker.WHEN_START;
        mProfile.updateProfile(mCr);
        final long before = System.currentTimeMillis();
        final String offUntilText;
        try (ActivityController<CalendarProfileEditActivity> c = open()) {
            final MaterialSwitch taskerSwitch = c.get().findViewById(R.id.tasker_switch);
            assertTrue(taskerSwitch.isChecked());
            assertTrue(taskerSwitch.performLongClick());
            settle();
            // The same "Off until" sheet as every switch; its default is "Until tomorrow".
            final View sheet = org.robolectric.shadows.ShadowDialog.getLatestDialog().getWindow().getDecorView();
            assertEquals(mContext.getString(R.string.tasker_sheet_title),
                ((TextView) sheet.findViewById(R.id.pause_title)).getText().toString());
            sheet.findViewById(R.id.pause_confirm).performClick();
            settle();
            assertFalse(taskerSwitch.isChecked());
            assertEquals(View.VISIBLE, c.get().findViewById(R.id.tasker_off_until).getVisibility());
            offUntilText = ((TextView) c.get().findViewById(R.id.tasker_off_until)).getText().toString();
            assertEquals(View.GONE, c.get().findViewById(R.id.tasker_fields).getVisibility());
            c.get().findViewById(R.id.save_button).performClick();
            settle();
        }
        drain();
        final CalendarProfile saved = CalendarProfile.getProfile(mCr, mProfile.id);
        assertFalse(saved.taskerEnabled);
        assertTrue(saved.taskerOffUntil > before);
        assertEquals(mContext.getString(R.string.calendar_pause_off_until,
            CalendarProfilePause.formatEnd(mContext, saved.taskerOffUntil)), offUntilText);
        assertFalse(saved.isTaskerOn(before));
        // It is on again by itself once the time has come; the task and choices stay.
        assertTrue(saved.isTaskerOn(saved.taskerOffUntil));
        assertEquals("Lights on", saved.taskerTask);
        assertEquals(CalendarTasker.WHEN_START, saved.taskerWhen);
    }

    @Test
    public void switchingOnByHandEndsTheOffUntil() {
        final CalendarProfile p = new CalendarProfile();
        p.taskerEnabled = true;
        p.taskerOffUntil = System.currentTimeMillis() + 3_600_000L;
        p.addProfile(mCr);
        assertEquals(0, CalendarProfile.getProfile(mCr, p.id).taskerOffUntil);
    }

    @Test
    public void aDeletedProfileShowsItsTaskReadOnly() throws Exception {
        TaskerBridgeTest.installTasker(mContext, true);
        mProfile.taskerEnabled = true;
        mProfile.taskerTask = "Lights on";
        mProfile.taskerWhen = CalendarTasker.WHEN_START;
        mProfile.updateProfile(mCr);
        CalendarProfile.markDeleted(mCr, mProfile.id, System.currentTimeMillis());
        try (ActivityController<CalendarProfileEditActivity> c = Robolectric.buildActivity(
            CalendarProfileEditActivity.class, CalendarProfileEditActivity.createDeletedIntent(mContext, mProfile.id))
            .setup()) {
            ProfileEditTestUtil.awaitLoaded();
            settle();
            final MaterialSwitch taskerSwitch = c.get().findViewById(R.id.tasker_switch);
            assertTrue(taskerSwitch.isChecked());
            assertFalse(taskerSwitch.isEnabled());
            assertFalse(taskerSwitch.performLongClick());
        }
    }

    @Test
    public void withoutPermissionTheNoteAsksForIt() throws Exception {
        TaskerBridgeTest.installTasker(mContext, false);
        mProfile.taskerEnabled = true;
        mProfile.taskerTask = "Lights on";
        mProfile.taskerWhen = CalendarTasker.WHEN_START;
        mProfile.updateProfile(mCr);
        try (ActivityController<CalendarProfileEditActivity> c = open()) {
            assertEquals(View.VISIBLE, c.get().findViewById(R.id.tasker_status_fields).getVisibility());
            assertEquals(mContext.getString(R.string.tasker_status_no_permission),
                ((TextView) c.get().findViewById(R.id.tasker_status_text)).getText().toString());
            assertEquals(mContext.getString(R.string.tasker_button_allow),
                ((TextView) c.get().findViewById(R.id.tasker_status_button)).getText().toString());
        }
    }
}
