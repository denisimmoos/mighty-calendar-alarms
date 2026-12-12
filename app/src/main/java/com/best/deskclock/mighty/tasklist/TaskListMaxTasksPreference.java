// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import android.content.Context;
import android.util.AttributeSet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.best.deskclock.R;
import com.best.deskclock.mighty.calendar.IntSliderPreference;

/** Settings > Task lists: the most tasks a list can have, 1 to 25, 10 by default. */
public class TaskListMaxTasksPreference extends IntSliderPreference {

    public TaskListMaxTasksPreference(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected int min() {
        return TaskLists.MIN_MAX_TASKS;
    }

    @Override
    protected int max() {
        return TaskLists.MAX_TASKS;
    }

    @Override
    protected int step() {
        return 1;
    }

    @Override
    protected int defaultValue() {
        return TaskLists.DEFAULT_MAX_TASKS;
    }

    @Override
    protected int load() {
        return TaskLists.getMaxTasks(getContext());
    }

    @Override
    protected void store(int value) {
        TaskLists.setMaxTasks(getContext(), value);
    }

    @Override
    protected String describe(int value) {
        return getContext().getResources().getQuantityString(R.plurals.task_lists_task_count, value, value);
    }

    @Override
    protected int lessDescription() {
        return R.string.task_lists_max_fewer;
    }

    @Override
    protected int moreDescription() {
        return R.string.task_lists_max_more;
    }
}
