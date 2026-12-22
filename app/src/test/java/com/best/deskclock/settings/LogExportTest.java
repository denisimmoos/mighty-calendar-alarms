// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.Utils;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowToast;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Issue #148: a log export that failed must not say "completed" nor offer to delete the logs.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class LogExportTest {

    private static void settle() throws Exception {
        for (int i = 0; i < 3; i++) {
            AppExecutors.getDiskIO().submit(() -> { }).get();
            ShadowLooper.idleMainLooper();
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    public void aFailedExportSaysSoAndKeepsTheLogs() throws Exception {
        final ActivityController<SettingsActivity> controller =
            Robolectric.buildActivity(SettingsActivity.class).setup();
        settle();
        final Activity activity = controller.get();
        final AboutFragment fragment = new AboutFragment();
        controller.get().getSupportFragmentManager().beginTransaction()
            .replace(R.id.content_frame, fragment).commitNow();
        Files.write(new File(Utils.getSafeStorageContext(activity).getFilesDir(), "log_utils_logs.txt").toPath(),
            "a line".getBytes(StandardCharsets.UTF_8));
        ShadowDialog.reset();

        final Field export = AboutFragment.class.getDeclaredField("exportLogs");
        export.setAccessible(true);
        final Intent picker = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        ((ActivityResultLauncher<Intent>) export.get(fragment)).launch(picker);
        shadowOf(activity).receiveResult(shadowOf(activity).getNextStartedActivityForResult().intent,
            Activity.RESULT_OK, new Intent().setData(Uri.parse("file:///no/such/folder/logs.zip")));
        settle();

        assertNull("Offers to delete the logs", ShadowDialog.getLatestDialog());
        final TextView toast = ShadowToast.getLatestToast().getView().findViewById(R.id.toast_text);
        assertEquals(activity.getString(R.string.toast_message_backup_error), toast.getText().toString());
        assertFalse(LogUtils.getSavedLocalLogs(activity).isEmpty());
        controller.pause().stop().destroy();
    }
}
