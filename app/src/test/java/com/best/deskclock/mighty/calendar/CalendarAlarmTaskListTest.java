// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static com.best.deskclock.mighty.tasker.CalendarTasker.WHEN_BEFORE_END;
import static com.best.deskclock.mighty.tasker.CalendarTasker.WHEN_BEFORE_START;
import static com.best.deskclock.mighty.tasker.CalendarTasker.WHEN_END;
import static com.best.deskclock.mighty.tasker.CalendarTasker.WHEN_START;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.mighty.tasklist.TaskLists;
import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

import java.util.List;
import java.util.concurrent.TimeUnit;

/** A task list for one alarm: which alarms are left to choose, the start choice, the row and the long press. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "en-rUS")
public class CalendarAlarmTaskListTest {

    private static final long HOUR = TimeUnit.HOURS.toMillis(1);
    private final Application mContext = ApplicationProvider.getApplicationContext();
    private final long mNow = System.currentTimeMillis();
    private CalendarProfile mProfile;

    @Before
    public void setUp() {
        mProfile = new CalendarProfile();
        mProfile.name = "Trips";
        mProfile.calendarId = 3;
        mProfile.ringAtStart = true;
    }

    private CalendarAlarmEvent event(long begin, long end) {
        final CalendarAlarmEvent event = new CalendarAlarmEvent(mProfile.id, 40, begin, "Alarm: Trip");
        event.end = end;
        return event;
    }

    @Test
    public void onlyAlarmsTheEventStillHasCanBeChosen() {
        final CalendarAlarmEvent event = event(mNow + 3 * HOUR, mNow + 4 * HOUR);
        assertEquals(WHEN_START, CalendarAlarmInfo.ringsLeft(mProfile, event, mNow));

        mProfile.offsetEnabled = true;
        mProfile.ringAtEnd = true;
        mProfile.ringBeforeEnd = true;
        assertEquals(WHEN_BEFORE_START | WHEN_START | WHEN_BEFORE_END | WHEN_END,
            CalendarAlarmInfo.ringsLeft(mProfile, event, mNow));

        // Offset without a second alarm at the start: only before.
        mProfile.ringAtStart = false;
        mProfile.ringAtEnd = false;
        mProfile.ringBeforeEnd = false;
        assertEquals(WHEN_BEFORE_START, CalendarAlarmInfo.ringsLeft(mProfile, event, mNow));
    }

    @Test
    public void aRunningEventOnlyHasItsEndLeft() {
        mProfile.ringAtEnd = true;
        final CalendarAlarmEvent event = event(mNow - HOUR, mNow + HOUR);
        event.endAlarmId = 5;
        assertEquals(WHEN_END, CalendarAlarmInfo.ringsLeft(mProfile, event, mNow));
        // Dismissed at the end too: nothing left, the long press says so.
        event.endAlarmId = CalendarAlarmEvent.ALARM_CONSUMED;
        assertEquals(0, CalendarAlarmInfo.ringsLeft(mProfile, event, mNow));
    }

    @Test
    public void anAllDayEventRingsOnceAtItsStart() {
        mProfile.offsetEnabled = true;
        mProfile.ringAtEnd = true;
        final CalendarAlarmEvent event = event(mNow + 3 * HOUR, 0);
        assertEquals(WHEN_START, CalendarAlarmInfo.ringsLeft(mProfile, event, mNow));
        event.alarmId = CalendarAlarmEvent.ALARM_CONSUMED;
        assertEquals(0, CalendarAlarmInfo.ringsLeft(mProfile, event, mNow));
    }

    @Test
    public void aDismissedEarlyAlarmIsNoLongerOffered() {
        mProfile.offsetEnabled = true;
        final CalendarAlarmEvent event = event(mNow + 3 * HOUR, mNow + 4 * HOUR);
        event.alarmId = CalendarAlarmEvent.ALARM_CONSUMED;
        event.startAlarmId = 9;
        assertEquals(WHEN_START, CalendarAlarmInfo.ringsLeft(mProfile, event, mNow));
    }

    @Test
    public void theChoiceStartsWithWhatFits() {
        final CalendarAlarmEvent event = event(mNow + 3 * HOUR, mNow + 4 * HOUR);
        final int all = WHEN_BEFORE_START | WHEN_START | WHEN_END;
        // Nothing yet: the profile's choice.
        mProfile.taskListWhen = WHEN_END;
        assertEquals(WHEN_END, CalendarAlarmTaskList.initialWhen(mProfile, event, 2, all));
        // The same list again: what the alarm had.
        event.taskListId = 2;
        event.taskListWhen = WHEN_BEFORE_START;
        assertEquals(WHEN_BEFORE_START, CalendarAlarmTaskList.initialWhen(mProfile, event, 2, all));
        // Another list: the profile's choice again.
        assertEquals(WHEN_END, CalendarAlarmTaskList.initialWhen(mProfile, event, 3, all));
        // Only alarms that are left, at start if possible, else the first one.
        mProfile.taskListWhen = WHEN_BEFORE_END;
        assertEquals(WHEN_START, CalendarAlarmTaskList.initialWhen(mProfile, event, 3, all));
        assertEquals(WHEN_END, CalendarAlarmTaskList.initialWhen(mProfile, event, 3, WHEN_END));
        assertEquals(WHEN_BEFORE_START, CalendarAlarmTaskList.initialWhen(mProfile, event, 3, WHEN_BEFORE_START | WHEN_END));
    }

    @Test
    public void theRowSaysWhichListTheAlarmHas() {
        final List<TaskLists.TaskList> lists = List.of(new TaskLists.TaskList(2, "Grocery list", List.of("Milk")));
        final CalendarAlarmEvent event = event(mNow + 3 * HOUR, mNow + 4 * HOUR);
        assertNull(CalendarAlarmTaskList.rowText(mContext, event, lists));
        event.taskListId = 2;
        event.taskListWhen = WHEN_START | WHEN_END;
        assertEquals("Task list: Grocery list · At start, At end", CalendarAlarmTaskList.rowText(mContext, event, lists));
        event.taskListId = CalendarAlarmEvent.TASK_LIST_NONE;
        assertEquals("No task list for this alarm", CalendarAlarmTaskList.rowText(mContext, event, lists));
        event.taskListId = 9;
        assertEquals(mContext.getString(R.string.task_list_for_alarm_deleted),
            CalendarAlarmTaskList.rowText(mContext, event, lists));
    }

    @Test
    public void theProfilesListIsNamedOnlyWhenItShowsOneWhenTheAlarmRings() {
        final List<TaskLists.TaskList> lists = List.of(new TaskLists.TaskList(2, "Grocery list", List.of("Milk")));
        mProfile.taskListId = 2;
        assertNull(CalendarAlarmTaskList.profileList(mProfile, lists, mNow));
        mProfile.taskListEnabled = true;
        assertEquals("Grocery list", CalendarAlarmTaskList.profileList(mProfile, lists, mNow).name());
        // Off until a time: not before it ends, but at an alarm after it.
        mProfile.taskListEnabled = false;
        mProfile.taskListOffUntil = mNow + HOUR;
        assertNull(CalendarAlarmTaskList.profileList(mProfile, lists, mNow));
        assertNotNull(CalendarAlarmTaskList.profileList(mProfile, lists, mNow + 2 * HOUR));
        mProfile.taskListId = 5;
        assertNull(CalendarAlarmTaskList.profileList(mProfile, lists, mNow + 2 * HOUR));
    }

    /** Long press on an upcoming alarm, pick a list and when: the alarm keeps it and its row shows it. */
    @Test
    public void longPressGivesTheAlarmItsOwnList() throws Exception {
        mProfile.addProfile(mContext.getContentResolver());
        final CalendarAlarmEvent event = event(mNow + 3 * HOUR, mNow + 4 * HOUR);
        event.profileId = mProfile.id;
        event.save(mContext.getContentResolver());
        final long listId = TaskLists.getAll(mContext).get(1).id();

        try (ActivityController<CalendarProfileEventsActivity> controller = Robolectric.buildActivity(
            CalendarProfileEventsActivity.class,
            CalendarProfileEventsActivity.createIntent(mContext, mProfile.id)).setup()) {
            drain();
            final CalendarProfileEventsActivity activity = controller.get();
            assertEquals(View.VISIBLE, activity.findViewById(R.id.events_hint).getVisibility());
            final RecyclerView list = activity.findViewById(R.id.events_list);
            list.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY));
            list.layout(0, 0, 1080, 1920);
            final View row = list.getChildAt(0);
            assertNotNull(row);
            assertEquals(View.GONE, row.findViewById(R.id.event_task_list).getVisibility());

            assertTrue(row.performLongClick());
            final AlertDialog lists = (AlertDialog) ShadowDialog.getLatestDialog();
            // Like the profile, none, then the two preset lists.
            assertEquals(4, lists.getListView().getAdapter().getCount());
            // Manage lists opens Settings > Task lists, like the profile's picker.
            final android.widget.Button manage = lists.getButton(AlertDialog.BUTTON_NEUTRAL);
            assertEquals(mContext.getString(R.string.task_list_manage), manage.getText().toString());
            assertTrue(manage.performClick());
            ShadowLooper.idleMainLooper();
            final android.content.Intent settings = org.robolectric.Shadows.shadowOf(controller.get()).getNextStartedActivity();
            assertTrue(settings.getBooleanExtra(com.best.deskclock.settings.SettingsActivity.EXTRA_OPEN_TASK_LISTS, false));
            assertTrue(row.performLongClick());
            final AlertDialog again = (AlertDialog) ShadowDialog.getLatestDialog();
            again.getListView().performItemClick(null, 3, 3);
            ShadowLooper.idleMainLooper();
            final AlertDialog when = (AlertDialog) ShadowDialog.getLatestDialog();
            assertTrue(when.isShowing());
            // Only "At start" is left to ring, and it is checked from the start.
            assertEquals(1, when.getListView().getAdapter().getCount());
            assertTrue(when.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled());
            when.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            drain();

            final CalendarAlarmEvent saved = CalendarAlarmEvent.getEvent(mContext.getContentResolver(), event.id);
            assertEquals(listId, saved.taskListId);
            assertEquals(WHEN_START, saved.taskListWhen);

            // The list follows the table, a moment later.
            ShadowLooper.idleMainLooper(2, TimeUnit.SECONDS);
            drain();
            list.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY));
            list.layout(0, 0, 1080, 1920);
            final TextView text = list.getChildAt(0).findViewById(R.id.event_task_list);
            assertEquals(View.VISIBLE, text.getVisibility());
            assertTrue(text.getText().toString().startsWith("Task list: "));
        }
    }

    /** Unchecking every alarm leaves OK grayed out: a list must pop up at least once. */
    @Test
    public void whenNeedsAtLeastOneAlarm() {
        mProfile.addProfile(mContext.getContentResolver());
        mProfile.ringAtEnd = true;
        final CalendarAlarmEvent event = event(mNow + 3 * HOUR, mNow + 4 * HOUR);
        event.profileId = mProfile.id;
        final androidx.appcompat.app.AppCompatActivity activity =
            Robolectric.buildActivity(androidx.appcompat.app.AppCompatActivity.class).setup().get();
        activity.setTheme(R.style.Theme_DeskClock);
        CalendarAlarmTaskList.pick(activity, mProfile, event, TaskLists.getAll(mContext));
        ((AlertDialog) ShadowDialog.getLatestDialog()).getListView().performItemClick(null, 2, 2);
        ShadowLooper.idleMainLooper();
        final AlertDialog when = (AlertDialog) ShadowDialog.getLatestDialog();
        assertEquals(2, when.getListView().getAdapter().getCount());
        final android.widget.ListView view = when.getListView();
        // At start is checked; take it off.
        view.performItemClick(view.getChildAt(0), 0, 0);
        assertFalse(when.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled());
        view.performItemClick(view.getChildAt(1), 1, 1);
        assertTrue(when.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled());
    }

    private static void drain() throws Exception {
        for (int i = 0; i < 4; i++) {
            CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
            com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
            ShadowLooper.idleMainLooper();
        }
    }
}
