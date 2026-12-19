// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.Application;
import android.app.NotificationManager;
import android.content.ContentResolver;
import android.view.View;
import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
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

/**
 * The "Off until" lines of the profile editor's switches (task list, Tasker, Focus): a long press
 * turns the switch off until a set time, the line under it says until when, and the time is saved.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class EditorOffUntilTest {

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
        mProfile.ringAtStart = true;
        mProfile.focusEnabled = true;
        mProfile.addProfile(mCr);
    }

    @After
    public void drain() throws Exception {
        CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
        AppExecutors.getDiskIO().submit(() -> { }).get();
    }

    private static void settle() throws Exception {
        for (int i = 0; i < 3; i++) {
            AppExecutors.getDiskIO().submit(() -> { }).get();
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

    /** Long press, confirm the sheet's default, check the line, save; @return the saved profile */
    private CalendarProfile offUntil(int switchId, int lineId, int sheetTitle) throws Exception {
        try (ActivityController<CalendarProfileEditActivity> c = open()) {
            final MaterialSwitch sw = c.get().findViewById(switchId);
            final TextView line = c.get().findViewById(lineId);
            assertTrue(sw.isChecked());
            assertEquals(View.GONE, line.getVisibility());
            assertTrue(sw.performLongClick());
            settle();
            final View sheet = ShadowDialog.getLatestDialog().getWindow().getDecorView();
            assertEquals(mContext.getString(sheetTitle),
                ((TextView) sheet.findViewById(R.id.pause_title)).getText().toString());
            sheet.findViewById(R.id.pause_confirm).performClick();
            settle();
            assertFalse(sw.isChecked());
            assertEquals(View.VISIBLE, line.getVisibility());
            final String text = line.getText().toString();
            c.get().findViewById(R.id.save_button).performClick();
            settle();
            drain();
            final CalendarProfile saved = CalendarProfile.getProfile(mCr, mProfile.id);
            final long end = switchId == R.id.task_list_switch ? saved.taskListOffUntil
                : switchId == R.id.tasker_switch ? saved.taskerOffUntil : saved.focusOffUntil;
            assertTrue(end > System.currentTimeMillis());
            assertEquals(mContext.getString(R.string.calendar_pause_off_until,
                CalendarProfilePause.formatEnd(mContext, end)), text);
            return saved;
        }
    }

    @Test
    public void taskListOffUntil() throws Exception {
        mProfile.taskListEnabled = true;
        mProfile.updateProfile(mCr);
        assertFalse(offUntil(R.id.task_list_switch, R.id.task_list_off_until, R.string.task_list_sheet_title)
            .taskListEnabled);
    }

    @Test
    public void focusOffUntil() throws Exception {
        final CalendarProfile saved = offUntil(R.id.focus_switch, R.id.focus_off_until, R.string.focus_sheet_title);
        assertFalse(saved.focusEnabled);
        assertFalse(saved.isFocusOn(System.currentTimeMillis()));
        assertTrue(saved.isFocusOn(saved.focusOffUntil));
    }

    @Test
    public void focusSavesLetThroughAndShowsMissingAccess() throws Exception {
        Shadows.shadowOf(mContext.getSystemService(NotificationManager.class)).setNotificationPolicyAccessGranted(false);
        try (ActivityController<CalendarProfileEditActivity> c = open()) {
            assertEquals(View.VISIBLE, c.get().findViewById(R.id.focus_fields).getVisibility());
            assertEquals(View.VISIBLE, c.get().findViewById(R.id.focus_access_fields).getVisibility());
            final Chip alarmsOnly = c.get().findViewById(R.id.focus_alarms_only);
            assertTrue(alarmsOnly.isChecked());
            ((Chip) c.get().findViewById(R.id.focus_priority)).performClick();
            c.get().findViewById(R.id.save_button).performClick();
            settle();
        }
        drain();
        assertEquals(CalendarProfile.FOCUS_PRIORITY, CalendarProfile.getProfile(mCr, mProfile.id).focusFilter);

        Shadows.shadowOf(mContext.getSystemService(NotificationManager.class)).setNotificationPolicyAccessGranted(true);
        try (ActivityController<CalendarProfileEditActivity> c = open()) {
            assertEquals(View.GONE, c.get().findViewById(R.id.focus_access_fields).getVisibility());
            assertTrue(((Chip) c.get().findViewById(R.id.focus_priority)).isChecked());
        }
    }
}
