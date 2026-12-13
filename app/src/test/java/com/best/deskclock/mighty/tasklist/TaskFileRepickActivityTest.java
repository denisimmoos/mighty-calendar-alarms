// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.net.Uri;
import android.provider.DocumentsContract;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

/** One tap on a missing file: the picker opens where the file was, the pick goes into the same link. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "en-rUS")
public class TaskFileRepickActivityTest {

    private final Application mContext = ApplicationProvider.getApplicationContext();

    private Uri source(String name, String text) throws Exception {
        final File file = new File(mContext.getCacheDir(), name);
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
        return Uri.fromFile(file);
    }

    @Test
    public void thePickerOpensWhereTheFileWasAndThePickFillsTheLink() throws Exception {
        final Uri source = source("ticket.pdf", "old");
        final TaskLists.TaskFile ticket = TaskListFiles.copy(mContext, source).file();
        TaskLists.save(mContext, new TaskLists.TaskList(0, "Trip", List.of("Ticket"), List.of(ticket)));
        assertTrue(TaskListFiles.fileOf(mContext, ticket).delete());

        try (ActivityController<TaskFileRepickActivity> c = Robolectric.buildActivity(TaskFileRepickActivity.class,
                TaskFileRepickActivity.createIntent(mContext, ticket))) {
            c.get().setTheme(R.style.Theme_DeskClock);
            c.setup();
            final Intent picker = Shadows.shadowOf(c.get()).getNextStartedActivityForResult().intent;
            assertEquals(Intent.ACTION_OPEN_DOCUMENT, picker.getAction());
            assertEquals(source, androidx.core.content.IntentCompat.getParcelableExtra(picker, DocumentsContract.EXTRA_INITIAL_URI, Uri.class));

            final Uri picked = source("ticket-again.pdf", "new");
            Shadows.shadowOf(c.get()).receiveResult(picker, Activity.RESULT_OK, new Intent().setData(picked));
            for (int i = 0; i < 20 && !c.get().isFinishing(); i++) {
                Thread.sleep(50);
                ShadowLooper.idleMainLooper();
            }
            assertTrue(c.get().isFinishing());
        }
        assertTrue(TaskListFiles.canOpen(mContext, ticket));
        assertEquals("new", new String(Files.readAllBytes(TaskListFiles.fileOf(mContext, ticket).toPath()),
            StandardCharsets.UTF_8));
    }
}
