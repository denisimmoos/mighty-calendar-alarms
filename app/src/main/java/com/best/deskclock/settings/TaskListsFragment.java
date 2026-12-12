// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.settings;

import android.content.Context;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.PopupWindow;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.coordinatorlayout.widget.CoordinatorLayout;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceViewHolder;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.mighty.calendar.ProfileActionBubbles;
import com.best.deskclock.mighty.tasklist.TaskListEditActivity;
import com.best.deskclock.mighty.tasklist.TaskListImport;
import com.best.deskclock.mighty.tasklist.TaskLists;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.uicomponents.toast.CustomToast;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.List;

/**
 * Settings > Task lists: the named lists a profile can show when its alarm rings. A tap edits a
 * list, a long press shows Clone on the left and Delete on the right, in the bubbles of the
 * Calendar tab's long press. "New task list" floats at the bottom of the screen like the
 * "Clean up profiles" bubble of Settings > Deleted profiles.
 */
public class TaskListsFragment extends ScreenFragment {

    private static final String KEY_LIST = "key_task_lists_list";

    /** Space between the bubble and the navigation bar, as for the History bubble. */
    private static final int BUBBLE_MARGIN_DP = 24;

    private static final String KEY_IMPORT = "key_task_lists_import";

    private MaterialButton mNewButton;

