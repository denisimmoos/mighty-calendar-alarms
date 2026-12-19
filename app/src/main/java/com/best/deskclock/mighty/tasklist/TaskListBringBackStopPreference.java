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
 * Settings > Task lists slider (#114): how long after it popped up a task list stops coming back, from 15 minutes to 24 hours in 15-minute steps. Uses the app's usual slider row.
 */
public class TaskListBringBackStopPreference extends IntSliderPreference {

    public TaskListBringBackStopPreference(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected int min() {
        return TaskListBringBack.MIN_STOP_MINUTES;
    }

    @Override
    protected int max() {
        return TaskListBringBack.MAX_STOP_MINUTES;
    }

    @Override
    protected int step() {
        return TaskListBringBack.STOP_STEP_MINUTES;
    }

    @Override
    protected int defaultValue() {
        return TaskListBringBack.DEFAULT_STOP_MINUTES;
    }

    @Override
    protected int load() {
        return TaskListBringBack.getStopMinutes(getContext());
    }

    @Override
    protected void store(int value) {
        TaskListBringBack.setStopMinutes(getContext(), value);
    }

    @Override
    protected String describe(int value) {
        return CalendarSyncInterval.describeLength(getContext(), value);
    }

    @Override
    protected int lessDescription() {
        return R.string.task_list_back_stop_less;
    }

    @Override
    protected int moreDescription() {
        return R.string.task_list_back_stop_more;
    }

    /** Also rounds to whole 15-minute steps. */
    @Override
    protected int clamp(int value) {
        return TaskListBringBack.clampStop(value);
    }
}
