// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.databinding.TaskListEditActivityBinding;
import com.best.deskclock.databinding.TaskListEditRowBinding;
import com.best.deskclock.uicomponents.CollapsingToolbarBaseActivity;
import com.best.deskclock.uicomponents.toast.CustomToast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Edits one task list of Settings > Task lists: its name and tasks. Only the drag handle moves a
 * task, as in the Calendar tab; X removes it. Save keeps the list; Back leaves it as it was.
 */
public final class TaskListEditActivity extends CollapsingToolbarBaseActivity {

    private static final String EXTRA_LIST_ID = "list_id";
    private static final String STATE_TASKS = "state_tasks";

    private TaskListEditActivityBinding mBinding;
    private long mListId;
    private final List<String> mTasks = new ArrayList<>();
    private TaskAdapter mAdapter;
    private ItemTouchHelper mTouchHelper;
    /** Index of a task just added, to give it the keyboard once it is shown. */
    private int mFocusIndex = -1;

    /** @param listId the list to edit, 0 for a new one */
    public static Intent createIntent(Context context, long listId) {
        return new Intent(context, TaskListEditActivity.class).putExtra(EXTRA_LIST_ID, listId);
    }

    @Override
    protected String getActivityTitle() {
        return getString(getIntent().getLongExtra(EXTRA_LIST_ID, 0) > 0
            ? R.string.task_list_edit_title : R.string.task_list_new_title);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mListId = getIntent().getLongExtra(EXTRA_LIST_ID, 0);
        mBinding = TaskListEditActivityBinding.inflate(getLayoutInflater(), mBaseBinding.contentFrame, true);
        mAdapter = new TaskAdapter();
        mBinding.taskListTasks.setLayoutManager(new LinearLayoutManager(this));
        mBinding.taskListTasks.setAdapter(mAdapter);
        mTouchHelper = new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(
                ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0) {
            @Override
            public boolean isLongPressDragEnabled() {
                return false;
            }

            @Override
            public boolean onMove(@NonNull RecyclerView view, @NonNull RecyclerView.ViewHolder from,
                                  @NonNull RecyclerView.ViewHolder to) {
                final int a = from.getBindingAdapterPosition();
                final int b = to.getBindingAdapterPosition();
                if (a < 0 || b < 0) {
                    return false;
                }
                Collections.swap(mTasks, a, b);
                mAdapter.notifyItemMoved(a, b);
                return true;
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder holder, int direction) {
            }
        });
        mTouchHelper.attachToRecyclerView(mBinding.taskListTasks);
        mBinding.taskListAdd.setOnClickListener(v -> addTask());
        mBinding.taskListSave.setOnClickListener(v -> save());

        if (savedInstanceState != null) {
            mTasks.addAll(savedInstanceState.getStringArrayList(STATE_TASKS));
            mAdapter.notifyDataSetChanged();
            return;
        }
        final Context appContext = getApplicationContext();
        AppExecutors.getDiskIO().execute(() -> {
            final TaskLists.TaskList list = TaskLists.get(appContext, mListId);
            AppExecutors.getMainThread().post(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (list != null) {
                    mBinding.taskListNameInput.setText(list.name());
                    mTasks.addAll(list.tasks());
                } else {
                    mListId = 0;
                    mTasks.add("");
                }
                mAdapter.notifyDataSetChanged();
            });
        });
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putStringArrayList(STATE_TASKS, new ArrayList<>(mTasks));
    }

    private void addTask() {
        if (mTasks.size() >= TaskLists.MAX_TASKS) {
            CustomToast.showLong(this, getString(R.string.task_list_too_many, TaskLists.MAX_TASKS));
            return;
        }
        mTasks.add("");
        mFocusIndex = mTasks.size() - 1;
        mAdapter.notifyItemInserted(mFocusIndex);
    }

    private void save() {
        final String name = mBinding.taskListNameInput.getText() == null
            ? "" : mBinding.taskListNameInput.getText().toString().trim();
        if (name.isEmpty()) {
            CustomToast.showLong(this, getString(R.string.task_list_error_no_name));
            mBinding.taskListNameInput.requestFocus();
            return;
        }
        final List<String> tasks = TaskLists.cleanTasks(mTasks);
        if (tasks.isEmpty()) {
            CustomToast.showLong(this, getString(R.string.task_list_error_no_task));
            return;
        }
        final Context appContext = getApplicationContext();
        final TaskLists.TaskList list = new TaskLists.TaskList(mListId, name, tasks);
        AppExecutors.getDiskIO().execute(() -> {
            TaskLists.save(appContext, list);
            AppExecutors.getMainThread().post(() ->
                CustomToast.show(appContext, appContext.getString(R.string.task_list_saved)));
        });
        finish();
    }

    private final class TaskAdapter extends RecyclerView.Adapter<TaskHolder> {

        @NonNull
        @Override
        public TaskHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new TaskHolder(TaskListEditRowBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull TaskHolder holder, int position) {
            holder.bind(mTasks.get(position));
            if (position == mFocusIndex) {
                mFocusIndex = -1;
                holder.mBinding.taskText.post(holder.mBinding.taskText::requestFocus);
            }
        }

        @Override
        public int getItemCount() {
            return mTasks.size();
        }
    }

    private final class TaskHolder extends RecyclerView.ViewHolder {

        private final TaskListEditRowBinding mBinding;
        private boolean mSettingText;

        @SuppressLint("ClickableViewAccessibility")
        TaskHolder(TaskListEditRowBinding binding) {
            super(binding.getRoot());
            mBinding = binding;
            binding.taskText.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                }

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                }

                @Override
                public void afterTextChanged(Editable s) {
                    // Long tasks wrap; Enter makes no second line, a task is one line.
                    final int newline = s.toString().indexOf('\n');
                    if (newline >= 0) {
                        s.replace(newline, newline + 1, " ");
                        return;
                    }
                    final int position = getBindingAdapterPosition();
                    if (!mSettingText && position >= 0 && position < mTasks.size()) {
                        mTasks.set(position, s.toString());
                    }
                }
            });
            binding.taskRemove.setOnClickListener(v -> {
                final int position = getBindingAdapterPosition();
                if (position >= 0 && position < mTasks.size()) {
                    mTasks.remove(position);
                    mAdapter.notifyItemRemoved(position);
                }
            });
            binding.taskDragHandle.setOnTouchListener((v, event) -> {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    mTouchHelper.startDrag(this);
                }
                return true;
            });
        }

        void bind(String text) {
            mSettingText = true;
            mBinding.taskText.setText(text);
            mSettingText = false;
        }
    }
}