    /** Picks the text file of "Import a text list". */
    private final androidx.activity.result.ActivityResultLauncher<String[]> mImportLauncher =
        registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri != null) {
                    readImport(uri);
                }
            });
    private PopupWindow mBubbles;

    @Override
    protected String getFragmentTitle() {
        return getString(R.string.task_lists_title);
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        addPreferencesFromResource(R.xml.settings_task_lists);
        final Preference importPref = findPreference(KEY_IMPORT);
        if (importPref != null) {
            importPref.setOnPreferenceClickListener(p -> {
                try {
                    mImportLauncher.launch(new String[]{"text/plain"});
                } catch (android.content.ActivityNotFoundException e) {
                    CustomToast.showLong(requireContext(), getString(R.string.task_lists_import_no_picker));
                }
                return true;
            });
        }
    }

    @Override
    public void onViewCreated(@NonNull View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        addNewBubble();
    }

    @Override
    public void onResume() {
        super.onResume();
        reload();
    }

    @Override
    public void onStop() {
        dismissBubbles();
        super.onStop();
    }

    @Override
    public void onDestroyView() {
        if (mNewButton != null && mNewButton.getParent() instanceof ViewGroup parent) {
            parent.removeView(mNewButton);
        }
        mNewButton = null;
        super.onDestroyView();
    }

    /** The bubble belongs to the screen, not to the list, so it stays put while the list scrolls. */
    private void addNewBubble() {
        final Context context = requireContext();
        mNewButton = (MaterialButton) LayoutInflater.from(context)
            .inflate(R.layout.settings_new_task_list_bubble, mActivityBinding.coordinatorLayout, false);
        final CoordinatorLayout.LayoutParams params = new CoordinatorLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, mNewButton.getLayoutParams().height);
        params.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        params.bottomMargin = dp(BUBBLE_MARGIN_DP);
        mActivityBinding.coordinatorLayout.addView(mNewButton, params);
        mNewButton.setOnClickListener(v -> startActivity(TaskListEditActivity.createIntent(context, 0)));
        // Clear of Android's navigation bar (buttons or gesture line), which the app draws behind.
        ViewCompat.setOnApplyWindowInsetsListener(mNewButton, (v, insets) -> {
            applyNavigationBarInset(insets);
            return insets;
        });
        mNewButton.post(() -> {
            final WindowInsetsCompat insets = mNewButton == null ? null : ViewCompat.getRootWindowInsets(mNewButton);
            if (insets != null) {
                applyNavigationBarInset(insets);
            }
        });
    }

    private void applyNavigationBarInset(WindowInsetsCompat insets) {
        if (mNewButton == null) {
            return;
        }
        final int bottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()
            | WindowInsetsCompat.Type.mandatorySystemGestures()).bottom;
        final ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) mNewButton.getLayoutParams();
        final int margin = dp(BUBBLE_MARGIN_DP) + bottom;
        if (params.bottomMargin != margin) {
            params.bottomMargin = margin;
            mNewButton.setLayoutParams(params);
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void reload() {
        final Context appContext = requireContext().getApplicationContext();
        AppExecutors.getDiskIO().execute(() -> {
            final List<TaskLists.TaskList> lists = TaskLists.getAll(appContext);
            final List<CalendarProfile> profiles = CalendarProfile.getProfiles(appContext.getContentResolver());
            AppExecutors.getMainThread().post(() -> show(lists, profiles));
        });
    }

    private void show(List<TaskLists.TaskList> lists, List<CalendarProfile> profiles) {
        if (!isAdded()) {
            return;
        }
        final PreferenceCategory category = findPreference(KEY_LIST);
        if (category == null) {
            return;
        }
        final Context context = requireContext();
        category.removeAll();
        if (lists.isEmpty()) {
            final Preference empty = newRow(context, null, null);
            empty.setTitle(R.string.task_lists_empty_title);
            empty.setSummary(R.string.task_lists_empty);
            empty.setSelectable(false);
            category.addPreference(empty);
        }
        for (TaskLists.TaskList list : lists) {
            final List<String> users = usersOf(list, profiles);
            final Preference row = newRow(context, anchor -> showBubbles(anchor, list, users),
                () -> startActivity(TaskListEditActivity.createIntent(context, list.id())));
            row.setTitle(list.name());
            row.setSummary(describe(context, list, users));
            category.addPreference(row);
        }
        // Room below the last list, so the New task list bubble never covers it.
        final Preference space = new Preference(context);
        space.setLayoutResource(R.layout.settings_bubble_space);
        space.setSelectable(false);
        space.setPersistent(false);
        category.addPreference(space);
    }

    /** @return the names of the profiles that show this list, deleted profiles left out */
    @VisibleForTesting
    static List<String> usersOf(TaskLists.TaskList list, List<CalendarProfile> profiles) {
        final List<String> names = new ArrayList<>();
        for (CalendarProfile profile : profiles) {
            if (profile.taskListId == list.id() && !profile.isDeleted()) {
                names.add(profile.name == null ? "" : profile.name);
            }
        }
        return names;
    }

    /** @return "5 tasks · used by Flights" or "5 tasks · not used" */
    @VisibleForTesting
    static String describe(Context context, TaskLists.TaskList list, List<String> users) {
        final String tasks = context.getResources().getQuantityString(R.plurals.task_lists_task_count,
            list.tasks().size(), list.tasks().size());
        return users.isEmpty()
            ? context.getString(R.string.task_lists_row_unused, tasks)
            : context.getString(R.string.task_lists_row_used, tasks, String.join(", ", users));
    }

    /** Clone on the left, Delete on the right, below the pressed list. */
    @VisibleForTesting
    void showBubbles(View anchor, TaskLists.TaskList list, List<String> users) {
        dismissBubbles();
        anchor.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        mBubbles = ProfileActionBubbles.show(anchor,
            R.string.task_lists_clone, R.drawable.ic_content_copy, () -> cloneList(list),
            R.string.task_lists_delete, R.drawable.ic_delete, () -> confirmDelete(list, users));
    }

    @Nullable
    @VisibleForTesting
    public PopupWindow getBubbles() {
        return mBubbles;
    }

    private void dismissBubbles() {
        if (mBubbles != null) {
            mBubbles.dismiss();
            mBubbles = null;
        }
    }

    private void cloneList(TaskLists.TaskList list) {
        final Context appContext = requireContext().getApplicationContext();
        AppExecutors.getDiskIO().execute(() -> {
            final TaskLists.TaskList copy = TaskLists.copy(appContext, list,
                appContext.getString(R.string.task_lists_copy_name, list.name()));
            AppExecutors.getMainThread().post(() -> {
                if (isAdded()) {
                    startActivity(TaskListEditActivity.createIntent(requireContext(), copy.id()));
                }
            });
        });
    }

    private void confirmDelete(TaskLists.TaskList list, List<String> users) {
        final Context appContext = requireContext().getApplicationContext();
        final String message = users.isEmpty()
            ? getString(R.string.task_lists_delete_confirm, list.name())
            : getString(R.string.task_lists_delete_confirm_used, list.name(), String.join(", ", users));
        new MaterialAlertDialogBuilder(requireContext())
            .setMessage(message)
            .setPositiveButton(R.string.task_lists_delete, (dialog, which) ->
                AppExecutors.getDiskIO().execute(() -> {
                    TaskLists.delete(appContext, list.id());
                    AppExecutors.getMainThread().post(() -> {
                        CustomToast.show(appContext, appContext.getString(R.string.task_lists_deleted));
                        if (isAdded()) {
                            reload();
                        }
                    });
                }))
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    /** Reads the picked file off the main thread, then checks it: see {@link TaskListImport}. */
    private void readImport(android.net.Uri uri) {
        final Context appContext = requireContext().getApplicationContext();
        AppExecutors.getDiskIO().execute(() -> {
            TaskListImport.Result result;
            try {
                result = TaskListImport.parse(displayName(appContext, uri), readText(appContext, uri));
            } catch (java.io.IOException | SecurityException e) {
                result = null;
            }
            final TaskListImport.Result read = result;
            AppExecutors.getMainThread().post(() -> {
                if (isAdded()) {
                    showImport(read);
                }
            });
        });
    }

    private static String readText(Context context, android.net.Uri uri) throws java.io.IOException {
        try (java.io.InputStream in = context.getContentResolver().openInputStream(uri)) {
            if (in == null) {
                throw new java.io.IOException("no stream");
            }
            final byte[] bytes = in.readNBytes(TaskListImport.MAX_BYTES + 1);
            if (bytes.length > TaskListImport.MAX_BYTES) {
                throw new java.io.IOException("too big");
            }
            return new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
        }
    }

    @Nullable
    private static String displayName(Context context, android.net.Uri uri) {
        try (android.database.Cursor c = context.getContentResolver().query(uri,
                new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                return c.getString(0);
            }
        } catch (RuntimeException e) {
            // No name: the list is named "Imported list".
        }
        return uri.getLastPathSegment();
    }

    /** The check's result: what is wrong, or the list to import with Import / Cancel. */
    @VisibleForTesting
    void showImport(@Nullable TaskListImport.Result result) {
        final Context context = requireContext();
        if (result == null || !result.ok()) {
            new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.task_lists_import_invalid_title)
                .setMessage(importProblem(context, result) + "\n\n" + getString(R.string.task_lists_import_format))
                .setPositiveButton(android.R.string.ok, null)
                .show();
            return;
        }
        final String name = result.name() == null || result.name().isEmpty()
            ? getString(R.string.task_lists_import_default_name) : result.name();
        final StringBuilder preview = new StringBuilder();
        for (String task : result.tasks()) {
            preview.append("• ").append(task).append('\n');
        }
        final Context appContext = context.getApplicationContext();
        new MaterialAlertDialogBuilder(context)
            .setTitle(getResources().getQuantityString(R.plurals.task_lists_import_confirm,
                result.tasks().size(), name, result.tasks().size()))
            .setMessage(preview.toString().trim())
            .setPositiveButton(R.string.task_lists_import_button, (dialog, which) ->
                AppExecutors.getDiskIO().execute(() -> {
                    TaskLists.save(appContext, new TaskLists.TaskList(0, name, result.tasks()));
                    AppExecutors.getMainThread().post(() -> {
                        CustomToast.show(appContext, appContext.getString(R.string.task_lists_imported, name));
                        if (isAdded()) {
                            reload();
                        }
                    });
                }))
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    /** @return why the file can't be imported */
    @VisibleForTesting
    static String importProblem(Context context, @Nullable TaskListImport.Result result) {
        if (result == null || result.problem() == null) {
            return context.getString(R.string.task_lists_import_unreadable);
        }
        return switch (result.problem()) {
            case NOT_A_TASK -> context.getString(R.string.task_lists_import_not_a_task, result.line());
            case EMPTY_TASK -> context.getString(R.string.task_lists_import_empty_task, result.line());
            case NO_TASKS -> context.getString(R.string.task_lists_import_no_tasks);
            case TOO_MANY -> context.getString(R.string.task_lists_import_too_many, TaskLists.MAX_TASKS);
        };
    }

    /** A settings row; {@code onPress} gets the card to show the bubbles at, {@code onTap} edits the list. */
    private static Preference newRow(Context context, @Nullable java.util.function.Consumer<View> onPress,
                                     @Nullable Runnable onTap) {
        final Preference row = new Preference(context) {
            @Override
            public void onBindViewHolder(@NonNull PreferenceViewHolder holder) {
                super.onBindViewHolder(holder);
                if (onPress == null) {
                    holder.itemView.setOnLongClickListener(null);
                    holder.itemView.setLongClickable(false);
                    return;
                }
                final View card = holder.itemView.findViewById(R.id.pref_card_view);
                final View anchor = card == null ? holder.itemView : card;
                holder.itemView.setOnLongClickListener(v -> {
                    onPress.accept(anchor);
                    return true;
                });
                if (onTap != null) {
                    holder.itemView.setOnClickListener(v -> onTap.run());
                }
            }
        };
        row.setLayoutResource(R.layout.settings_preference_layout);
        row.setIconSpaceReserved(false);
        row.setSingleLineTitle(false);
        row.setPersistent(false);
        return row;
    }
}
