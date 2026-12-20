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
import android.media.AudioManager;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.mighty.mute.GlobalMuteController;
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
        TaskListBringBack.onClosedWithX(mContext, 5);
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
        TaskListBringBack.onClosedWithX(mContext, 5);
        drain();
        assertEquals(0, TaskListRuns.get(mContext, 5).nextBack);
        assertTrue(bringBackAlarms().isEmpty());

        TaskListBringBack.setEnabled(mContext, true);
        final TaskListRuns.Run done = run(System.currentTimeMillis());
        done.done = true;
        TaskListRuns.put(mContext, done);
        TaskListBringBack.onClosedWithX(mContext, 5);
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
        assertEquals("task_lists_back_signal", shadowOf(manager).getAllNotifications().get(0).getChannelId());
        assertNotNull(shadowOf(manager).getAllNotifications().get(0).fullScreenIntent);
        // It comes back again only after the next X.
        assertEquals(0, TaskListRuns.get(mContext, 5).nextBack);
    }

    /** #120: during a call (or while an alarm rings) the list waits a minute instead of popping up. */
    @Test
    public void duringACallTheListWaitsAMinute() throws Exception {
        final AudioManager audio = mContext.getSystemService(AudioManager.class);
        audio.setMode(AudioManager.MODE_IN_CALL);
        try {
            final long t = System.currentTimeMillis();
            final TaskListRuns.Run run = run(t - MINUTE);
            run.nextBack = t;
            TaskListRuns.put(mContext, run);

            TaskListBringBack.bringBackDue(mContext, t);
            drain();

            assertEquals(0, TaskListRuns.get(mContext, 5).lastBack);
            assertEquals(t + TaskListBringBack.BUSY_RETRY_MILLIS, TaskListRuns.get(mContext, 5).nextBack);
            assertTrue(shadowOf(mContext.getSystemService(NotificationManager.class)).getAllNotifications().isEmpty());
        } finally {
            audio.setMode(AudioManager.MODE_NORMAL);
        }
    }

    /** #120: no beep during Global mute or Do Not Disturb (Focus); the vibration still comes. */
    @Test
    public void theBeepStaysQuietDuringGlobalMuteAndDoNotDisturb() {
        assertFalse(TaskListBringBack.isQuiet(mContext, null));
        GlobalMuteController.setMuted(mContext, true);
        try {
            assertTrue(TaskListBringBack.isQuiet(mContext, null));
        } finally {
            GlobalMuteController.disable(mContext);
        }
        final NotificationManager nm = mContext.getSystemService(NotificationManager.class);
        nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY);
        try {
            assertTrue(TaskListBringBack.isQuiet(mContext, null));
        } finally {
            nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL);
        }
    }

    @Test
    public void itComesBackOnceAndAgainOnlyAfterTheNextX() throws Exception {
        final long t = System.currentTimeMillis();
        final TaskListRuns.Run run = run(t - MINUTE);
        run.nextBack = t;
        TaskListRuns.put(mContext, run);

        TaskListBringBack.bringBackDue(mContext, t);
        drain();
        assertEquals(t, TaskListRuns.get(mContext, 5).lastBack);
        // Not closed with X again: it doesn't come back by itself.
        assertEquals(0, TaskListRuns.get(mContext, 5).nextBack);

        // A late second wake-up within the interval shows nothing.
        final TaskListRuns.Run early = TaskListRuns.get(mContext, 5);
        early.nextBack = t + 10_000L;
        TaskListRuns.put(mContext, early);
        TaskListBringBack.bringBackDue(mContext, t + 10_000L);
        drain();
        assertEquals(t, TaskListRuns.get(mContext, 5).lastBack);
        assertEquals(t + 3 * MINUTE, TaskListRuns.get(mContext, 5).nextBack);

        // X again: one more time, 3 minutes later.
        TaskListBringBack.onClosedWithX(mContext, 5);
        drain();
        assertTrue(TaskListRuns.get(mContext, 5).nextBack >= t + 3 * MINUTE);
    }

    @Test
    public void overOtherAppsAListOnScreenIsNeverOpenedTwice() throws Exception {
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);
        final long t = System.currentTimeMillis();
        final TaskListRuns.Run run = run(t);
        run.nextBack = t;
        TaskListRuns.put(mContext, run);

        TaskListBringBack.bringBackDue(mContext, t);
        // On screen at once, before the window is added on the main thread.
        assertTrue(CalendarTaskList.isShowing(5));
        final TaskListRuns.Run again = TaskListRuns.get(mContext, 5);
        again.nextBack = t + 3 * MINUTE;
        TaskListRuns.put(mContext, again);
        TaskListBringBack.bringBackDue(mContext, t + 3 * MINUTE);
        assertEquals(t, TaskListRuns.get(mContext, 5).lastBack);
        CalendarTaskList.setShowing(5, false);
        drain();
    }

    @Test
    public void theSignalIsBothUnlessOneIsPicked() {
        assertEquals(TaskListBringBack.SIGNAL_BOTH, TaskListBringBack.getSignal(mContext));
        TaskListBringBack.setSignal(mContext, TaskListBringBack.SIGNAL_VIBRATE);
        assertEquals(TaskListBringBack.SIGNAL_VIBRATE, TaskListBringBack.getSignal(mContext));
        TaskListBringBack.setSignal(mContext, 7);
        assertEquals(TaskListBringBack.SIGNAL_BOTH, TaskListBringBack.getSignal(mContext));
        assertEquals("Short vibration", TaskListBringBack.describeSignal(mContext, TaskListBringBack.SIGNAL_VIBRATE));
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
