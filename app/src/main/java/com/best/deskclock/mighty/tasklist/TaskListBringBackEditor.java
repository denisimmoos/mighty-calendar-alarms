// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import android.content.Context;
import android.os.Bundle;
import android.view.View;

import com.best.deskclock.R;
import com.best.deskclock.databinding.TaskListEditActivityBinding;
import com.best.deskclock.mighty.calendar.CalendarSyncInterval;

/**
 * The "Bring back" section of the list editor (#114): like the settings, own times, or never.
 * "Like Settings" names the settings' times; the sliders show only with "Own times".
 */
final class TaskListBringBackEditor {

    private static final String STATE_MODE = "bring_back_mode";
    private static final String STATE_EVERY = "bring_back_every";
    private static final String STATE_STOP = "bring_back_stop";

    private final Context mContext;
    private final TaskListEditActivityBinding mBinding;

    TaskListBringBackEditor(Context context, TaskListEditActivityBinding binding) {
        mContext = context;
        mBinding = binding;
        mBinding.taskListBackMode.setOnCheckedChangeListener((group, id) -> update());
        mBinding.taskListBackEvery.addOnChangeListener((slider, value, fromUser) -> update());
        mBinding.taskListBackStop.addOnChangeListener((slider, value, fromUser) -> update());
        bind(TaskLists.BringBack.DEFAULT);
    }

    /** Shows the list's choice. */
    void bind(TaskLists.BringBack bringBack) {
        mBinding.taskListBackMode.check(switch (bringBack.mode()) {
            case TaskLists.BringBack.OWN -> R.id.task_list_back_own;
            case TaskLists.BringBack.NEVER -> R.id.task_list_back_never;
            default -> R.id.task_list_back_like_settings;
        });
        mBinding.taskListBackEvery.setValue(bringBack.everyMinutes());
        mBinding.taskListBackStop.setValue(bringBack.stopMinutes());
        update();
    }

    /** @return the choice as it is on screen */
    TaskLists.BringBack bringBack() {
        final int checked = mBinding.taskListBackMode.getCheckedRadioButtonId();
        final int mode = checked == R.id.task_list_back_own ? TaskLists.BringBack.OWN
            : checked == R.id.task_list_back_never ? TaskLists.BringBack.NEVER : TaskLists.BringBack.LIKE_SETTINGS;
        return new TaskLists.BringBack(mode, Math.round(mBinding.taskListBackEvery.getValue()),
            Math.round(mBinding.taskListBackStop.getValue()));
    }

    void saveState(Bundle out) {
        final TaskLists.BringBack bringBack = bringBack();
        out.putInt(STATE_MODE, bringBack.mode());
        out.putInt(STATE_EVERY, bringBack.everyMinutes());
        out.putInt(STATE_STOP, bringBack.stopMinutes());
    }

    void restoreState(Bundle in) {
        bind(new TaskLists.BringBack(in.getInt(STATE_MODE), in.getInt(STATE_EVERY, TaskListBringBack.DEFAULT_EVERY_MINUTES),
            in.getInt(STATE_STOP, TaskListBringBack.DEFAULT_STOP_MINUTES)));
    }

    private void update() {
        final boolean own = mBinding.taskListBackMode.getCheckedRadioButtonId() == R.id.task_list_back_own;
        mBinding.taskListBackOwnFields.setVisibility(own ? View.VISIBLE : View.GONE);
        mBinding.taskListBackLikeSettings.setText(likeSettingsText());
        mBinding.taskListBackEveryLabel.setText(mContext.getString(R.string.task_list_back_every_value,
            length(Math.round(mBinding.taskListBackEvery.getValue()))));
        mBinding.taskListBackStopLabel.setText(mContext.getString(R.string.task_list_back_stop_value,
            length(Math.round(mBinding.taskListBackStop.getValue()))));
    }

    /** @return for example "Like Settings: every 3 min, stops after 3 h", or "... (off)" */
    private String likeSettingsText() {
        if (!TaskListBringBack.isEnabled(mContext)) {
            return mContext.getString(R.string.task_list_back_like_settings_off);
        }
        return mContext.getString(R.string.task_list_back_like_settings,
            length(TaskListBringBack.getEveryMinutes(mContext)), length(TaskListBringBack.getStopMinutes(mContext)));
    }

    private String length(int minutes) {
        // "3 h" never breaks between number and unit.
        return CalendarSyncInterval.describeLength(mContext, minutes).replace(' ', '\u00A0');
    }
}
