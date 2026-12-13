// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import static com.best.deskclock.mighty.tasker.CalendarTasker.WHEN_END;
import static com.best.deskclock.mighty.tasker.CalendarTasker.WHEN_START;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.List;
import java.util.Map;

/**
 * Regex coupling of task lists: a list pops up by itself at alarms whose title its regex finds,
 * with the lowest priority (own choice, then the profile's list, then the highest coupled list).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class TaskListCouplingTest {

    private static final long NOW = 1_000_000L;
    private final TaskLists.TaskList mProfileList = new TaskLists.TaskList(1, "Flight", List.of("Passport"));
    private final TaskLists.TaskList mOwnList = new TaskLists.TaskList(2, "Grocery", List.of("Milk"));
    private final TaskLists.TaskList mTravel = coupled(3, "Travel", "Flight|Trip", WHEN_START);
    private final TaskLists.TaskList mAll = coupled(4, "All", ".*", WHEN_START | WHEN_END);
    private CalendarProfile mProfile;
    private CalendarAlarmEvent mEvent;

    private static TaskLists.TaskList coupled(long id, String name, String regex, int when) {
        return new TaskLists.TaskList(id, name, List.of("x"), List.of(), Map.of(),
            new TaskLists.Coupling(true, regex, when, 0));
    }

    @Before
    public void setUp() {
        mProfile = new CalendarProfile();
        mProfile.id = 7;
        mProfile.taskListEnabled = false;
        mProfile.taskListId = 1;
        mProfile.taskListWhen = WHEN_START;
        mEvent = new CalendarAlarmEvent(7, 40, NOW + 3_600_000L, "Flight to Berlin");
    }

    private TaskLists.TaskList listFor(int bit, List<TaskLists.TaskList> lists) {
        return CalendarTaskList.listFor(mProfile, mEvent, bit, NOW, mProfileList,
            mEvent.taskListId > 0 ? TaskListCoupling.find(lists, mEvent.taskListId) : null,
            new TaskListCoupling.Matcher(lists, NOW));
    }

    @Test
    public void aMatchingListPopsUpAtItsChosenAlarms() {
        final List<TaskLists.TaskList> lists = List.of(mProfileList, mTravel);
        assertSame(mTravel, listFor(WHEN_START, lists));
        assertNull(listFor(WHEN_END, lists));
    }

    @Test
    public void caseDoesNotMatterAndOtherTitlesDont() {
        mEvent.title = "trip to ROME";
        assertSame(mTravel, listFor(WHEN_START, List.of(mTravel)));
        mEvent.title = "Dentist";
        assertNull(listFor(WHEN_START, List.of(mTravel)));
    }

    @Test
    public void theHighestMatchingListWins() {
        assertSame(mTravel, listFor(WHEN_START, List.of(mTravel, mAll)));
        assertSame(mAll, listFor(WHEN_START, List.of(mAll, mTravel)));
    }

    @Test
    public void theProfilesListBeatsTheRegex() {
        mProfile.taskListEnabled = true;
        assertSame(mProfileList, listFor(WHEN_START, List.of(mProfileList, mTravel)));
        // The profile's list doesn't fit this alarm: nothing, the regex doesn't fill in.
        assertNull(listFor(WHEN_END, List.of(mProfileList, mAll)));
    }

    @Test
    public void theAlarmsOwnChoiceBeatsTheRegex() {
        mEvent.taskListId = CalendarAlarmEvent.TASK_LIST_NONE;
        assertNull(listFor(WHEN_START, List.of(mTravel)));
        mEvent.taskListId = 2;
        mEvent.taskListWhen = WHEN_START;
        assertSame(mOwnList, listFor(WHEN_START, List.of(mOwnList, mTravel)));
    }

    @Test
    public void switchedOffInvalidOrPausedCouplingsDontCount() {
        final TaskLists.TaskList off = new TaskLists.TaskList(5, "Off", List.of("x"), List.of(), Map.of(),
            new TaskLists.Coupling(false, ".*", WHEN_START, 0));
        final TaskLists.TaskList invalid = coupled(6, "Bad", "(", WHEN_START);
        final TaskLists.TaskList paused = new TaskLists.TaskList(7, "Paused", List.of("x"), List.of(), Map.of(),
            new TaskLists.Coupling(false, ".*", WHEN_START, NOW + 60_000L));
        assertNull(listFor(WHEN_START, List.of(off, invalid, paused)));
        // Its "Off until" is over: on again.
        final TaskLists.TaskList over = new TaskLists.TaskList(7, "Paused", List.of("x"), List.of(), Map.of(),
            new TaskLists.Coupling(false, ".*", WHEN_START, NOW - 1));
        assertSame(over, listFor(WHEN_START, List.of(over)));
    }

    @Test
    public void choiceSaysWhatOverrulesTheRegex() {
        final TaskListCoupling.Matcher matcher = new TaskListCoupling.Matcher(List.of(mTravel), NOW);
        mEvent.taskListId = CalendarAlarmEvent.TASK_LIST_NONE;
        TaskListCoupling.Choice choice = TaskListCoupling.choose(mProfile, mEvent, null, null, matcher, NOW);
        assertEquals(TaskListCoupling.Source.OWN_NONE, choice.source());
        assertTrue(choice.couplingOverruled());
        assertSame(mTravel, choice.coupled());
        mEvent.taskListId = CalendarAlarmEvent.TASK_LIST_OF_PROFILE;
        choice = TaskListCoupling.choose(mProfile, mEvent, null, null, matcher, NOW);
        assertEquals(TaskListCoupling.Source.REGEX, choice.source());
        assertFalse(choice.couplingOverruled());
    }

    @Test
    public void couplingSurvivesJsonAndOldListsHaveNone() {
        final String json = TaskLists.toJson(List.of(mTravel, mProfileList));
        final List<TaskLists.TaskList> back = TaskLists.parse(json);
        assertEquals(mTravel.coupling(), back.get(0).coupling());
        assertEquals(TaskLists.Coupling.OFF, back.get(1).coupling());
        assertFalse(json.substring(json.indexOf("Flight\"")).contains("coupling"));
    }

    @Test
    public void aNewCouplingMatchesEveryAlarmAtStart() {
        assertEquals(".*", TaskLists.Coupling.OFF.regex());
        assertEquals(WHEN_START, TaskLists.Coupling.OFF.when());
        assertEquals(WHEN_START, new TaskLists.Coupling(true, "", 0, 0).when());
        assertEquals(".*", new TaskLists.Coupling(true, " ", 0, 0).regex());
    }

    @Test
    public void theEditedListTakesItsPlaceOrGoesLast() {
        final TaskLists.TaskList edited = new TaskLists.TaskList(3, "Travel", List.of(), List.of(), Map.of(),
            new TaskLists.Coupling(false, "Trip", WHEN_START, 0));
        final List<TaskLists.TaskList> all = TaskListCoupling.withEdited(List.of(mTravel, mAll), edited, NOW);
        assertEquals(2, all.size());
        assertEquals("Trip", all.get(0).coupling().regex());
        assertTrue(all.get(0).coupling().isOn(NOW));
        assertFalse(all.get(0).tasks().isEmpty());
        final TaskLists.TaskList fresh = new TaskLists.TaskList(0, "New", List.of("a"));
        assertEquals(0, TaskListCoupling.withEdited(List.of(mTravel), fresh, NOW).get(1).id());
    }
}
