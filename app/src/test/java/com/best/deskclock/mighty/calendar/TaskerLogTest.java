// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.mighty.tasker.CalendarTasker;
import com.best.deskclock.mighty.tasker.TaskerBridge;

import org.json.JSONArray;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.List;
import java.util.Map;

/** How the alarm log shows, counts and backs up a Tasker task (#77). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class TaskerLogTest {

    private final Context context = ApplicationProvider.getApplicationContext();

    private static CalendarAlarmLog.Entry tasker(String details) {
        final CalendarAlarmLog.Entry entry = new CalendarAlarmLog.Entry();
        entry.time = System.currentTimeMillis();
        entry.type = CalendarAlarmLog.TASKER;
        entry.title = "Alarm: Dentist";
        entry.details = details;
        return entry;
    }

    @Test
    public void aStartedTaskIsNoProblem() {
        final CalendarAlarmLog.Entry ok = tasker("OK;start;Lights on");
        assertFalse(CalendarAlarmLog.isProblem(ok));
        assertEquals(context.getString(R.string.alarm_log_tasker_started, "Lights on",
            context.getString(R.string.tasker_when_start)), CalendarAlarmLog.describeOutcome(context, ok));
    }

    @Test
    public void everyFailureSaysWhyAndIsAProblem() {
        for (TaskerBridge.Status status : TaskerBridge.Status.values()) {
            if (status == TaskerBridge.Status.OK) {
                continue;
            }
            final CalendarAlarmLog.Entry entry = tasker(status.name() + ";snooze;Lights on");
            assertTrue(status.name(), CalendarAlarmLog.isProblem(entry));
            assertEquals(context.getString(R.string.alarm_log_tasker_not_started, "Lights on",
                    context.getString(R.string.tasker_trigger_snooze), context.getString(TaskerBridge.describe(status))),
                CalendarAlarmLog.describeOutcome(context, entry));
        }
    }

    @Test
    public void eachTriggerHasItsOwnWords() {
        final Map<String, Integer> words = Map.of(
            CalendarTasker.TRIGGER_BEFORE_START, R.string.tasker_when_before_start,
            CalendarTasker.TRIGGER_START, R.string.tasker_when_start,
            CalendarTasker.TRIGGER_BEFORE_END, R.string.tasker_when_before_end,
            CalendarTasker.TRIGGER_END, R.string.tasker_when_end,
            CalendarTasker.TRIGGER_SNOOZE, R.string.tasker_trigger_snooze,
            CalendarTasker.TRIGGER_SNOOZE_RING, R.string.tasker_trigger_snooze_ring,
            CalendarTasker.TRIGGER_TEST, R.string.tasker_trigger_test);
        for (Map.Entry<String, Integer> e : words.entrySet()) {
            assertEquals(e.getKey(), context.getString(R.string.alarm_log_tasker_started, "T",
                context.getString(e.getValue())), CalendarAlarmLog.describeTasker(context, "OK;" + e.getKey() + ";T"));
        }
    }

    @Test
    public void unreadableDetailsDoNotCrash() {
        // An unknown status is shown as it is; a task name may hold ";".
        assertTrue(CalendarAlarmLog.describeTasker(context, "WHATEVER;start;A;B").contains("A;B"));
        assertTrue(CalendarAlarmLog.describeTasker(context, "WHATEVER;start;A;B").contains("WHATEVER"));
        CalendarAlarmLog.describeTasker(context, null);
        CalendarAlarmLog.describeTasker(context, "");
        assertTrue(CalendarAlarmLog.isProblem(tasker(null)));
    }

    @Test
    public void taskerEntriesSurviveTheBackup() throws Exception {
        final CalendarAlarmLog.Entry entry = tasker("NO_PERMISSION;end;Lights on");
        entry.profileName = "Work";
        CalendarAlarmLog.insert(context, entry);
        final JSONArray backup = CalendarAlarmLog.export(context);
        CalendarAlarmLog.restore(context, new JSONArray(backup.toString()), Map.of());
        final List<CalendarAlarmLog.Entry> back = CalendarAlarmLog.getEntries(context, -1);
        assertTrue(back.toString(), back.stream().anyMatch(e -> CalendarAlarmLog.TASKER.equals(e.type)
            && "NO_PERMISSION;end;Lights on".equals(e.details) && "Alarm: Dentist".equals(e.title)));
    }
}
