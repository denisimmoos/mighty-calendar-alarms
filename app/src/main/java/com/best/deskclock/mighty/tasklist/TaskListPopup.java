// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import android.content.Context;
import android.content.Intent;
import android.graphics.Paint;
import android.text.method.LinkMovementMethod;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.core.widget.TextViewCompat;

import com.best.deskclock.R;
import com.best.deskclock.uicomponents.toast.CustomToast;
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
    private final Opener mOpener;
    /** A link in a task text was tapped: that tap must not also tick the task. */
    private boolean mLinkTapped;

    /** Opens a link or file in another app; the window steps aside for it, the ticks stay. */
    interface Opener {
        void open(Intent intent);
    }

    /**
     * @param onClose X: closes the window, the ticks stay
     * @param onDone  OK with every task ticked: closes the window
     * @param opener  opens a tapped link or linked file
     */
    TaskListPopup(View root, TaskListRuns.Run run, Runnable onClose, Runnable onDone, Opener opener) {
        mContext = root.getContext().getApplicationContext();
        mRoot = root;
        mRun = run;
        mOpener = opener;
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
            rows.addView(newRow(rows.getContext(), i), new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        update();
    }

    /**
     * One task: the box, the text (a tap on it ticks too, a tap on a link in it opens the link)
     * and, if a file is linked, the file name to open it.
     */
    private View newRow(Context context, int index) {
        final float density = context.getResources().getDisplayMetrics().density;
        final LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Math.round(48 * density));

        final MaterialCheckBox box = new MaterialCheckBox(context);
        box.setChecked(mRun.ticks[index]);
        box.setContentDescription(mRun.tasks.get(index));
        row.addView(box, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));

        final LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(0, Math.round(6 * density), 0, Math.round(6 * density));
        row.addView(column, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        final TextView text = new TextView(context);
        text.setTextSize(16);
        text.setTextColor(resolveColor(context, com.google.android.material.R.attr.colorOnSurface));
        text.setText(TaskListLinks.linkify(mRun.tasks.get(index), url -> {
            // The click of this same tap comes after; if it doesn't, the next tap still ticks.
            mLinkTapped = true;
            text.post(() -> mLinkTapped = false);
            openLink(text, url);
        }));
        text.setMovementMethod(LinkMovementMethod.getInstance());
        text.setOnClickListener(v -> {
            // The link span and this click both see a tap on a link: only the link counts.
            if (mLinkTapped) {
                mLinkTapped = false;
                return;
            }
            box.toggle();
        });
        column.addView(text);

        final TaskLists.TaskFile file = mRun.file(index);
        if (!file.isEmpty()) {
            final TextView fileView = new TextView(context);
            final String name = file.name().isEmpty() ? mContext.getString(R.string.task_list_file) : file.name();
            // The link always stays; a file that is gone says so, and a tap explains it.
            final boolean missing = !TaskListFiles.canOpen(mContext, file);
            fileView.setText(missing ? mContext.getString(R.string.task_list_file_missing_short, name) : name);
            fileView.setTextSize(14);
            fileView.setTextColor(resolveColor(context, missing
                ? androidx.appcompat.R.attr.colorError : androidx.appcompat.R.attr.colorPrimary));
            fileView.setCompoundDrawablesRelativeWithIntrinsicBounds(
                ContextCompat.getDrawable(context, R.drawable.ic_attach_file), null, null, null);
            TextViewCompat.setCompoundDrawableTintList(fileView, fileView.getTextColors());
            fileView.setCompoundDrawablePadding(Math.round(4 * density));
            fileView.setGravity(Gravity.CENTER_VERTICAL);
            fileView.setMinHeight(Math.round(40 * density));
            fileView.setContentDescription(mContext.getString(R.string.task_list_file_open) + ": " + file.name());
            fileView.setOnClickListener(v -> openFile(file));
            column.addView(fileView);
        }

        strike(text, mRun.ticks[index]);
        box.setOnCheckedChangeListener((button, checked) -> {
            mRun.ticks[index] = checked;
            strike(text, checked);
            update();
            CalendarTaskList.onTicked(mContext, mRun);
        });
        return row;
    }

    /** Web link: the browser; email address: the mail app; number: call it or open its contact. */
    private void openLink(View anchor, String url) {
        if (!TaskListLinks.isPhone(url)) {
            mOpener.open(TaskListLinks.linkIntent(url));
            return;
        }
        final PopupMenu menu = new PopupMenu(anchor.getContext(), anchor);
        menu.getMenu().add(0, 1, 0, mContext.getString(R.string.task_list_call, TaskListLinks.phoneNumber(url)));
        menu.getMenu().add(0, 2, 1, R.string.task_list_contact);
        menu.setOnMenuItemClickListener(item -> {
            mOpener.open(item.getItemId() == 1 ? TaskListLinks.callIntent(url) : TaskListLinks.contactIntent(url));
            return true;
        });
        menu.show();
    }

    private void openFile(TaskLists.TaskFile file) {
        if (!TaskListFiles.canOpen(mContext, file)) {
            CustomToast.showLong(mContext,
                mContext.getString(R.string.task_list_file_missing));
            return;
        }
        mOpener.open(TaskListFiles.openIntent(mContext, file));
    }

    private static int resolveColor(Context context, int attr) {
        final TypedValue value = new TypedValue();
        context.getTheme().resolveAttribute(attr, value, true);
        return value.resourceId != 0 ? ContextCompat.getColor(context, value.resourceId) : value.data;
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
