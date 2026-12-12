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
    public void aDeletedPresetsIdIsNeverGivenAgain() {
        // #79: a profile still pointing to the deleted Grocery list must not get the next new list.
        final long grocery = TaskLists.getAll(mContext).get(1).id();
        TaskLists.delete(mContext, grocery);
        final TaskLists.TaskList created = TaskLists.save(mContext,
            new TaskLists.TaskList(0, "Leaving home", List.of("Keys")));
        assertTrue(created.id() > grocery);
        assertNull(TaskLists.get(mContext, grocery));
    }

    @Test
    public void aDeletedListsIdIsNeverGivenAgain() {
        final TaskLists.TaskList home = TaskLists.save(mContext,
            new TaskLists.TaskList(0, "Leaving home", List.of("Keys")));
        TaskLists.delete(mContext, home.id());
        DeskClockApplication.getDefaultSharedPreferences(mContext).edit()
            .remove(TaskLists.KEY_TASK_LISTS_LAST_ID).commit();
        TaskLists.delete(mContext, TaskLists.getAll(mContext).get(1).id());
        final TaskLists.TaskList next = TaskLists.save(mContext,
            new TaskLists.TaskList(0, "Gym", List.of("Towel")));
        assertTrue(next.id() > TaskLists.getAll(mContext).get(0).id());
        assertTrue(next.id() > 2);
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
    public void atMost50TasksAndUnreadableValuesGiveNoLists() {
        assertEquals(50, TaskLists.MAX_TASKS);
        final String[] many = new String[120];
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

    @Test
    public void filesStayWithTheirTasksAndOldListsStillRead() {
        final TaskLists.TaskFile ticket = new TaskLists.TaskFile("content://docs/ticket.pdf", "ticket.pdf");
        final TaskLists.TaskList saved = TaskLists.save(mContext, new TaskLists.TaskList(0, "Trip",
            Arrays.asList("", "Passport", "Ticket"), Arrays.asList(ticket, TaskLists.TaskFile.NONE, ticket)));
        // The empty task goes with its file; the ticket stays with "Ticket".
        assertEquals(Arrays.asList("Passport", "Ticket"), saved.tasks());
        assertTrue(saved.file(0).isEmpty());
        assertEquals(ticket, saved.file(1));
        assertEquals(ticket, TaskLists.get(mContext, saved.id()).file(1));
        assertEquals(ticket, TaskLists.copy(mContext, saved, "Copy").file(1));
        // Lists stored before files existed, and lists without files, have no "files".
        final TaskLists.TaskList old = TaskLists.parse("[{\"id\":3,\"name\":\"A\",\"tasks\":[\"b\",\"c\"]}]").get(0);
        assertEquals(2, old.files().size());
        assertTrue(old.file(1).isEmpty());
        assertFalse(TaskLists.toJson(List.of(old)).contains("files"));
    }

    @Test
    public void reorderPutsTheListsInTheDraggedOrder() {
        final List<TaskLists.TaskList> preset = TaskLists.getAll(mContext);
        final long c = TaskLists.save(mContext, new TaskLists.TaskList(0, "C", List.of("x"))).id();
        TaskLists.reorder(mContext, List.of(c, preset.get(1).id()));
        final List<TaskLists.TaskList> all = TaskLists.getAll(mContext);
        assertEquals(c, all.get(0).id());
        assertEquals(preset.get(1).id(), all.get(1).id());
        // A list missing from the order keeps its place after the others.
        assertEquals(preset.get(0).id(), all.get(2).id());
    }

    @Test
    public void aRunKeepsTheFilesOfItsList() throws Exception {
        final TaskListRuns.Run run = new TaskListRuns.Run();
        run.alarmId = 5;
        run.tasks = new java.util.ArrayList<>(List.of("a", "b"));
        run.files = new java.util.ArrayList<>(List.of(TaskLists.TaskFile.NONE,
            new TaskLists.TaskFile("content://docs/b.pdf", "b.pdf")));
        run.ticks = new boolean[2];
        run.created = System.currentTimeMillis();
        TaskListRuns.put(mContext, run);
        final TaskListRuns.Run read = TaskListRuns.get(mContext, 5);
        assertTrue(read.file(0).isEmpty());
        assertEquals("b.pdf", read.file(1).name());
        assertTrue(read.file(7).isEmpty());
    }

    @Test
    public void atMost50Lists() {
        final int start = TaskLists.getAll(mContext).size();
        for (int i = start; i < TaskLists.MAX_LISTS; i++) {
            assertTrue(TaskLists.save(mContext, new TaskLists.TaskList(0, "L" + i, List.of("x"))) != null);
        }
        assertTrue(TaskLists.isFull(mContext));
        assertNull(TaskLists.save(mContext, new TaskLists.TaskList(0, "One more", List.of("x"))));
        assertNull(TaskLists.copy(mContext, TaskLists.getAll(mContext).get(0), "Copy"));
        assertEquals(TaskLists.MAX_LISTS, TaskLists.getAll(mContext).size());
        // An existing list can still be changed.
        final TaskLists.TaskList first = TaskLists.getAll(mContext).get(0);
        assertEquals("Renamed", TaskLists.save(mContext, new TaskLists.TaskList(first.id(), "Renamed", first.tasks())).name());
    }

    @Test
    public void fileUrisAreThoseOfEveryList() {
        final TaskLists.TaskFile a = new TaskLists.TaskFile("content://docs/a", "a");
        final java.util.Set<String> uris = TaskLists.fileUris(List.of(
            new TaskLists.TaskList(1, "A", List.of("x", "y"), List.of(a, TaskLists.TaskFile.NONE)),
            new TaskLists.TaskList(2, "B", List.of("z"), List.of(a))));
        assertEquals(java.util.Set.of("content://docs/a"), uris);
    }

    /** A picked contact stays with its number: saved, copied, dropped when no task has the number. */
    @Test
    public void aPickedContactStaysWithItsNumber() {
        final String link = "content://com.android.contacts/contacts/lookup/0r42-MUM/42";
        final TaskLists.TaskList list = TaskLists.clean(4, "Calls",
            List.of("Mum: +41 44 777 77 77", "Passport"), null, java.util.Map.of("+41447777777", link));
        assertEquals(link, list.contacts().get("+41447777777"));
        // Stored and read back; a list without contacts writes none, so older versions read it.
        final TaskLists.TaskList read = TaskLists.parse(TaskLists.toJson(List.of(list))).get(0);
        assertEquals(list.contacts(), read.contacts());
        assertFalse(TaskLists.toJson(List.of(new TaskLists.TaskList(5, "A", List.of("b")))).contains("contacts"));
        // The tapped number finds it, written either way.
        assertEquals("+41447777777", TaskLists.numberKey("+41 44 777-77 77"));
        // The task with the number is removed or changed: the contact goes too.
        assertTrue(TaskLists.clean(4, "Calls", List.of("Passport"), null, list.contacts()).contacts().isEmpty());
        assertTrue(TaskLists.clean(4, "Calls", List.of("Mum: +41 44 777 77 00"), null, list.contacts())
            .contacts().isEmpty());
        // A test run carries it to the pop-up.
        final TaskListRuns.Run run = new TaskListRuns.Run();
        run.tasks.add("Mum: +41 44 777 77 77");
        run.contacts.putAll(list.contacts());
        assertEquals(link, run.contact("+41447777777"));
        assertNull(run.contact("+41440000000"));
    }
}
