// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.provider.CalendarProfile;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.List;

/** Settings > Task lists: the preset, saving, copying, deleting and when a list pops up. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "en-rUS")
public class TaskListsTest {

    private final Application mContext = ApplicationProvider.getApplicationContext();

    @Test
    public void firstUseHasThePreFlightChecklistAndAGroceryList() {
        final List<TaskLists.TaskList> lists = TaskLists.getAll(mContext);
        assertEquals(2, lists.size());
        assertEquals("Grocery list", lists.get(1).name());
        assertEquals(8, lists.get(1).tasks().size());
        assertEquals("Pre-flight checklist", lists.get(0).name());
        assertEquals(Arrays.asList("Passport / ID & Documents", "Boarding Pass & Tickets",
            "Phone, Charger & Power Bank", "Essential Medications", "Wallet, Cards & Cash"), lists.get(0).tasks());
        // Stored at once, so it is in the next backup.
        assertTrue(DeskClockApplication.getDefaultSharedPreferences(mContext).contains(TaskLists.KEY_TASK_LISTS));
    }

    @Test
    @Config(qualifiers = "de")
    public void thePresetIsGermanOnAGermanPhone() {
        assertEquals("Checkliste vor dem Flug", TaskLists.getAll(mContext).get(0).name());
    }

    @Test
    public void aDeletedPresetNeverComesBack() {
        TaskLists.delete(mContext, TaskLists.getAll(mContext).get(0).id());
        TaskLists.delete(mContext, TaskLists.getAll(mContext).get(0).id());
        assertTrue(TaskLists.getAll(mContext).isEmpty());
        assertTrue(TaskLists.getAll(mContext).isEmpty());
    }

    @Test
    public void saveEditCopyAndDelete() {
        final TaskLists.TaskList preset = TaskLists.getAll(mContext).get(0);
        final TaskLists.TaskList home = TaskLists.save(mContext,
            new TaskLists.TaskList(0, "  Leaving home ", Arrays.asList("Keys", " ", " Stove off ")));
        assertEquals(3, home.id());
        assertEquals("Leaving home", home.name());
        assertEquals(Arrays.asList("Keys", "Stove off"), home.tasks());

        TaskLists.save(mContext, new TaskLists.TaskList(preset.id(), "Flight", List.of("Passport")));
        assertEquals("Flight", TaskLists.get(mContext, preset.id()).name());
        assertEquals(preset.id(), TaskLists.getAll(mContext).get(0).id());

        final TaskLists.TaskList copy = TaskLists.copy(mContext, home, "Leaving home (copy)");
        assertEquals(4, copy.id());
        assertEquals(home.tasks(), copy.tasks());

        TaskLists.delete(mContext, home.id());
        assertNull(TaskLists.get(mContext, home.id()));
        assertEquals(3, TaskLists.getAll(mContext).size());
        assertNull(TaskLists.get(mContext, 0));
    }

    @Test
    public void atMostThirtyTasksAndUnreadableValuesGiveNoLists() {
        final String[] many = new String[40];
        Arrays.fill(many, "x");
        assertEquals(TaskLists.MAX_TASKS, TaskLists.cleanTasks(Arrays.asList(many)).size());
        assertTrue(TaskLists.parse("not json").isEmpty());
        assertEquals(1, TaskLists.parse(TaskLists.toJson(List.of(
            new TaskLists.TaskList(4, "A", List.of("b"))))).size());
    }

    @Test
    public void showsOnlyWhenOnWithAListAndAChosenAlarm() {
        final long now = 1_000_000L;
        final TaskLists.TaskList list = new TaskLists.TaskList(1, "A", List.of("b"));
        final CalendarProfile profile = new CalendarProfile();
        profile.taskListEnabled = true;
        profile.taskListId = 1;
        profile.taskListWhen = com.best.deskclock.mighty.tasker.CalendarTasker.WHEN_START;
        final int start = com.best.deskclock.mighty.tasker.CalendarTasker.WHEN_START;
        final int end = com.best.deskclock.mighty.tasker.CalendarTasker.WHEN_END;
        assertTrue(CalendarTaskList.shouldShow(profile, list, start, false, now));
        assertFalse(CalendarTaskList.shouldShow(profile, list, end, false, now));
        // A profile test shows it at every alarm.
        assertTrue(CalendarTaskList.shouldShow(profile, list, end, true, now));
        assertFalse(CalendarTaskList.shouldShow(profile, null, start, false, now));
        assertFalse(CalendarTaskList.shouldShow(profile, new TaskLists.TaskList(1, "A", List.of()), start, false, now));
        assertFalse(CalendarTaskList.shouldShow(null, list, start, false, now));
        // Off, and off until a time: on again once it has passed.
        profile.taskListEnabled = false;
        assertFalse(CalendarTaskList.shouldShow(profile, list, start, false, now));
        profile.taskListOffUntil = now + 1;
        assertFalse(CalendarTaskList.shouldShow(profile, list, start, false, now));
        assertTrue(CalendarTaskList.shouldShow(profile, list, start, false, now + 1));
    }
}
