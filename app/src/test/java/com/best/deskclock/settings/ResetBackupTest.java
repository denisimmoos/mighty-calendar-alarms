// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.lang.reflect.Method;
import java.util.Set;
import java.util.zip.ZipFile;

/** "Reset settings" saves a full backup first and resets only once it is written. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "en-rGB")
public class ResetBackupTest {

    private static final String MARKER = "reset_backup_test_marker";

    @Rule
    public TemporaryFolder mTemp = new TemporaryFolder();

    private ActivityController<SettingsActivity> mController;

    @After
    public void tearDown() throws Exception {
        settle();
        if (mController != null) {
            mController.pause().stop().destroy();
        }
    }

    private static void settle() throws Exception {
        for (int i = 0; i < 3; i++) {
            AppExecutors.getDiskIO().submit(() -> { }).get();
            ShadowLooper.idleMainLooper();
        }
    }

    private SharedPreferences prefs() {
        return DeskClockApplication.getDefaultSharedPreferences(mController.get());
    }

    /** Confirms the reset dialog and returns the file picker it opens. */
    private Intent confirmReset() throws Exception {
        mController = Robolectric.buildActivity(SettingsActivity.class).setup();
        settle();
        final AboutFragment fragment = new AboutFragment();
        mController.get().getSupportFragmentManager().beginTransaction()
            .replace(R.id.content_frame, fragment).commitNow();
        settle();
        prefs().edit().putBoolean(MARKER, true).commit();

        final Method confirm = AboutFragment.class.getDeclaredMethod("backUpThenReset");
        confirm.setAccessible(true);
        confirm.invoke(fragment);
        settle();

        final Intent picker = shadowOf(mController.get()).getNextStartedActivity();
        assertNotNull("No file picker for the backup", picker);
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, picker.getAction());
        assertTrue(picker.getStringExtra(Intent.EXTRA_TITLE).contains("backup_before_reset"));
        return picker;
    }

    @Test
    public void cancellingTheBackupCancelsTheReset() throws Exception {
        final Intent picker = confirmReset();
        assertTrue("Reset ran before the backup", prefs().getBoolean(MARKER, false));

        shadowOf(mController.get()).receiveResult(picker, Activity.RESULT_CANCELED, null);
        settle();

        assertTrue("Reset ran without a backup", prefs().getBoolean(MARKER, false));
    }

    @Test
    public void resetRunsAfterTheBackupIsWritten() throws Exception {
        final Intent picker = confirmReset();
        final File backup = mTemp.newFile("before-reset.zip");

        shadowOf(mController.get()).receiveResult(picker, Activity.RESULT_OK,
            new Intent().setData(Uri.fromFile(backup)));
        settle();

        assertTrue("Backup is empty", backup.length() > 0);
        try (ZipFile zip = new ZipFile(backup)) {
            assertTrue("Backup has no entries", zip.size() > 0);
        }
        assertFalse("Settings were not reset", prefs().contains(MARKER));
    }

    /** Issue #143: the reset still works when the screen was left meanwhile. */
    @Test
    public void soundPermissionsAreReleasedWithoutTheScreen() {
        final Application context = ApplicationProvider.getApplicationContext();
        final AboutFragment left = new AboutFragment();
        left.mPrefs = DeskClockApplication.getDefaultSharedPreferences(context);
        left.mPrefs.edit().putStringSet("ringtone_ids", Set.of("0"))
            .putString("ringtone_uri_0", "content://media/external/audio/1").commit();

        left.releaseAllCustomRingtonePermissions(context);
    }
}
