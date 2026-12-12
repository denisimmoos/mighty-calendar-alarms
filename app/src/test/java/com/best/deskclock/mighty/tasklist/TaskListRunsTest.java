// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.List;
import java.util.Map;

/**
 * The task lists that popped up, with their ticks: kept per alarm, and an unfinished one comes
 * back only for the event it belongs to, as alarm ids are given again to new alarms (#80).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class TaskListRunsTest {

    private static final long NOW = 10_000_000L;
    private final Context mContext = ApplicationProvider.getApplicationContext();

    private TaskListRuns.Run run(long alarmId, CalendarAlarmEvent event) {
        final CalendarProfile profile = new CalendarProfile();
        profile.id = event.profileId;
        final TaskLists.TaskList list = new TaskLists.TaskList(1, "Flight",
            List.of("Passport", "Call +41 44 777 77 77"), List.of(), Map.of("+41447777777", "content://c/1"));
        return CalendarTaskList.newRun(alarmId, profile, event, list, NOW);
    }

    @Test
    public void anUnfinishedListBelongsOnlyToItsOwnEvent() {
        final CalendarAlarmEvent trip = new CalendarAlarmEvent(7, 40, NOW + 3_600_000L, "Alarm: Trip");
        final CalendarAlarmEvent dentist = new CalendarAlarmEvent(7, 41, NOW + 7_200_000L, "Alarm: Dentist");
        final TaskListRuns.Run run = run(5, trip);

        assertTrue(CalendarTaskList.isOpen(run, trip, NOW + 60_000L));
        // Alarm id 5 now belongs to another event: the old list stays away.
        assertFalse(CalendarTaskList.isOpen(run, dentist, NOW + 60_000L));
        assertFalse(CalendarTaskList.isOpen(run, null, NOW + 60_000L));
        assertFalse(CalendarTaskList.isOpen(null, trip, NOW));
        // Older than a day, or finished.
        assertFalse(CalendarTaskList.isOpen(run, trip, NOW + TaskListRuns.KEEP_MILLIS));
        run.done = true;
        assertFalse(CalendarTaskList.isOpen(run, trip, NOW + 60_000L));
    }

    @Test
    public void runsAreKeptWithTheirTicksAndCanBeRemoved() {
        final CalendarAlarmEvent trip = new CalendarAlarmEvent(7, 40, System.currentTimeMillis(), "Alarm: Trip");
        final TaskListRuns.Run run = run(5, trip);
        run.created = System.currentTimeMillis();
        run.ticks[1] = true;
        TaskListRuns.put(mContext, run);
        TaskListRuns.put(mContext, run(6, trip));

        final TaskListRuns.Run kept = TaskListRuns.get(mContext, 5);
        assertNotNull(kept);
        assertEquals(trip.eventKey, kept.eventKey);
        assertEquals(List.of("Passport", "Call +41 44 777 77 77"), kept.tasks);
        assertFalse(kept.ticks[0]);
        assertTrue(kept.ticks[1]);
        assertEquals("content://c/1", kept.contact("+41 44 777 77 77"));

        TaskListRuns.remove(mContext, 5);
        assertNull(TaskListRuns.get(mContext, 5));
        // Run 6 was created long ago (NOW), so storing dropped it as older than a day.
        assertNull(TaskListRuns.get(mContext, 6));
    }
}
