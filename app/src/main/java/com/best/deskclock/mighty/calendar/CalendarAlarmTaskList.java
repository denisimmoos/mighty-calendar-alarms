// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.appcompat.app.AlertDialog;

import com.best.deskclock.R;
import com.best.deskclock.mighty.tasker.CalendarTasker;
import com.best.deskclock.mighty.tasklist.TaskListCoupling;
import com.best.deskclock.mighty.tasklist.TaskLists;
import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.settings.SettingsActivity;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.List;

/**
 * A task list for one upcoming alarm, given by a long press on it in the profile's upcoming
 * alarms: one of the lists, none this time, or the profile's again. The list then pops up at the
 * alarms of this event chosen under "When", instead of the profile's list.
 */
public final class CalendarAlarmTaskList {

    /** The "When" bits in the order of the profile's chips. */
    private static final int[] WHEN_BITS = {CalendarTasker.WHEN_BEFORE_START, CalendarTasker.WHEN_START,
        CalendarTasker.WHEN_BEFORE_END, CalendarTasker.WHEN_END};
    private static final int[] WHEN_LABELS = {R.string.tasker_when_before_start, R.string.tasker_when_start,
        R.string.tasker_when_before_end, R.string.tasker_when_end};

    private CalendarAlarmTaskList() {
    }

