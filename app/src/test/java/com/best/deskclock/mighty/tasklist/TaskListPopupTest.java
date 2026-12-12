// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.mighty.calendar.CalendarAlarmLog;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.List;

/** The pop-up: OK only with every task ticked, X keeps the ticks, OK finishes and logs the list. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "en-rUS")
public class TaskListPopupTest {

    private final Application mContext = ApplicationProvider.getApplicationContext();

    private static void drain() throws Exception {
        for (int i = 0; i < 4; i++) {
            AppExecutors.getDiskIO().submit(() -> { }).get();
            ShadowLooper.idleMainLooper();
        }
    }

    private TaskListRuns.Run run(long alarmId) {
        final TaskListRuns.Run run = new TaskListRuns.Run();
        run.alarmId = alarmId;
        run.profileId = 7;
        run.profileName = "Flights";
        run.eventKey = "1_2";
        run.eventTitle = "LX 1234";
        run.listName = "Pre-flight checklist";
        run.tasks = new java.util.ArrayList<>(List.of("Passport", "Tickets", "Charger"));
        run.ticks = new boolean[]{true, false, false};
        run.created = System.currentTimeMillis();
        TaskListRuns.put(mContext, run);
        return run;
    }

    @Test
    public void okWaitsForEveryTaskAndFinishesTheList() throws Exception {
        run(11);
        try (ActivityController<TaskListActivity> c = Robolectric.buildActivity(TaskListActivity.class,
                TaskListActivity.createIntent(mContext, 11))) {
            c.get().setTheme(R.style.Theme_DeskClock);
            c.setup();
            drain();
            final View root = c.get().findViewById(R.id.taskListScrim);
            final View ok = root.findViewById(R.id.taskListOk);
            final ViewGroup rows = root.findViewById(R.id.taskListRows);
            assertEquals(3, rows.getChildCount());
            assertEquals("LX 1234 · Flights", ((TextView) root.findViewById(R.id.taskListSubtitle)).getText().toString());
            assertEquals("1 of 3 done", ((TextView) root.findViewById(R.id.taskListProgressText)).getText().toString());
            assertFalse(ok.isEnabled());
            ((CheckBox) rows.getChildAt(1)).setChecked(true);
            assertFalse(ok.isEnabled());
            ((CheckBox) rows.getChildAt(2)).setChecked(true);
            assertTrue(ok.isEnabled());
            ok.performClick();
            drain();
            assertTrue(c.get().isFinishing());
        }
        assertTrue(TaskListRuns.get(mContext, 11).done);
        final List<CalendarAlarmLog.Entry> log = CalendarAlarmLog.getEntries(mContext, 7);
        assertEquals(CalendarAlarmLog.TASK_LIST, log.get(0).type);
        assertEquals("Pre-flight checklist", log.get(0).details);
    }

    @Test
    public void closeKeepsTheTicks() throws Exception {
        run(12);
        try (ActivityController<TaskListActivity> c = Robolectric.buildActivity(TaskListActivity.class,
                TaskListActivity.createIntent(mContext, 12))) {
            c.get().setTheme(R.style.Theme_DeskClock);
            c.setup();
            drain();
            final View root = c.get().findViewById(R.id.taskListScrim);
            ((CheckBox) ((ViewGroup) root.findViewById(R.id.taskListRows)).getChildAt(1)).setChecked(true);
            root.findViewById(R.id.taskListClose).performClick();
            drain();
            assertTrue(c.get().isFinishing());
        }
        final TaskListRuns.Run kept = TaskListRuns.get(mContext, 12);
        assertFalse(kept.done);
        assertEquals(2, kept.tickedCount());
        assertEquals(1, TaskListRuns.open(mContext, System.currentTimeMillis()).size());
    }

    @Test
    public void aFinishedOrUnknownListDoesNotOpen() throws Exception {
        assertNull(TaskListRuns.get(mContext, 13));
        try (ActivityController<TaskListActivity> c = Robolectric.buildActivity(TaskListActivity.class,
                TaskListActivity.createIntent(mContext, 13))) {
            c.get().setTheme(R.style.Theme_DeskClock);
            c.setup();
            drain();
            assertTrue(c.get().isFinishing());
        }
    }
}
