// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import android.content.Context;
import android.graphics.Paint;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.best.deskclock.R;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.progressindicator.LinearProgressIndicator;

/**
 * Fills the task list pop-up ({@code task_list_popup}) and handles its taps. Used by the window
 * over the lock screen ({@link TaskListActivity}) and the one over other apps
 * ({@link TaskListOverlay}).
 */
final class TaskListPopup {

    private final Context mContext;
    private final View mRoot;
    private final TaskListRuns.Run mRun;

    /**
     * @param onClose X: closes the window, the ticks stay
     * @param onDone  OK with every task ticked: closes the window
     */
    TaskListPopup(View root, TaskListRuns.Run run, Runnable onClose, Runnable onDone) {
        mContext = root.getContext().getApplicationContext();
        mRoot = root;
        mRun = run;
        ((TextView) root.findViewById(R.id.taskListTitle)).setText(run.listName);
        final TextView subtitle = root.findViewById(R.id.taskListSubtitle);
        subtitle.setText(subtitle(root.getContext(), run));
        subtitle.setVisibility(subtitle.getText().length() == 0 ? View.GONE : View.VISIBLE);
        root.findViewById(R.id.taskListClose).setOnClickListener(v -> onClose.run());
        root.findViewById(R.id.taskListOk).setOnClickListener(v -> {
            if (mRun.allTicked()) {
                CalendarTaskList.onDone(mContext, mRun);
                onDone.run();
            }
        });
        final ViewGroup rows = root.findViewById(R.id.taskListRows);
        rows.removeAllViews();
        for (int i = 0; i < run.tasks.size(); i++) {
            final int index = i;
            final MaterialCheckBox box = new MaterialCheckBox(root.getContext());
            box.setText(run.tasks.get(i));
            box.setTextSize(16);
            box.setMinHeight(Math.round(48 * root.getResources().getDisplayMetrics().density));
            box.setChecked(run.ticks[i]);
            strike(box, run.ticks[i]);
            box.setOnCheckedChangeListener((button, checked) -> {
                mRun.ticks[index] = checked;
                strike(box, checked);
                update();
                CalendarTaskList.onTicked(mContext, mRun);
            });
            rows.addView(box, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        update();
    }

    /** @return "event title · profile", leaving out what is empty */
    static String subtitle(Context context, TaskListRuns.Run run) {
        final boolean title = run.eventTitle != null && !run.eventTitle.isEmpty();
        final boolean profile = run.profileName != null && !run.profileName.isEmpty();
        if (title && profile) {
            return context.getString(R.string.task_list_subtitle, run.eventTitle, run.profileName);
        }
        return title ? run.eventTitle : profile ? run.profileName : "";
    }

    private static void strike(TextView view, boolean on) {
        view.setPaintFlags(on ? view.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG
            : view.getPaintFlags() & ~Paint.STRIKE_THRU_TEXT_FLAG);
        view.setAlpha(on ? 0.6f : 1f);
    }

    /** Count, bar and OK: OK only works when every task is ticked. */
    private void update() {
        final int done = mRun.tickedCount();
        final int all = mRun.tasks.size();
        ((TextView) mRoot.findViewById(R.id.taskListProgressText)).setText(done == all
            ? mContext.getString(R.string.task_list_all_done)
            : mContext.getString(R.string.task_list_progress, done, all));
        ((LinearProgressIndicator) mRoot.findViewById(R.id.taskListProgress))
            .setProgressCompat(all == 0 ? 0 : done * 100 / all, true);
        ((MaterialButton) mRoot.findViewById(R.id.taskListOk)).setEnabled(done == all);
    }
}