    /** Asks which task list the alarm gets. {@code lists} are all lists, in their order. */
    static void pick(Context context, CalendarProfile profile, CalendarAlarmEvent event, List<TaskLists.TaskList> lists) {
        final TaskLists.TaskList coupled = new TaskListCoupling.Matcher(lists, System.currentTimeMillis())
            .first(event.title);
        final long now = System.currentTimeMillis();
        final int left = CalendarAlarmInfo.ringsLeft(profile, event, now);
        if (left == 0) {
            Toast.makeText(context, R.string.task_list_for_alarm_no_ring, Toast.LENGTH_SHORT).show();
            return;
        }
        final List<String> items = new ArrayList<>(lists.size() + 2);
        final TaskLists.TaskList profileList = profileList(profile, lists, Math.max(now, event.begin));
        // Without a list of the profile, a list whose regex finds the title pops up: "Automatic".
        items.add(profileList != null ? context.getString(R.string.task_list_for_alarm_profile, profileList.name())
            : coupled != null ? context.getString(R.string.task_list_for_alarm_auto, coupled.name(),
                coupled.coupling().regex())
            : context.getString(R.string.task_list_for_alarm_profile_none));
        items.add(context.getString(R.string.task_list_for_alarm_none));
        int checked = event.taskListId == CalendarAlarmEvent.TASK_LIST_NONE ? 1 : 0;
        for (int i = 0; i < lists.size(); i++) {
            items.add(lists.get(i).name());
            if (lists.get(i).id() == event.taskListId) {
                checked = i + 2;
            }
        }
        new MaterialAlertDialogBuilder(context)
            .setTitle(R.string.task_list_for_alarm_title)
            .setSingleChoiceItems(items.toArray(new CharSequence[0]), checked, (dialog, which) -> {
                dialog.dismiss();
                if (which == 0) {
                    save(context, event, CalendarAlarmEvent.TASK_LIST_OF_PROFILE, 0);
                } else if (which == 1) {
                    save(context, event, CalendarAlarmEvent.TASK_LIST_NONE, 0);
                } else {
                    pickWhen(context, profile, event, lists.get(which - 2), left);
                }
            })
            // Like the profile's picker: new or changed lists are offered on the next long press.
            .setNeutralButton(R.string.task_list_manage, (dialog, which) -> context.startActivity(
                new Intent(context, SettingsActivity.class).putExtra(SettingsActivity.EXTRA_OPEN_TASK_LISTS, true)))
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    /** Asks at which of the event's alarms that are left the list pops up; at least one. */
    private static void pickWhen(Context context, CalendarProfile profile, CalendarAlarmEvent event,
                                 TaskLists.TaskList list, int left) {
        final List<Integer> bits = new ArrayList<>(WHEN_BITS.length);
        final List<CharSequence> labels = new ArrayList<>(WHEN_BITS.length);
        for (int i = 0; i < WHEN_BITS.length; i++) {
            if ((left & WHEN_BITS[i]) != 0) {
                bits.add(WHEN_BITS[i]);
                labels.add(context.getString(WHEN_LABELS[i]));
            }
        }
        final int start = initialWhen(profile, event, list.id(), left);
        final boolean[] checked = new boolean[bits.size()];
        for (int i = 0; i < bits.size(); i++) {
            checked[i] = (start & bits.get(i)) != 0;
        }
        final AlertDialog dialog = new MaterialAlertDialogBuilder(context)
            .setTitle(context.getString(R.string.task_list_for_alarm_when_title, list.name()))
            .setMultiChoiceItems(labels.toArray(new CharSequence[0]), checked, null)
            .setPositiveButton(android.R.string.ok, (d, w) -> {
                int when = 0;
                for (int i = 0; i < bits.size(); i++) {
                    if (checked[i]) {
                        when |= bits.get(i);
                    }
                }
                save(context, event, list.id(), when);
            })
            .setNegativeButton(android.R.string.cancel, null)
            .create();
        dialog.setOnShowListener(d -> dialog.getListView().setOnItemClickListener((parent, view, position, id) -> {
            checked[position] = dialog.getListView().isItemChecked(position);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(anyChecked(checked));
        }));
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(anyChecked(checked));
    }

    /**
     * @return the "When" bits to start with: what the alarm already had for this list, else the
     * profile's choice, else at start, else the first alarm left; always only alarms that are left.
     */
    @VisibleForTesting
    static int initialWhen(CalendarProfile profile, CalendarAlarmEvent event, long listId, int left) {
        if (event.taskListId == listId && (event.taskListWhen & left) != 0) {
            return event.taskListWhen & left;
        }
        if ((profile.taskListWhen & left) != 0) {
            return profile.taskListWhen & left;
        }
        if ((left & CalendarTasker.WHEN_START) != 0) {
            return CalendarTasker.WHEN_START;
        }
        return Integer.lowestOneBit(left);
    }

    /**
     * @return the profile's own list if it shows one at {@code at} (switched on, or its "Off
     * until" over by then, with tasks), else {@code null}: as when the alarm rings
     */
    @Nullable
    static TaskLists.TaskList profileList(CalendarProfile profile, List<TaskLists.TaskList> lists, long at) {
        final TaskLists.TaskList list = TaskListCoupling.find(lists, profile.taskListId);
        return TaskListCoupling.profileShowsList(profile, list, at) ? list : null;
    }

    /** What the alarm's row says about its task list, and how it looks. */
    record Row(@NonNull String text, @NonNull Kind kind) {

        enum Kind {
            /** The alarm's own choice or the profile's list. */
            PLAIN,
            /** A list by its regex coupling. */
            REGEX,
            /** A list's regex finds the title, but something else decides. */
            OVERRULED
        }
    }

    /**
     * @return what the alarm's row says about its task list: its own choice, for example "Task
     * list: Grocery list · At start"; a list by regex coupling, "Task list: Travel checklist · At
     * start · regex Flight|Trip"; with " · regex … overruled" when a list's regex finds the title
     * but something else decides; {@code null} when nothing is to say (it follows the profile and
     * no regex finds it)
     */
    @Nullable
    static Row row(Context context, CalendarProfile profile, CalendarAlarmEvent event,
                   List<TaskLists.TaskList> lists, TaskListCoupling.Matcher matcher, long now) {
        final TaskListCoupling.Choice choice = TaskListCoupling.chooseFor(profile, event, lists, matcher, now);
        final TaskLists.TaskList coupled = choice.coupled();
        if (choice.source() == TaskListCoupling.Source.REGEX) {
            return new Row(context.getString(R.string.task_list_for_alarm_regex, coupled.name(),
                whenText(context, coupled.coupling().when()), coupled.coupling().regex()), Row.Kind.REGEX);
        }
        String text = rowText(context, event, lists);
        if (text == null && choice.source() == TaskListCoupling.Source.PROFILE && coupled != null) {
            text = context.getString(R.string.task_list_for_alarm_profile_row, choice.list().name());
        }
        if (text == null) {
            return null;
        }
        if (coupled == null) {
            return new Row(text, Row.Kind.PLAIN);
        }
        return new Row(text + " · " + context.getString(R.string.task_list_for_alarm_regex_overruled,
            coupled.coupling().regex()), Row.Kind.OVERRULED);
    }

    /**
     * @return what the alarm's row says about its own task list, for example "Task list: Grocery
     * list · At start", or {@code null} when it follows the profile.
     */
    @Nullable
    static String rowText(Context context, CalendarAlarmEvent event, List<TaskLists.TaskList> lists) {
        if (!event.hasOwnTaskList()) {
            return null;
        }
        if (event.taskListId == CalendarAlarmEvent.TASK_LIST_NONE) {
            return context.getString(R.string.task_list_for_alarm_none);
        }
        for (TaskLists.TaskList list : lists) {
            if (list.id() == event.taskListId) {
                return context.getString(R.string.task_list_for_alarm_row, list.name(), whenText(context, event.taskListWhen));
            }
        }
        return context.getString(R.string.task_list_for_alarm_deleted);
    }

    /** @return the chosen alarms, for example "Before start, at end" */
    public static String whenText(Context context, int when) {
        final List<String> parts = new ArrayList<>(WHEN_BITS.length);
        for (int i = 0; i < WHEN_BITS.length; i++) {
            if ((when & WHEN_BITS[i]) != 0) {
                parts.add(context.getString(WHEN_LABELS[i]));
            }
        }
        return String.join(", ", parts);
    }

    private static boolean anyChecked(boolean[] checked) {
        for (boolean c : checked) {
            if (c) {
                return true;
            }
        }
        return false;
    }

    private static void save(Context context, CalendarAlarmEvent event, long listId, int when) {
        final Context appContext = context.getApplicationContext();
        final long rowId = event.id;
        CalendarAlarmSync.EXECUTOR.execute(() -> CalendarAlarmSync.setEventTaskList(appContext, rowId, listId, when));
    }
}
