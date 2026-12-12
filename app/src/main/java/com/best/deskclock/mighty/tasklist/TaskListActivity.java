// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;

/**
 * The task list pop-up as a window of its own: over the lock screen (on top of the alarm screen)
 * and when opened from its notification. X and Back close it with the ticks kept; OK, only with
 * every task ticked, finishes the list.
 */
public class TaskListActivity extends AppCompatActivity {

    private static final String EXTRA_ALARM_ID = "alarm_id";

    private long mAlarmId;
    private boolean mOwnsShowing;

    public static Intent createIntent(Context context, long alarmId) {
        return new Intent(context, TaskListActivity.class)
            .putExtra(EXTRA_ALARM_ID, alarmId)
            .setData(Uri.parse("mca://task-list/" + alarmId))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setShowWhenLocked(true);
        mAlarmId = getIntent().getLongExtra(EXTRA_ALARM_ID, -1);
        if (savedInstanceState == null && CalendarTaskList.isShowing(mAlarmId)) {
            // Already on screen (over other apps or in another window).
            finish();
            return;
        }
        CalendarTaskList.setShowing(mAlarmId, true);
        mOwnsShowing = true;
        setContentView(R.layout.task_list_popup);
        final View root = findViewById(R.id.taskListScrim);
        root.setVisibility(View.INVISIBLE);
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                finish();
            }
        });
        final Context appContext = getApplicationContext();
        AppExecutors.getDiskIO().execute(() -> {
            final TaskListRuns.Run run = TaskListRuns.get(appContext, mAlarmId);
            AppExecutors.getMainThread().post(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (run == null || run.done) {
                    finish();
                    return;
                }
                new TaskListPopup(root, run, this::finish, this::finish, this::open);
                root.setVisibility(View.VISIBLE);
            });
        });
    }

    /**
     * Opens a link or file of the list. Over the lock screen the phone is unlocked first, so the
     * other app shows; the list closes with its ticks kept, the notification brings it back.
     */
    private void open(Intent intent) {
        final KeyguardManager keyguard = getSystemService(KeyguardManager.class);
        if (keyguard == null || !keyguard.isKeyguardLocked()) {
            if (TaskListLinks.start(this, intent)) {
                finish();
            }
            return;
        }
        keyguard.requestDismissKeyguard(this, new KeyguardManager.KeyguardDismissCallback() {
            @Override
            public void onDismissSucceeded() {
                if (TaskListLinks.start(TaskListActivity.this, intent)) {
                    finish();
                }
            }
        });
    }

    @Override
    protected void onDestroy() {
        if (mOwnsShowing) {
            CalendarTaskList.setShowing(mAlarmId, false);
        }
        super.onDestroy();
    }
}
