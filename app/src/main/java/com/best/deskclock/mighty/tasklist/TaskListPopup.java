// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.method.LinkMovementMethod;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.widget.TooltipCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.TextViewCompat;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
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
    /** Shows each linked file's state again. */
    private final java.util.List<Runnable> mFileViews = new java.util.ArrayList<>();
    /** A link in a task text was tapped: that tap must not also tick the task. */
    private boolean mLinkTapped;

    /** Colors of the round buttons below a task with a number or an email address. */
    private static final int CALL_COLOR = 0xFFE53935;
    private static final int SMS_COLOR = 0xFF1E88E5;
    private static final int WHATSAPP_COLOR = 0xFF25A244;
    private static final int CONTACT_COLOR = 0xFF757575;
    private static final int MAIL_COLOR = 0xFFF57C00;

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
        root.findViewById(R.id.taskListClose).setOnClickListener(v -> {
            // Only X brings an unfinished list back later (#114), not Back or a link.
            if (!mRun.done && !mRun.test) {
                TaskListBringBack.onClosedWithX(mContext, mRun.alarmId);
            }
            onClose.run();
        });
        final TextView backLine = root.findViewById(R.id.taskListBackLine);
        final String back = TaskListBringBack.describe(mContext, run);
        backLine.setText(back);
        backLine.setVisibility(back == null ? View.GONE : View.VISIBLE);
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
        keepClearOfSystemBars(root.findViewById(R.id.taskListScrim));
        if (!mFileViews.isEmpty()) {
            // Back from picking a file again: the link shows its file.
            root.getViewTreeObserver().addOnWindowFocusChangeListener(focused -> {
                if (focused) {
                    refreshFiles();
                }
            });
            // A copy that is gone comes back from where it was picked, where that still works.
            AppExecutors.getDiskIO().execute(() -> {
                if (TaskListFiles.restoreMissing(mContext) > 0) {
                    AppExecutors.getMainThread().post(this::refreshFiles);
                }
            });
        }
    }

    /**
     * Android 15 and newer draw every window edge to edge, and a window over other apps always
     * covers the whole screen: the card keeps its margin from the status bar, the navigation bar
     * and a camera cutout, so X and OK can always be reached.
     */
    private static void keepClearOfSystemBars(View scrim) {
        final int margin = scrim.getPaddingTop();
        ViewCompat.setOnApplyWindowInsetsListener(scrim, (view, insets) -> {
            final Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(margin + bars.left, margin + bars.top, margin + bars.right, margin + bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
        ViewCompat.requestApplyInsets(scrim);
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
            openLink(url);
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
        final View actions = newActions(context, mRun.tasks.get(index));
        if (actions != null) {
            column.addView(actions);
        }

        final TaskLists.TaskFile file = mRun.file(index);
        if (TaskListApps.isApp(file)) {
            column.addView(newAppButton(context, file, density));
        } else if (!file.isEmpty()) {
            final TextView fileView = new TextView(context);
            final String name = file.name().isEmpty() ? mContext.getString(R.string.task_list_file) : file.name();
            // The link always stays; a file that is gone says so, and a tap explains it.
            fileView.setTextSize(14);
            fileView.setCompoundDrawablesRelativeWithIntrinsicBounds(
                ContextCompat.getDrawable(context, R.drawable.ic_attach_file), null, null, null);
            showFileState(fileView, file, name);
            mFileViews.add(() -> showFileState(fileView, file, name));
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

    /**
     * Web link: the browser; email address: the mail app; number: the dialer. The bubbles below
     * the task offer the rest (SMS, WhatsApp, the contact).
     */
    private void openLink(String url) {
        mOpener.open(TaskListLinks.isPhone(url) ? TaskListLinks.callIntent(url) : TaskListLinks.linkIntent(url));
    }

    /**
     * Round buttons below a task with a phone number or an email address: call (red), SMS
     * (blue), WhatsApp (green, only when installed), email (orange) and last edit contact
     * (pencil); for the first number and the first address of the task. The mail bubble is always
     * there and writes a new email. The others show only when an app opens them. Nothing is called
     * or sent by itself.
     */
    @Nullable
    private View newActions(Context context, String task) {
        final String phone = TaskListLinks.firstLink(task, "tel:");
        final String mail = TaskListLinks.firstLink(task, "mailto:");
        if (phone == null && mail == null) {
            return null;
        }
        final LinearLayout actions = new LinearLayout(context);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        if (phone != null) {
            final String number = TaskListLinks.phoneNumber(phone);
            addBubble(actions, R.drawable.ic_call, CALL_COLOR,
                mContext.getString(R.string.task_list_call, number), TaskListLinks.callIntent(phone));
            addBubble(actions, R.drawable.ic_sms, SMS_COLOR,
                mContext.getString(R.string.task_list_sms), TaskListLinks.smsIntent(phone));
            final Intent whatsApp = TaskListLinks.whatsAppIntent(mContext, phone);
            if (whatsApp != null) {
                // Only there when WhatsApp is installed: that app opens it.
                addBubble(actions, R.drawable.ic_chat, WHATSAPP_COLOR,
                    mContext.getString(R.string.task_list_whatsapp), whatsApp, true);
            }
        }
        final String contact = phone == null ? null : mRun.contact(TaskListLinks.phoneNumber(phone));
        // Always there: writes a new email, to the address of the task if it has one.
        final View mailBubble = addBubble(actions, R.drawable.ic_mail, MAIL_COLOR,
            mContext.getString(R.string.task_list_mail), TaskListLinks.linkIntent(mail != null ? mail : "mailto:"), true);
        if (mail == null && contact != null && TaskListContacts.hasPermission(mContext)) {
            // A contact picked before its email was added to the task: its address from the contacts.
            mailBubble.setOnClickListener(v -> composeTo(contact));
        }
        if (phone != null) {
            addBubble(actions, R.drawable.ic_edit, CONTACT_COLOR, mContext.getString(R.string.task_list_contact),
                TaskListLinks.editContactIntent(contact, phone));
        }
        return actions;
    }

    /** Opens a new email to the contact's address, read off the main thread; none if it has none. */
    private void composeTo(String contact) {
        final Context appContext = mContext.getApplicationContext();
        AppExecutors.getDiskIO().execute(() -> {
            final String email = TaskListContacts.email(appContext, Uri.parse(contact));
            AppExecutors.getMainThread().post(() ->
                mOpener.open(TaskListLinks.linkIntent("mailto:" + (email == null ? "" : email))));
        });
    }

    private void addBubble(LinearLayout actions, int icon, int color, String label, Intent intent) {
        addBubble(actions, icon, color, label, intent, false);
    }

    /**
     * Adds the bubble only when an installed app opens the intent, or {@code always}: then a tap
     * without such an app says so.
     *
     * @return the bubble, or {@code null} if it is not added
     */
    @Nullable
    private View addBubble(LinearLayout actions, int icon, int color, String label, Intent intent,
            boolean always) {
        final Context context = actions.getContext();
        if (!always && !TaskListLinks.canOpen(context, intent)) {
            return null;
        }
        final float density = context.getResources().getDisplayMetrics().density;
        final int size = Math.round(36 * density);
        final ImageButton bubble = new ImageButton(context);
        final GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(color);
        bubble.setBackground(circle);
        bubble.setImageResource(icon);
        bubble.setImageTintList(ColorStateList.valueOf(Color.WHITE));
        bubble.setScaleType(ImageView.ScaleType.CENTER);
        final int pad = Math.round(7 * density);
        bubble.setPadding(pad, pad, pad, pad);
        bubble.setContentDescription(label);
        TooltipCompat.setTooltipText(bubble, label);
        bubble.setOnClickListener(v -> mOpener.open(intent));
        final LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(size, size);
        params.setMarginEnd(Math.round(8 * density));
        params.topMargin = Math.round(6 * density);
        actions.addView(bubble, params);
        return bubble;
    }

    /**
     * The linked app: a button with its icon, "Open News", that starts it only when tapped. On a
     * phone without the app a red "News · app not installed".
     */
    private View newAppButton(Context context, TaskLists.TaskFile file, float density) {
        final Intent launch = TaskListApps.launchIntent(mContext, file);
        final com.google.android.material.button.MaterialButton button =
            new com.google.android.material.button.MaterialButton(context, null,
                com.google.android.material.R.attr.materialButtonTonalStyle);
        final String name = file.name().isEmpty() ? TaskListApps.packageOf(file) : file.name();
        if (launch == null) {
            final TextView missing = new TextView(context);
            missing.setText(TaskListApps.missingText(mContext, file, name));
            missing.setTextSize(14);
            missing.setTextColor(resolveColor(context, androidx.appcompat.R.attr.colorError));
            missing.setMinHeight(Math.round(32 * density));
            missing.setGravity(Gravity.CENTER_VERTICAL);
            return missing;
        }
        button.setText(mContext.getString(R.string.task_list_app_open, name));
        button.setAllCaps(false);
        final android.graphics.drawable.Drawable icon = TaskListApps.icon(mContext, file);
        if (icon != null) {
            button.setIcon(icon);
            button.setIconTint(null);
        } else {
            button.setIconResource(R.drawable.ic_apps);
        }
        button.setIconSize(Math.round(22 * density));
        button.setCornerRadius(Math.round(20 * density));
        button.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        button.setOnClickListener(v -> {
            final Intent again = TaskListApps.launchIntent(mContext, file);
            if (again == null) {
                CustomToast.show(mContext, TaskListApps.missingText(mContext, file, name));
            } else {
                mOpener.open(again);
            }
        });
        return button;
    }

    /** The file's name in the theme's color, or in red with "file missing" when its copy is gone. */
    private void showFileState(TextView fileView, TaskLists.TaskFile file, String name) {
        final boolean missing = !TaskListFiles.canOpen(mContext, file);
        fileView.setText(missing ? mContext.getString(R.string.task_list_file_missing_short, name) : name);
        fileView.setTextColor(resolveColor(fileView.getContext(), missing
            ? androidx.appcompat.R.attr.colorError : androidx.appcompat.R.attr.colorPrimary));
        TextViewCompat.setCompoundDrawableTintList(fileView, fileView.getTextColors());
    }

    /** Shows again which linked files are there, for example back from picking one again. */
    private void refreshFiles() {
        for (Runnable refresh : mFileViews) {
            refresh.run();
        }
    }

    private void openFile(TaskLists.TaskFile file) {
        if (!TaskListFiles.canOpen(mContext, file)) {
            // The link stays: one tap picks the file again, the picker opens where it was.
            if (TaskListFiles.fileOf(mContext, file) != null) {
                mOpener.open(TaskFileRepickActivity.createIntent(mContext, file));
            } else {
                CustomToast.showLong(mContext, mContext.getString(R.string.task_list_file_missing));
            }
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
