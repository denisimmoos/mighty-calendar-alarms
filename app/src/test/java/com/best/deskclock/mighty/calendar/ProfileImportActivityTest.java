// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.ContentResolver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;

import androidx.appcompat.app.AlertDialog;
import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.provider.CalendarProfile;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

/** Tapping a .mca file opens MCA, asks, then imports the profile (#116). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class ProfileImportActivityTest {

    private final Context mContext = ApplicationProvider.getApplicationContext();
    private final ContentResolver mCr = mContext.getContentResolver();

    @After
    public void waitForWork() throws Exception {
        drain();
    }

    private static void drain() throws Exception {
        for (int i = 0; i < 4; i++) {
            CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
            com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
            ShadowLooper.idleMainLooper();
        }
    }

    private Uri fileWithProfile(String name) throws Exception {
        final CalendarProfile source = new CalendarProfile();
        source.name = name;
        source.titleRegex = "^Alarm:";
        source.calendarId = -1;
        final String text = ProfileFile.toText(mContext, source);
        final Uri uri = Uri.parse("content://com.example.files/document/" + name + ".json.mca");
        Shadows.shadowOf(mCr).registerInputStream(uri,
            new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
        return uri;
    }

    private ActivityController<ProfileImportActivity> open(Uri uri) {
        final ActivityController<ProfileImportActivity> c = Robolectric.buildActivity(ProfileImportActivity.class,
            new Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/octet-stream"));
        c.get().setTheme(R.style.Theme_DeskClock);
        return c.setup();
    }

    @Test
    public void importsOnlyAfterImportIsTapped() throws Exception {
        try (ActivityController<ProfileImportActivity> c = open(fileWithProfile("Shared"))) {
            drain();
            final AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
            assertTrue(dialog.isShowing());
            assertEquals(0, CalendarProfile.getProfiles(mCr).size());
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            drain();
            assertEquals(1, CalendarProfile.getProfiles(mCr).size());
            assertEquals("Shared", CalendarProfile.getProfiles(mCr).get(0).name);
            assertTrue(c.get().isFinishing());
        }
    }

    @Test
    public void cancelImportsNothing() throws Exception {
        try (ActivityController<ProfileImportActivity> c = open(fileWithProfile("Shared"))) {
            drain();
            ((AlertDialog) ShadowDialog.getLatestDialog()).getButton(DialogInterface.BUTTON_NEGATIVE).performClick();
            drain();
            assertEquals(0, CalendarProfile.getProfiles(mCr).size());
            assertTrue(c.get().isFinishing());
        }
    }

    @Test
    public void rawFilePathsAreNotRead() {
        assertFalse(ProfileImportActivity.isReadable(Uri.parse("file:///data/data/x/profile.json.mca")));
        assertFalse(ProfileImportActivity.isReadable(null));
        assertTrue(ProfileImportActivity.isReadable(Uri.parse("content://x/y.json.mca")));
        try (ActivityController<ProfileImportActivity> c = open(Uri.parse("file:///sdcard/a.json.mca"))) {
            assertTrue(c.get().isFinishing());
        }
    }

    /** The new file filters leave the app's launcher icon alone: DeskClock is still the one entry. */
    @Test
    public void launcherEntryStays() {
        final Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .setPackage(mContext.getPackageName());
        final var found = mContext.getPackageManager().queryIntentActivities(launcher, 0);
        assertEquals(1, found.size());
        assertEquals(com.best.deskclock.DeskClock.class.getName(), found.get(0).activityInfo.name);
    }

    @Test
    public void mcaFilesOpenWithMca() {
        final Intent view = new Intent(Intent.ACTION_VIEW)
            .setDataAndType(Uri.parse("content://com.example.files/root/Work.json.mca"), "application/octet-stream");
        final var found = mContext.getPackageManager().queryIntentActivities(view, 0);
        assertTrue(found.stream().anyMatch(r -> r.activityInfo.name.equals(ProfileImportActivity.class.getName())));
        // Photos and other typed files are not offered to MCA.
        final Intent photo = new Intent(Intent.ACTION_VIEW)
            .setDataAndType(Uri.parse("content://com.example.files/root/photo.png"), "image/png");
        assertFalse(mContext.getPackageManager().queryIntentActivities(photo, 0).stream()
            .anyMatch(r -> r.activityInfo.name.equals(ProfileImportActivity.class.getName())));
        // #123: nor any other file of unknown type.
        final Intent other = new Intent(Intent.ACTION_VIEW)
            .setDataAndType(Uri.parse("content://com.example.files/root/document/42"), "application/octet-stream");
        assertFalse(mContext.getPackageManager().queryIntentActivities(other, 0).stream()
            .anyMatch(r -> r.activityInfo.name.equals(ProfileImportActivity.class.getName())));
    }
}
