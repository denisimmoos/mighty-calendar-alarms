// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import android.content.Context;
import android.graphics.PixelFormat;
import android.os.Build;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.SdkUtils;

/**
 * The task list pop-up over other apps, while the phone is unlocked: Android lets an app open a
 * window from the background only this way, with "Display over other apps" allowed.
 */
final class TaskListOverlay {

    private TaskListOverlay() {
    }

    /** Must run on the main thread. */
    static void show(Context context, long alarmId) {
        final Context appContext = context.getApplicationContext();
        CalendarTaskList.setShowing(appContext, alarmId, true);
        AppExecutors.getDiskIO().execute(() -> {
            final TaskListRuns.Run run = TaskListRuns.get(appContext, alarmId);
            AppExecutors.getMainThread().post(() -> {
                if (run == null || run.done) {
                    CalendarTaskList.setShowing(appContext, alarmId, false);
                    return;
                }
                try {
                    add(appContext, run);
                } catch (RuntimeException e) {
                    LogUtils.w("TaskListOverlay: no window over other apps: " + e);
                    CalendarTaskList.setShowing(appContext, alarmId, false);
                }
            });
        });
    }

    private static void add(Context context, TaskListRuns.Run run) {
        final WindowManager windows = context.getSystemService(WindowManager.class);
        final Context themed = new ContextThemeWrapper(context, R.style.Theme_DeskClock);
        // Back closes it like X, as in the window over the lock screen.
        final View[] holder = new View[1];
        final Runnable close = () -> {
            if (holder[0] != null && holder[0].isAttachedToWindow()) {
                windows.removeView(holder[0]);
            }
            CalendarTaskList.setShowing(context, run.alarmId, false);
        };
        final FrameLayout frame = new FrameLayout(themed) {
            @Override
            public boolean dispatchKeyEvent(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP) {
                    close.run();
                    return true;
                }
                return super.dispatchKeyEvent(event);
            }
        };
        holder[0] = frame;
        closeOnBack(frame, close);
        LayoutInflater.from(themed).inflate(R.layout.task_list_popup, frame, true);
        // A window over other apps would cover the app that opens a link or file: the list moves
        // to a window of its own with the link opened on top, so Back comes back to the list.
        // The window is closed only after the start: while it shows, Android lets the app start
        // an activity from the background (Display over other apps with a visible window).
        new TaskListPopup(frame, run, close, close, intent -> {
            try {
                context.startActivity(TaskListActivity.createOpenIntent(context, run.alarmId, intent));
            } catch (RuntimeException e) {
                LogUtils.w("TaskListOverlay: could not open the list window: " + e);
                TaskListLinks.start(context, intent);
            }
            close.run();
        });
        final WindowManager.LayoutParams params = new WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_DIM_BEHIND,
            PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.CENTER;
        params.dimAmount = 0f;
        windows.addView(frame, params);
    }

    /**
     * Android 13 and newer send Back to a window as a callback instead of a key when predictive
     * Back is on, which is the default for apps that target Android 16 and newer; older ones get
     * the key, see {@code dispatchKeyEvent}.
     */
    private static void closeOnBack(View frame, Runnable close) {
        if (SdkUtils.isAtLeastAndroid13()) {
            BackCallback.register(frame, close);
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private static final class BackCallback {

        private BackCallback() {
        }

        static void register(View frame, Runnable close) {
            final OnBackInvokedCallback callback = close::run;
            frame.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override
                public void onViewAttachedToWindow(@NonNull View view) {
                    final OnBackInvokedDispatcher dispatcher = view.findOnBackInvokedDispatcher();
                    if (dispatcher != null) {
                        dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback);
                    }
                }

                @Override
                public void onViewDetachedFromWindow(@NonNull View view) {
                    final OnBackInvokedDispatcher dispatcher = view.findOnBackInvokedDispatcher();
                    if (dispatcher != null) {
                        dispatcher.unregisterOnBackInvokedCallback(callback);
                    }
                }
            });
        }
    }
}
