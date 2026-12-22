// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.DialogInterface;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.preference.PreferenceCategory;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.mighty.tasklist.TaskListImport;
import com.best.deskclock.mighty.tasklist.TaskLists;
import com.best.deskclock.uicomponents.A11yActions;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.util.ReflectionHelpers;

import java.util.List;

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

    /** #128: another app's file that never comes doesn't hold up the app's background thread. */
    @Test
    public void hangingFileSaysItCantBeReadAndBlocksNothing() throws Exception {
        final TaskListsFragment fragment = open();
        final java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        final android.net.Uri uri = android.net.Uri.parse("content://com.example.files/document/hangs.txt");
        org.robolectric.Shadows.shadowOf(mContext.getContentResolver()).registerInputStream(uri,
            new java.io.InputStream() {
                @Override
                public int read() {
                    try {
                        release.await(60, java.util.concurrent.TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    return -1;
                }
            });
        try {
            fragment.readImport(uri);
            com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { })
                .get(10, java.util.concurrent.TimeUnit.SECONDS);
            ShadowLooper.idleMainLooper(com.best.deskclock.base.ForeignFileReader.TIMEOUT_MS + 1000,
                java.util.concurrent.TimeUnit.MILLISECONDS);
            final AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
            final String message = ((TextView) dialog.findViewById(android.R.id.message)).getText().toString();
            assertTrue(message, message.startsWith(mContext.getString(R.string.task_lists_import_unreadable)));
        } finally {
            release.countDown();
        }
    }

    /** Lists A, B, C besides the two ready-made ones, which come first. */
    private void addLists() {
        for (String name : new String[]{"A", "B", "C"}) {
            TaskLists.save(mContext, new TaskLists.TaskList(0, name, List.of("x")));
        }
    }

    private List<String> stored() {
        final List<String> names = new java.util.ArrayList<>();
        for (TaskLists.TaskList list : TaskLists.getAll(mContext)) {
            names.add(list.name());
        }
        return names.subList(2, names.size());
    }

    private static RecyclerView.ViewHolder row(RecyclerView rows, String title) {
        rows.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(6000, View.MeasureSpec.EXACTLY));
        rows.layout(0, 0, 1080, 6000);
        for (int i = 0; i < rows.getChildCount(); i++) {
            final TextView text = rows.getChildAt(i).findViewById(android.R.id.title);
            if (text != null && title.contentEquals(text.getText())) {
                return rows.getChildViewHolder(rows.getChildAt(i));
            }
        }
        throw new AssertionError("No row " + title);
    }

    /** One drag step from A past B to C, as a fast drag gives it (#133). */
    @Test
    public void draggingPastTwoRowsSavesTheOrderShown() throws Exception {
        addLists();
        final RecyclerView rows = open().getListView();
        final RecyclerView.ViewHolder a = row(rows, "A");
        final ItemTouchHelper helper = ReflectionHelpers.getField(
            mController.get().getSupportFragmentManager().getFragments().stream()
                .filter(f -> f instanceof TaskListsFragment).findFirst().orElseThrow(), "mTouchHelper");
        final ItemTouchHelper.Callback callback = ReflectionHelpers.getField(helper, "mCallback");
        assertTrue(callback.onMove(rows, a, row(rows, "C")));
        callback.clearView(rows, a);
        settle();
        assertEquals(List.of("B", "C", "A"), stored());
    }

    /** The order can be changed with a screen reader (#145). */
    @Test
    public void listsMoveWithAScreenReader() throws Exception {
        addLists();
        final RecyclerView rows = open().getListView();
        assertEquals(List.of("Move down"), A11yActions.labels(row(rows, "Pre-flight checklist").itemView));
        assertEquals(List.of("Move up", "Move down"), A11yActions.labels(row(rows, "B").itemView));
        assertEquals(List.of("Move up"), A11yActions.labels(row(rows, "C").itemView));
        assertTrue(A11yActions.perform(row(rows, "C").itemView, "Move up"));
        settle();
        assertEquals(List.of("A", "C", "B"), stored());
        assertEquals(List.of("Move up"), A11yActions.labels(row(rows, "B").itemView));
    }
}
