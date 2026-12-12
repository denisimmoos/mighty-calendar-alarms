// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import static com.best.deskclock.mighty.tasker.CalendarTasker.WHEN_BEFORE_END;
import static com.best.deskclock.mighty.tasker.CalendarTasker.WHEN_BEFORE_START;
import static com.best.deskclock.mighty.tasker.CalendarTasker.WHEN_END;
import static com.best.deskclock.mighty.tasker.CalendarTasker.WHEN_START;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.List;

/**
 * The pop-up rules of a task list given to one alarm (long press in the upcoming alarms): it
 * replaces the profile's list for that alarm only, "No task list" skips it, and it counts only
 * while the alarm rings with its own profile.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class AlarmTaskListTest {

    private static final long NOW = 1_000_000L;
    private final TaskLists.TaskList mProfileList = new TaskLists.TaskList(1, "Flight", List.of("Passport"));
    private final TaskLists.TaskList mOwnList = new TaskLists.TaskList(2, "Grocery", List.of("Milk"));
    private CalendarProfile mProfile;
    private CalendarAlarmEvent mEvent;

    @Before
    public void setUp() {
        mProfile = new CalendarProfile();
        mProfile.id = 7;
        mProfile.taskListEnabled = true;
        mProfile.taskListId = 1;
        mProfile.taskListWhen = WHEN_START;
        mEvent = new CalendarAlarmEvent(7, 40, NOW + 3_600_000L, "Alarm: Trip");
    }

    private TaskLists.TaskList listFor(int alarmBit, TaskLists.TaskList profileList, TaskLists.TaskList ownList) {
        return CalendarTaskList.listFor(mProfile, mEvent, alarmBit, NOW, profileList, ownList);
    }

    @Test
    public void withoutItsOwnListTheProfileDecides() {
        assertSame(mProfileList, listFor(WHEN_START, mProfileList, null));
        assertNull(listFor(WHEN_END, mProfileList, null));
    }

    @Test
    public void itsOwnListReplacesTheProfilesAtTheChosenAlarms() {
        mEvent.taskListId = 2;
        mEvent.taskListWhen = WHEN_END;
        assertSame(mOwnList, listFor(WHEN_END, mProfileList, mOwnList));
        // At the profile's alarm of this event nothing pops up: the alarm's list replaced it.
        assertNull(listFor(WHEN_START, mProfileList, mOwnList));
    }

    @Test
    public void itsOwnListPopsUpAlsoWhenTheProfileShowsNone() {
        mProfile.taskListEnabled = false;
        mEvent.taskListId = 2;
        mEvent.taskListWhen = WHEN_START | WHEN_BEFORE_END;
        assertSame(mOwnList, listFor(WHEN_BEFORE_END, null, mOwnList));
        // The profile's own "Off until" doesn't touch it either.
        mProfile.taskListOffUntil = NOW + 60_000L;
        assertSame(mOwnList, listFor(WHEN_START, null, mOwnList));
    }

    @Test
    public void noTaskListForThisAlarmSkipsTheProfilesList() {
        mEvent.taskListId = CalendarAlarmEvent.TASK_LIST_NONE;
        assertNull(listFor(WHEN_START, mProfileList, null));
    }

    @Test
    public void aDeletedListFallsBackToTheProfilesList() {
        mEvent.taskListId = 9;
        mEvent.taskListWhen = WHEN_END;
        assertSame(mProfileList, listFor(WHEN_START, mProfileList, null));
        assertNull(listFor(WHEN_END, mProfileList, null));
    }

    @Test
    public void anEmptyOwnListShowsNothing() {
        mEvent.taskListId = 2;
        mEvent.taskListWhen = WHEN_START;
        assertNull(listFor(WHEN_START, mProfileList, new TaskLists.TaskList(2, "Empty", List.of())));
    }

    /** Another profile rings it (Wi-Fi hand-over): that profile's rules count, not this alarm's list. */
    @Test
    public void anotherProfileRingingItIgnoresItsOwnList() {
        mEvent.taskListId = CalendarAlarmEvent.TASK_LIST_NONE;
        final CalendarProfile other = new CalendarProfile();
        other.id = 8;
        other.taskListEnabled = true;
        other.taskListId = 1;
        other.taskListWhen = WHEN_START;
        assertSame(mProfileList, CalendarTaskList.listFor(other, mEvent, WHEN_START, NOW, mProfileList, null));
        mEvent.taskListId = 2;
        mEvent.taskListWhen = WHEN_START;
        assertSame(mProfileList, CalendarTaskList.listFor(other, mEvent, WHEN_START, NOW, mProfileList, mOwnList));
    }

    /** A deleted list's id is never given again, so nothing points to a new list by chance. */
    @Test
    public void listIdsAreNeverGivenTwice() {
        final android.content.Context context = androidx.test.core.app.ApplicationProvider.getApplicationContext();
        final List<TaskLists.TaskList> presets = TaskLists.getAll(context);
        final TaskLists.TaskList made = TaskLists.save(context, new TaskLists.TaskList(0, "New", List.of("a")));
        TaskLists.delete(context, made.id());
        final TaskLists.TaskList next = TaskLists.save(context, new TaskLists.TaskList(0, "Next", List.of("b")));
        org.junit.Assert.assertTrue(next.id() > made.id());
        org.junit.Assert.assertEquals(presets.size() + 1, TaskLists.getAll(context).size());
        org.junit.Assert.assertEquals(8, TaskLists.nextId(List.of(mProfileList), 7));
        org.junit.Assert.assertEquals(2, TaskLists.nextId(List.of(mProfileList), 0));
    }

    /** Deleting a list: alarms that had it of their own follow their profile again. */
    @Test
    public void deletingAListLetsItsAlarmsFollowTheirProfile() {
        final android.content.Context context = androidx.test.core.app.ApplicationProvider.getApplicationContext();
        final TaskLists.TaskList made = TaskLists.save(context, new TaskLists.TaskList(0, "Trip", List.of("a")));
        mEvent.taskListId = made.id();
        mEvent.taskListWhen = WHEN_START;
        mEvent.save(context.getContentResolver());
        final CalendarAlarmEvent other = new CalendarAlarmEvent(7, 41, NOW + 7_200_000L, "Alarm: Other");
        other.taskListId = CalendarAlarmEvent.TASK_LIST_NONE;
        other.save(context.getContentResolver());

        TaskLists.delete(context, made.id());
        final CalendarAlarmEvent cleared = CalendarAlarmEvent.getEvent(context.getContentResolver(), mEvent.id);
        org.junit.Assert.assertEquals(CalendarAlarmEvent.TASK_LIST_OF_PROFILE, cleared.taskListId);
        org.junit.Assert.assertEquals(0, cleared.taskListWhen);
        // "No task list" of another alarm stays.
        org.junit.Assert.assertEquals(CalendarAlarmEvent.TASK_LIST_NONE,
            CalendarAlarmEvent.getEvent(context.getContentResolver(), other.id).taskListId);
    }

    @Test
    public void noProfileShowsNothing() {
        mEvent.taskListId = 2;
        mEvent.taskListWhen = WHEN_START;
        assertNull(CalendarTaskList.listFor(null, mEvent, WHEN_START, NOW, null, mOwnList));
    }

    @Test
    public void unknownAlarmShowsNoOwnList() {
        mEvent.taskListId = 2;
        mEvent.taskListWhen = WHEN_START | WHEN_END | WHEN_BEFORE_START | WHEN_BEFORE_END;
        assertNull(listFor(0, null, mOwnList));
    }
}
