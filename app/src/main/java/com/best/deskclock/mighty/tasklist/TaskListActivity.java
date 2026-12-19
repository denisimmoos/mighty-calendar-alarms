// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.IntentCompat;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.utils.SdkUtils;

/**
 * The task list pop-up as a window of its own: over the lock screen (on top of the alarm screen)
 * and when opened from its notification. X and Back close it with the ticks kept; OK, only with
 * every task ticked, finishes the list.
 */
public class TaskListActivity extends AppCompatActivity {

    private static final String EXTRA_ALARM_ID = "alarm_id";
    /** A link or file to open on top of the list right away (from the window over other apps). */
    private static final String EXTRA_OPEN = "open";

    private long mAlarmId;
    private boolean mOwnsShowing;

    public static Intent createIntent(Context context, long alarmId) {
        return new Intent(context, TaskListActivity.class)
            .putExtra(EXTRA_ALARM_ID, alarmId)
            .setData(Uri.parse("mca://task-list/" + alarmId))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
    }

    /** The list as its own window, with a link or file opened on top of it: Back comes back to the list. */
    static Intent createOpenIntent(Context context, long alarmId, Intent open) {
        return createIntent(context, alarmId).putExtra(EXTRA_OPEN, open);
    }

    // FLAG_SHOW_WHEN_LOCKED: Android 8.0 has no setShowWhenLocked yet.
    @SuppressWarnings("deprecation")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (SdkUtils.isAtLeastAndroid81()) {
            setShowWhenLocked(true);
        } else {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED);
        }
        mAlarmId = getIntent().getLongExtra(EXTRA_ALARM_ID, -1);
        if (savedInstanceState == null && CalendarTaskList.isShowing(mAlarmId)) {
            // Already on screen (over other apps or in another window).
            finish();
            return;
        }
        CalendarTaskList.setShowing(getApplicationContext(), mAlarmId, true);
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
                final Intent open = savedInstanceState == null
                    ? IntentCompat.getParcelableExtra(getIntent(), EXTRA_OPEN, Intent.class) : null;
                if (open != null) {
                    open(open);
                }
            });
        });
    }

    /**
     * Opens a link or file of the list on top of it: Back comes back to the list, so every link
     * and file can be opened again and again. Over the lock screen the phone is unlocked first.
     */
    private void open(Intent intent) {
        final KeyguardManager keyguard = getSystemService(KeyguardManager.class);
        if (keyguard == null || !keyguard.isKeyguardLocked()) {
            TaskListLinks.start(this, intent);
            return;
        }
        keyguard.requestDismissKeyguard(this, new KeyguardManager.KeyguardDismissCallback() {
            @Override
            public void onDismissSucceeded() {
                TaskListLinks.start(TaskListActivity.this, intent);
            }
        });
    }

    @Override
    protected void onDestroy() {
        if (mOwnsShowing) {
            CalendarTaskList.setShowing(getApplicationContext(), mAlarmId, false);
        }
        super.onDestroy();
    }
}
