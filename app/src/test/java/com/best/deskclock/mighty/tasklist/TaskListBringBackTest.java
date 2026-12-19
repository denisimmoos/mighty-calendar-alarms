// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Application;
import android.app.NotificationManager;
import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlarmManager;
import org.robolectric.shadows.ShadowLooper;

import java.util.List;
import java.util.Map;

/**
 * A task list closed with X before it is done comes back (#114): every few minutes until it is
 * done, at most until the stop time; per list like the settings, with own times, or never.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class TaskListBringBackTest {

    private static final long MINUTE = 60_000L;
    private static final long NOW = 1_000_000_000L;
    private final Context mContext = ApplicationProvider.getApplicationContext();

    @Before
    public void setUp() {
        shadowOf((Application) mContext).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
    }

    private static TaskListRuns.Run run(long created) {
        final TaskListRuns.Run run = new TaskListRuns.Run();
        run.alarmId = 5;
        run.listName = "Flight";
        run.tasks = new java.util.ArrayList<>(List.of("Passport", "Keys"));
        run.ticks = new boolean[2];
        run.created = created;
        return run;
    }

    /** @return the planned wake-ups of {@link TaskListBringBack}, not those of other features */
    private List<ShadowAlarmManager.ScheduledAlarm> bringBackAlarms() {
        final List<ShadowAlarmManager.ScheduledAlarm> found = new java.util.ArrayList<>();
        for (ShadowAlarmManager.ScheduledAlarm alarm
                : shadowOf(mContext.getSystemService(AlarmManager.class)).getScheduledAlarms()) {
            final android.content.Intent intent = shadowOf(alarm.operation).getSavedIntent();
            if (intent.getComponent() != null
                && TaskListBringBack.class.getName().equals(intent.getComponent().getClassName())) {
                found.add(alarm);
            }
        }
        return found;
    }

    private static void drain() throws Exception {
        AppExecutors.getDiskIO().submit(() -> { }).get();
        ShadowLooper.idleMainLooper();
    }

    @Test
    public void theSettingsComeFirstUnlessTheListHasItsOwnChoice() {
        final TaskListBringBack.Rule settings = TaskListBringBack.Rule.of(true, 0, 3, 180, null);
        assertTrue(settings.on());
        assertEquals(3, settings.everyMinutes());
        assertEquals(180, settings.stopMinutes());
        assertEquals(settings, TaskListBringBack.Rule.of(true, 0, 3, 180, TaskLists.BringBack.DEFAULT));

        final TaskListBringBack.Rule own = TaskListBringBack.Rule.of(true, 0, 3, 180,
            new TaskLists.BringBack(TaskLists.BringBack.OWN, 10, 60));
        assertEquals(10, own.everyMinutes());
        assertEquals(60, own.stopMinutes());

        assertFalse(TaskListBringBack.Rule.of(true, 0, 3, 180,
            new TaskLists.BringBack(TaskLists.BringBack.NEVER, 3, 180)).on());
        // The switch in the settings turns it off for every list, also one with own times.
        assertFalse(TaskListBringBack.Rule.of(false, 0, 3, 180,
            new TaskLists.BringBack(TaskLists.BringBack.OWN, 10, 60)).on());
    }

    @Test
    public void itComesBackEveryFewMinutesUntilTheStopTime() {
        final TaskListBringBack.Rule rule = TaskListBringBack.Rule.of(true, 0, 3, 180, null);
        final TaskListRuns.Run run = run(NOW);
        assertEquals(NOW + 3 * MINUTE, TaskListBringBack.nextTime(rule, run, NOW));
        assertEquals(NOW + 177 * MINUTE, TaskListBringBack.nextTime(rule, run, NOW + 174 * MINUTE));
        // The next time would be at or past the stop time: it stays in its notification.
        assertEquals(0, TaskListBringBack.nextTime(rule, run, NOW + 177 * MINUTE));
        run.done = true;
        assertEquals(0, TaskListBringBack.nextTime(rule, run, NOW));
        run.done = false;
        run.test = true;
        assertEquals(0, TaskListBringBack.nextTime(rule, run, NOW));
    }

    @Test
    public void offUntilHoldsItBackUntilItsEnd() {
        final TaskListBringBack.Rule paused = TaskListBringBack.Rule.of(true, NOW + 60 * MINUTE, 3, 180, null);
        assertEquals(NOW + 60 * MINUTE, TaskListBringBack.nextTime(paused, run(NOW), NOW));
        final TaskListBringBack.Rule pastStop = TaskListBringBack.Rule.of(true, NOW + 200 * MINUTE, 3, 180, null);
        assertEquals(0, TaskListBringBack.nextTime(pastStop, run(NOW), NOW));
    }

    @Test
    public void timesStayWithinTheirLimits() {
        final TaskLists.BringBack low = new TaskLists.BringBack(TaskLists.BringBack.OWN, 0, 1);
        assertEquals(1, low.everyMinutes());
        assertEquals(15, low.stopMinutes());
        final TaskLists.BringBack high = new TaskLists.BringBack(TaskLists.BringBack.OWN, 500, 5000);
        assertEquals(60, high.everyMinutes());
        assertEquals(24 * 60, high.stopMinutes());
        assertEquals(30, TaskListBringBack.clampStop(37));
        assertEquals(TaskLists.BringBack.LIKE_SETTINGS, new TaskLists.BringBack(9, 3, 180).mode());
    }

    @Test
    public void theListsChoiceIsSavedWithTheList() {
        final TaskLists.BringBack own = new TaskLists.BringBack(TaskLists.BringBack.OWN, 10, 60);
        final TaskLists.TaskList saved = TaskLists.save(mContext, new TaskLists.TaskList(0, "Trip",
            List.of("Passport"), List.of(), Map.of(), TaskLists.Coupling.OFF, own));
        assertNotNull(saved);
        assertEquals(own, TaskLists.get(mContext, saved.id()).bringBack());
        // A copy keeps it; a list without a choice follows the settings.
        assertEquals(own, TaskLists.copy(mContext, saved, "Trip 2").bringBack());
        final TaskLists.TaskList plain = TaskLists.save(mContext, new TaskLists.TaskList(0, "Shop", List.of("Milk")));
        assertEquals(TaskLists.BringBack.DEFAULT, TaskLists.get(mContext, plain.id()).bringBack());
        assertFalse(TaskLists.toJson(List.of(plain)).contains("bringBack"));
    }

    @Test
    public void theRunKnowsItsListAndWhenItComesBack() {
        final CalendarProfile profile = new CalendarProfile();
        profile.id = 7;
        final long now = System.currentTimeMillis();
        final CalendarAlarmEvent event = new CalendarAlarmEvent(7, 40, now, "Alarm: Trip");
        final TaskListRuns.Run run = CalendarTaskList.newRun(5, profile, event,
            new TaskLists.TaskList(12, "Flight", List.of("Passport")), now);
        assertEquals(12, run.listId);
        run.nextBack = now + 3 * MINUTE;
        TaskListRuns.put(mContext, run);
        final TaskListRuns.Run back = TaskListRuns.get(mContext, 5);
        assertEquals(12, back.listId);
        assertEquals(now + 3 * MINUTE, back.nextBack);
    }

    @Test
    public void closingAnUnfinishedListPlansOneWakeUp() throws Exception {
        final TaskListRuns.Run run = run(System.currentTimeMillis());
        TaskListRuns.put(mContext, run);
        CalendarTaskList.setShowing(mContext, 5, true);
        CalendarTaskList.setShowing(mContext, 5, false);
        drain();

        final long next = TaskListRuns.get(mContext, 5).nextBack;
        assertTrue(next > System.currentTimeMillis());
        final List<ShadowAlarmManager.ScheduledAlarm> wakeUps = bringBackAlarms();
        assertEquals(1, wakeUps.size());
        assertEquals(next, wakeUps.get(0).getTriggerAtMs());
    }

    @Test
    public void nothingIsPlannedWhenSwitchedOffOrDone() throws Exception {
        TaskListBringBack.setEnabled(mContext, false);
        TaskListRuns.put(mContext, run(System.currentTimeMillis()));
        CalendarTaskList.setShowing(mContext, 5, true);
        CalendarTaskList.setShowing(mContext, 5, false);
        drain();
        assertEquals(0, TaskListRuns.get(mContext, 5).nextBack);
        assertTrue(bringBackAlarms().isEmpty());

        TaskListBringBack.setEnabled(mContext, true);
        final TaskListRuns.Run done = run(System.currentTimeMillis());
        done.done = true;
        TaskListRuns.put(mContext, done);
        CalendarTaskList.setShowing(mContext, 5, true);
        CalendarTaskList.setShowing(mContext, 5, false);
        drain();
        assertEquals(0, TaskListRuns.get(mContext, 5).nextBack);
    }

    @Test
    public void withoutDisplayOverOtherAppsTheNotificationAlertsAndItComesBackAgain() throws Exception {
        final long now = System.currentTimeMillis();
        final TaskListRuns.Run run = run(now);
        run.nextBack = now - 1000;
        TaskListRuns.put(mContext, run);

        TaskListBringBack.bringBackDue(mContext, now);
        drain();

        final NotificationManager manager = mContext.getSystemService(NotificationManager.class);
        assertEquals(1, shadowOf(manager).getAllNotifications().size());
        assertEquals("task_lists_back", shadowOf(manager).getAllNotifications().get(0).getChannelId());
        assertNotNull(shadowOf(manager).getAllNotifications().get(0).fullScreenIntent);
        assertEquals(now + 3 * MINUTE, TaskListRuns.get(mContext, 5).nextBack);
    }

    @Test
    public void theEarliestWaitingListSetsTheWakeUp() {
        final TaskListRuns.Run a = run(NOW);
        a.nextBack = NOW + 9 * MINUTE;
        final TaskListRuns.Run b = run(NOW);
        b.nextBack = NOW + 4 * MINUTE;
        final TaskListRuns.Run done = run(NOW);
        done.nextBack = NOW + MINUTE;
        done.done = true;
        assertEquals(NOW + 4 * MINUTE, TaskListBringBack.earliest(List.of(a, b, done)));
        assertEquals(0, TaskListBringBack.earliest(List.of(run(NOW))));
    }
}
