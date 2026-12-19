// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import android.content.Context;
import android.util.AttributeSet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.best.deskclock.R;
import com.best.deskclock.mighty.calendar.CalendarSyncInterval;
import com.best.deskclock.mighty.calendar.IntSliderPreference;

/**
 * Settings > Task lists slider (#114): how long after X a task list comes back, from 1 to 60 minutes. Uses the app's usual slider row.
 */
public class TaskListBringBackEveryPreference extends IntSliderPreference {

    public TaskListBringBackEveryPreference(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected int min() {
        return TaskListBringBack.MIN_EVERY_MINUTES;
    }

    @Override
    protected int max() {
        return TaskListBringBack.MAX_EVERY_MINUTES;
    }

    @Override
    protected int step() {
        return 1;
    }

    @Override
    protected int defaultValue() {
        return TaskListBringBack.DEFAULT_EVERY_MINUTES;
    }

    @Override
    protected int load() {
        return TaskListBringBack.getEveryMinutes(getContext());
    }

    @Override
    protected void store(int value) {
        TaskListBringBack.setEveryMinutes(getContext(), value);
    }

    @Override
    protected String describe(int value) {
        return CalendarSyncInterval.describeLength(getContext(), value);
    }

    @Override
    protected int lessDescription() {
        return R.string.task_list_back_every_less;
    }

    @Override
    protected int moreDescription() {
        return R.string.task_list_back_every_more;
    }
}
