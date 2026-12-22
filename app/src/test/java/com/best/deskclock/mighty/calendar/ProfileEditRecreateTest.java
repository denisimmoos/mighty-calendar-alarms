// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.Activity;
import android.app.Application;
import android.content.ContentResolver;
import android.content.Intent;
import android.media.RingtoneManager;
import android.net.Uri;
import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.provider.CalendarProfile;
import com.google.android.material.materialswitch.MaterialSwitch;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.concurrent.CountDownLatch;

/** The profile editor rebuilt (rotation, little memory) before its profile is read (#134). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "en-rUS")
public class ProfileEditRecreateTest {

    private static final Uri SOUND = Uri.parse("content://media/internal/audio/media/7");

    private ContentResolver mCr;
    private CalendarProfile mProfile;
    private CountDownLatch mHold = new CountDownLatch(0);

    @Before
    public void setUp() {
        final Application context = ApplicationProvider.getApplicationContext();
        mCr = context.getContentResolver();
        shadowOf(context).grantPermissions(Manifest.permission.READ_CALENDAR);
        mProfile = new CalendarProfile();
        mProfile.name = "Work";
        mProfile.calendarId = 3;
        mProfile.calendarName = "Work";
        mProfile.titleRegex = "^Stand-up";
        mProfile.ringAtStart = true;
        mProfile.snoozeDuration = 7;
        mProfile.addProfile(mCr);
    }

    @After
    public void release() {
        mHold.countDown();
    }

    /** The profile is read only once {@link #letDiskGo} is called. */
    private void holdDisk() {
        final CountDownLatch hold = new CountDownLatch(1);
        mHold = hold;
        AppExecutors.getDiskIO().execute(() -> {
            try {
                hold.await();
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        });
    }

    private void letDiskGo() throws Exception {
        mHold.countDown();
        settle();
    }

    private static void settle() throws Exception {
        for (int i = 0; i < 3; i++) {
            AppExecutors.getDiskIO().submit(() -> { }).get();
            ShadowLooper.idleMainLooper();
        }
    }

    private ActivityController<CalendarProfileEditActivity> build() {
        final Application context = ApplicationProvider.getApplicationContext();
        return Robolectric.buildActivity(CalendarProfileEditActivity.class,
            CalendarProfileEditActivity.createIntent(context, mProfile.id)).setup();
    }

    private static TextView name(ActivityController<CalendarProfileEditActivity> c) {
        return c.get().findViewById(R.id.name_input);
    }

    private CalendarProfile save(ActivityController<CalendarProfileEditActivity> c) throws Exception {
        c.get().findViewById(R.id.save_button).performClick();
        settle();
        CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
        settle();
        return CalendarProfile.getProfile(mCr, mProfile.id);
    }

    @Test
    public void aSoundPickedBeforeTheProfileIsReadIsKept() throws Exception {
        try (ActivityController<CalendarProfileEditActivity> c = build()) {
            settle();
            name(c).setText("Early");
            c.get().findViewById(R.id.ringtone_button).performClick();
            final int request = shadowOf(c.get()).getNextStartedActivityForResult().requestCode;
            holdDisk();
            c.recreate();
            c.get().getActivityResultRegistry().dispatchResult(request, Activity.RESULT_OK,
                new Intent().putExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, SOUND));
            // Rebuilt once more before it is read.
            c.recreate();
            letDiskGo();
            final CalendarProfile saved = save(c);
            assertEquals("Early", saved.name);
            assertEquals(SOUND, saved.ringtone);
            assertEquals(7, saved.snoozeDuration);
        }
    }

    @Test
    public void rebuiltBeforeTheProfileIsReadShowsAndSavesTheStoredValues() throws Exception {
        holdDisk();
        try (ActivityController<CalendarProfileEditActivity> c = build()) {
            c.recreate();
            letDiskGo();
            assertEquals("Work", name(c).getText().toString());
            final CalendarProfile saved = save(c);
            assertEquals("^Stand-up", saved.titleRegex);
            assertTrue(saved.ringAtStart);
            assertEquals(7, saved.snoozeDuration);
        }
    }

    /** Without the permission, the option that changes the calendar goes off again. */
    @Test
    public void aDeniedPermissionStillSwitchesTheOptionOff() throws Exception {
        try (ActivityController<CalendarProfileEditActivity> c = build()) {
            settle();
            ((MaterialSwitch) c.get().findViewById(R.id.move_start_on_snooze_switch)).performClick();
            settle();
            final int request = shadowOf(c.get()).getLastRequestedPermission().requestCode;
            holdDisk();
            c.recreate();
            c.get().getActivityResultRegistry().dispatchResult(request, Activity.RESULT_OK, new Intent()
                .putExtra("androidx.activity.result.contract.extra.PERMISSIONS",
                    new String[]{Manifest.permission.WRITE_CALENDAR})
                .putExtra("androidx.activity.result.contract.extra.PERMISSION_GRANT_RESULTS", new int[]{-1}));
            letDiskGo();
            assertFalse(((MaterialSwitch) c.get().findViewById(R.id.move_start_on_snooze_switch)).isChecked());
        }
    }
}
