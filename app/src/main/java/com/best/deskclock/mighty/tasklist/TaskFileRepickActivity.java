// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.uicomponents.toast.CustomToast;

/**
 * One tap on a linked file whose copy is gone (for example after a restore on a new phone): the
 * file picker opens where the file was picked, and the picked file goes into the same link, so
 * every list and the open pop-up have it again. Nothing else changes.
 */
public class TaskFileRepickActivity extends AppCompatActivity {

    private static final String EXTRA_URI = "task_file_uri";
    private static final String EXTRA_NAME = "task_file_name";

    private ActivityResultLauncher<String[]> mPick;
    private TaskLists.TaskFile mFile;

    /** @return the intent that picks the file of this link again */
    @NonNull
    public static Intent createIntent(Context context, TaskLists.TaskFile file) {
        return new Intent(context, TaskFileRepickActivity.class)
            .putExtra(EXTRA_URI, file.uri())
            .putExtra(EXTRA_NAME, file.name());
    }

    /** The system file picker, opened where the file was picked when that is known. */
    static final class PickAt extends ActivityResultContracts.OpenDocument {

        @Nullable
        private Uri mInitial;

        PickAt(@Nullable Uri initial) {
            mInitial = initial;
        }

        /** Where the next pick starts; {@code null} for the picker's own choice. */
        void setInitial(@Nullable Uri initial) {
            mInitial = initial;
        }

        @NonNull
        @Override
        public Intent createIntent(@NonNull Context context, @NonNull String[] input) {
            final Intent intent = super.createIntent(context, input);
            if (mInitial != null) {
                intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, mInitial);
            }
            return intent;
        }
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        final String uri = getIntent().getStringExtra(EXTRA_URI);
        final String name = getIntent().getStringExtra(EXTRA_NAME);
        mFile = new TaskLists.TaskFile(uri, name);
        if (TaskListFiles.fileOf(this, mFile) == null) {
            finish();
            return;
        }
        mPick = registerForActivityResult(new PickAt(TaskListFiles.sourceOf(this, mFile)), this::onPicked);
        if (savedInstanceState == null) {
            CustomToast.showLong(this, getString(R.string.task_list_file_pick_again_hint, mFile.name()));
            try {
                mPick.launch(new String[]{"*/*"});
            } catch (ActivityNotFoundException e) {
                CustomToast.showLong(this, getString(R.string.task_lists_import_no_picker));
                finish();
            }
        }
    }

    private void onPicked(@Nullable Uri picked) {
        if (picked == null) {
            finish();
            return;
        }
        final Context appContext = getApplicationContext();
        final TaskLists.TaskFile file = mFile;
        AppExecutors.getDiskIO().execute(() -> {
            final TaskListFiles.Problem problem = TaskListFiles.refill(appContext, file, picked);
            AppExecutors.getMainThread().post(() -> {
                if (problem == null) {
                    CustomToast.show(appContext, appContext.getString(R.string.task_list_file_linked_again, file.name()));
                    setResult(Activity.RESULT_OK);
                } else {
                    CustomToast.showLong(appContext, appContext.getString(
                        problem == TaskListFiles.Problem.TOO_LARGE
                            ? R.string.task_list_file_too_large : R.string.task_list_file_unreadable,
                        TaskListFiles.MAX_BYTES / (1024 * 1024)));
                }
                finish();
            });
        });
    }
}
