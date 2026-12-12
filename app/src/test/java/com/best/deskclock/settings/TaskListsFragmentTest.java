// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.DialogInterface;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.preference.PreferenceCategory;
import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.mighty.tasklist.TaskListImport;
import com.best.deskclock.mighty.tasklist.TaskLists;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

/** Settings > Task lists: the rows and the text list import. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "en-rUS")
public class TaskListsFragmentTest {

    private final Application mContext = ApplicationProvider.getApplicationContext();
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
            com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
            ShadowLooper.idleMainLooper();
        }
    }

    private TaskListsFragment open() throws Exception {
        mController = Robolectric.buildActivity(SettingsActivity.class, new android.content.Intent(
            mContext, SettingsActivity.class).putExtra(SettingsActivity.EXTRA_OPEN_TASK_LISTS, true)).setup();
        settle();
        for (Fragment f : mController.get().getSupportFragmentManager().getFragments()) {
            if (f instanceof TaskListsFragment lists) {
                return lists;
            }
        }
        throw new AssertionError("No Task lists screen");
    }

    @Test
    public void showsTheReadyMadeLists() throws Exception {
        final TaskListsFragment fragment = open();
        final PreferenceCategory list = fragment.findPreference("key_task_lists_list");
        assertEquals("Pre-flight checklist", list.getPreference(0).getTitle().toString());
        assertEquals("5 tasks · not used", list.getPreference(0).getSummary().toString());
        assertEquals("Grocery list", list.getPreference(1).getTitle().toString());
    }

    @Test
    public void aBadFileSaysWhichLineAndImportsNothing() throws Exception {
        final TaskListsFragment fragment = open();
        fragment.showImport(TaskListImport.parse("a.txt", "- one\ntwo", 10));
        final AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
        final String message = ((TextView) dialog.findViewById(android.R.id.message)).getText().toString();
        assertTrue(message, message.startsWith("Line 2 is no task"));
        assertEquals(2, TaskLists.getAll(mContext).size());
    }

    @Test
    public void aGoodFileIsImportedAfterThePreview() throws Exception {
        final TaskListsFragment fragment = open();
        fragment.showImport(TaskListImport.parse("Leaving home.txt", "- Keys\n- Stove off", 10));
        final AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        settle();
        final TaskLists.TaskList imported = TaskLists.getAll(mContext).get(2);
        assertEquals("Leaving home", imported.name());
        assertEquals(java.util.List.of("Keys", "Stove off"), imported.tasks());
        assertEquals(mContext.getString(R.string.task_lists_import_default_name),
            "Imported list");
    }
}
