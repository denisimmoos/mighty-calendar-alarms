// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.uicomponents.A11yActions;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.util.ReflectionHelpers;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;

/** The task list editor: moving tasks, and the screen being rebuilt. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "en-rUS")
public class TaskListEditActivityTest {

    private final Application mContext = ApplicationProvider.getApplicationContext();
    private TaskLists.TaskList mList;

    @Before
    public void setUp() {
        mList = TaskLists.save(mContext, new TaskLists.TaskList(0, "Trip", List.of("A", "B", "C"),
            List.of(file("a"), TaskLists.TaskFile.NONE, file("c"))));
    }

    private static TaskLists.TaskFile file(String name) {
        return new TaskLists.TaskFile("content://files/" + name, name);
    }

    private static void settle() throws Exception {
        for (int i = 0; i < 3; i++) {
            AppExecutors.getDiskIO().submit(() -> { }).get();
            ShadowLooper.idleMainLooper();
        }
    }

    private ActivityController<TaskListEditActivity> build() {
        return Robolectric.buildActivity(TaskListEditActivity.class,
            TaskListEditActivity.createIntent(mContext, mList.id()));
    }

    private static RecyclerView rows(TaskListEditActivity activity) {
        final RecyclerView rows = activity.findViewById(R.id.task_list_tasks);
        rows.measure(View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(3000, View.MeasureSpec.EXACTLY));
        rows.layout(0, 0, 1000, 3000);
        return rows;
    }

    private static List<String> shown(TaskListEditActivity activity) {
        final RecyclerView rows = rows(activity);
        final List<String> texts = new ArrayList<>();
        for (int i = 0; i < rows.getAdapter().getItemCount(); i++) {
            texts.add(((TextView) rows.findViewHolderForAdapterPosition(i).itemView.findViewById(R.id.task_text))
                .getText().toString());
        }
        return texts;
    }

    private void save(TaskListEditActivity activity) throws Exception {
        activity.findViewById(R.id.task_list_save).performClick();
        settle();
        mList = TaskLists.get(mContext, mList.id());
    }

    /** One drag step from the first to the last row, as a fast drag gives it. */
    private static void dragFirstToLast(TaskListEditActivity activity) {
        final RecyclerView rows = rows(activity);
        final ItemTouchHelper helper = ReflectionHelpers.getField(activity, "mTouchHelper");
        final ItemTouchHelper.Callback callback = ReflectionHelpers.getField(helper, "mCallback");
        assertTrue(callback.onMove(rows, rows.findViewHolderForAdapterPosition(0),
            rows.findViewHolderForAdapterPosition(rows.getAdapter().getItemCount() - 1)));
    }

    @Test
    public void draggingPastTwoRowsKeepsTasksAndFilesTogether() throws Exception {
        try (ActivityController<TaskListEditActivity> c = build().setup()) {
            settle();
            assertEquals(List.of("A", "B", "C"), shown(c.get()));
            dragFirstToLast(c.get());
            assertEquals(List.of("B", "C", "A"), shown(c.get()));
            // Typing right after the move changes the task it is typed in.
            ((EditText) rows(c.get()).findViewHolderForAdapterPosition(1).itemView.findViewById(R.id.task_text))
                .setText("C2");
            save(c.get());
        }
        assertEquals(List.of("B", "C2", "A"), mList.tasks());
        assertEquals(List.of(TaskLists.TaskFile.NONE, file("c"), file("a")), mList.files());
    }

    /** Typing before the moved rows are laid out again, as while the finger still drags. */
    @Test
    public void typingDuringTheMoveChangesTheRightTask() throws Exception {
        try (ActivityController<TaskListEditActivity> c = build().setup()) {
            settle();
            final EditText first = rows(c.get()).findViewHolderForAdapterPosition(0).itemView
                .findViewById(R.id.task_text);
            dragFirstToLast(c.get());
            first.setText("A2");
            save(c.get());
        }
        assertEquals(List.of("B", "C", "A2"), mList.tasks());
    }

    @Test
    public void rebuiltBeforeTheListIsReadShowsTheListNotAnEmptyOne() throws Exception {
        final CountDownLatch hold = new CountDownLatch(1);
        AppExecutors.getDiskIO().execute(() -> {
            try {
                hold.await();
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        });
        try (ActivityController<TaskListEditActivity> c = build().setup()) {
            c.recreate();
            hold.countDown();
            settle();
            assertEquals("Trip", ((TextView) c.get().findViewById(R.id.task_list_name_input)).getText().toString());
            assertEquals(List.of("A", "B", "C"), shown(c.get()));
        } finally {
            hold.countDown();
        }
    }

    @Test
    public void rebuiltAfterAChangeKeepsTheChange() throws Exception {
        try (ActivityController<TaskListEditActivity> c = build().setup()) {
            settle();
            ((EditText) rows(c.get()).findViewHolderForAdapterPosition(1).itemView.findViewById(R.id.task_text))
                .setText("B2");
            c.recreate();
            settle();
            assertEquals(List.of("A", "B2", "C"), shown(c.get()));
        }
    }

    private static View handle(TaskListEditActivity activity, int position) {
        return rows(activity).findViewHolderForAdapterPosition(position).itemView.findViewById(R.id.task_drag_handle);
    }

    /** With a screen reader the handle offers the moves that are possible, also after a change (#145). */
    @Test
    public void tasksMoveWithAScreenReader() throws Exception {
        try (ActivityController<TaskListEditActivity> c = build().setup()) {
            settle();
            assertEquals(List.of("Move down"), A11yActions.labels(handle(c.get(), 0)));
            assertEquals(List.of("Move up", "Move down"), A11yActions.labels(handle(c.get(), 1)));
            assertEquals(List.of("Move up"), A11yActions.labels(handle(c.get(), 2)));
            assertTrue(A11yActions.perform(handle(c.get(), 0), "Move down"));
            assertEquals(List.of("B", "A", "C"), shown(c.get()));
            assertEquals(List.of("Move down"), A11yActions.labels(handle(c.get(), 0)));
            assertEquals(List.of("Move up", "Move down"), A11yActions.labels(handle(c.get(), 1)));
            assertTrue(A11yActions.perform(handle(c.get(), 2), "Move up"));
            assertEquals(List.of("B", "C", "A"), shown(c.get()));
            c.get().findViewById(R.id.task_list_add).performClick();
            settle();
            assertEquals(List.of("Move up", "Move down"), A11yActions.labels(handle(c.get(), 2)));
            rows(c.get()).findViewHolderForAdapterPosition(3).itemView.findViewById(R.id.task_remove).performClick();
            settle();
            assertEquals(List.of("Move up"), A11yActions.labels(handle(c.get(), 2)));
            save(c.get());
        }
        assertEquals(List.of("B", "C", "A"), mList.tasks());
        assertEquals(List.of(TaskLists.TaskFile.NONE, file("c"), file("a")), mList.files());
    }

    /** All three controls are 48 dp, and a narrow phone still has room for the text. */
    @Test
    @Config(qualifiers = "en-rUS-w320dp-h640dp")
    public void theControlsAreLargeEnoughOnANarrowPhone() throws Exception {
        try (ActivityController<TaskListEditActivity> c = build().setup()) {
            settle();
            final float dp = mContext.getResources().getDisplayMetrics().density;
            final RecyclerView rows = c.get().findViewById(R.id.task_list_tasks);
            rows.measure(View.MeasureSpec.makeMeasureSpec(Math.round((320 - 32) * dp), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(3000, View.MeasureSpec.EXACTLY));
            rows.layout(0, 0, Math.round((320 - 32) * dp), 3000);
            final View row = rows.findViewHolderForAdapterPosition(0).itemView;
            for (int id : new int[]{R.id.task_drag_handle, R.id.task_file, R.id.task_remove}) {
                assertTrue(row.findViewById(id).getWidth() >= 48 * dp);
                assertTrue(row.findViewById(id).getHeight() >= 48 * dp);
            }
            assertEquals(144, row.findViewById(R.id.task_text).getWidth() / dp, 0.5f);
            assertEquals(row.getWidth(), row.findViewById(R.id.task_remove).getRight());
        }
    }
}
