// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.settings;

import android.annotation.SuppressLint;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.PopupWindow;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.coordinatorlayout.widget.CoordinatorLayout;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceViewHolder;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.base.ForeignFileReader;
import com.best.deskclock.mighty.calendar.ProfileActionBubbles;
import com.best.deskclock.mighty.calendar.CalendarPauseSheet;
import com.best.deskclock.mighty.calendar.CalendarProfilePause;
import com.best.deskclock.mighty.tasklist.TaskListBringBack;
import com.best.deskclock.mighty.tasklist.TaskListCoupling;
import com.best.deskclock.mighty.tasklist.TaskListEditActivity;
import com.best.deskclock.mighty.tasklist.TaskListImport;
import com.best.deskclock.mighty.tasklist.TaskListFiles;
import com.best.deskclock.mighty.tasklist.TaskLists;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.uicomponents.MoveActions;
import com.best.deskclock.uicomponents.toast.CustomToast;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Settings > Task lists: the named lists a profile can show when its alarm rings. A tap edits a
 * list, a long press shows Clone on the left and Delete on the right, in the bubbles of the
 * Calendar tab's long press. "New task list" floats at the bottom of the screen like the
 * "Clean up profiles" bubble of Settings > Deleted profiles.
 */
public class TaskListsFragment extends ScreenFragment {

    private GlobalSwitchPreference mBringBackPref;
    /** Switches "Bring back" on again on screen when its "Off until" ends while the screen is open. */
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final Runnable mRefreshBringBack = this::refreshBringBack;

    private static final String KEY_LIST = "key_task_lists_list";

    /** Space between the bubble and the navigation bar, as for the History bubble. */
    private static final int BUBBLE_MARGIN_DP = 24;

    private static final String KEY_IMPORT = "key_task_lists_import";

    /** A list row's key: "task_list_" and its id. */
    private static final String ROW_KEY = "task_list_";

    /** Ids of the lists in the order shown; a drag changes it, the drop saves it. */
    private final List<Long> mOrder = new ArrayList<>();
    private ItemTouchHelper mTouchHelper;
    private MaterialButton mNewButton;
    private PopupWindow mBubbles;

    /** Picks the text file of "Click here to import". */
    private final ActivityResultLauncher<String[]> mImportLauncher =
        registerForActivityResult(new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri != null) {
                    readImport(uri);
                }
            });

    @Override
    protected String getFragmentTitle() {
        return getString(R.string.task_lists_title);
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        addPreferencesFromResource(R.xml.settings_task_lists);
        // Room at the end of the screen, so the New task list bubble never covers the last row.
        final Preference space = new Preference(requireContext());
        space.setLayoutResource(R.layout.settings_bubble_space);
        space.setSelectable(false);
        space.setPersistent(false);
        getPreferenceScreen().addPreference(space);
        mBringBackPref = findPreference(TaskListBringBack.KEY_ENABLED);
        if (mBringBackPref != null) {
            mBringBackPref.setOnPreferenceChangeListener((pref, value) -> {
                TaskListBringBack.setEnabled(requireContext(), (Boolean) value);
                refreshBringBack();
                return false;
            });
            mBringBackPref.setOnLongPress(() -> CalendarPauseSheet.showBringBack(requireContext(),
                getParentFragmentManager(), TaskListBringBack.getOffUntil(requireContext()), end -> {
                    TaskListBringBack.offUntil(requireContext(), end);
                    refreshBringBack();
                }));
        }
        final Preference signalPref = findPreference(TaskListBringBack.KEY_SIGNAL);
        if (signalPref != null) {
            signalPref.setOnPreferenceClickListener(p -> {
                pickSignal();
                return true;
            });
        }
        final Preference importPref = findPreference(KEY_IMPORT);
        if (importPref != null) {
            importPref.setOnPreferenceClickListener(p -> {
                try {
                    mImportLauncher.launch(new String[]{"text/plain"});
                } catch (ActivityNotFoundException e) {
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
        refreshBringBack();
        reload();
    }

    @Override
    public void onPause() {
        super.onPause();
        mHandler.removeCallbacks(mRefreshBringBack);
    }

    /** "Signal": a short beep and vibration (default), or one of them, when a list comes back. */
    private void pickSignal() {
        final Context context = requireContext();
        final int[] signals = {TaskListBringBack.SIGNAL_BOTH, TaskListBringBack.SIGNAL_BEEP,
            TaskListBringBack.SIGNAL_VIBRATE};
        final String[] names = new String[signals.length];
        int checked = 0;
        for (int i = 0; i < signals.length; i++) {
            names[i] = TaskListBringBack.describeSignal(context, signals[i]);
            if (signals[i] == TaskListBringBack.getSignal(context)) {
                checked = i;
            }
        }
        new MaterialAlertDialogBuilder(context)
            .setTitle(R.string.task_list_back_signal_title)
            .setSingleChoiceItems(names, checked, (dialog, which) -> {
                TaskListBringBack.setSignal(context, signals[which]);
                refreshBringBack();
                dialog.dismiss();
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    /**
     * "Bring back" (#114): the switch and its summary from what is saved; an ended "Off until"
     * shows as on. The times are greyed out while it is off.
     */
    @VisibleForTesting
    public void refreshBringBack() {
        final Context context = getContext();
        if (context == null || mBringBackPref == null) {
            return;
        }
        mHandler.removeCallbacks(mRefreshBringBack);
        final long now = System.currentTimeMillis();
        final boolean enabled = TaskListBringBack.isEnabled(context);
        final long end = TaskListBringBack.getOffUntil(context);
        final boolean paused = enabled && end > now;
        mBringBackPref.setChecked(enabled && !paused);
        if (paused) {
            mBringBackPref.setSummary(context.getString(R.string.task_list_back_paused_summary,
                CalendarProfilePause.formatEnd(context, end)));
            if (end - now < DateUtils.DAY_IN_MILLIS) {
                mHandler.postDelayed(mRefreshBringBack, Math.max(0, end - now) + 500);
            }
        } else {
            mBringBackPref.setSummary(enabled ? R.string.task_list_back_summary : R.string.task_list_back_off_summary);
        }
        final Preference signalPref = findPreference(TaskListBringBack.KEY_SIGNAL);
        if (signalPref != null) {
            signalPref.setSummary(TaskListBringBack.describeSignal(context, TaskListBringBack.getSignal(context)));
        }
        for (String key : new String[]{TaskListBringBack.KEY_EVERY, TaskListBringBack.KEY_STOP,
                TaskListBringBack.KEY_SIGNAL}) {
            final Preference pref = findPreference(key);
            if (pref != null) {
                pref.setEnabled(enabled);
            }
        }
    }

    @Override
    public RecyclerView onCreateRecyclerView(
            @NonNull LayoutInflater inflater, @NonNull ViewGroup parent, @Nullable Bundle savedInstanceState) {
        final RecyclerView view = super.onCreateRecyclerView(inflater, parent, savedInstanceState);
        mTouchHelper = new ItemTouchHelper(new DragCallback());
        mTouchHelper.attachToRecyclerView(view);
        return view;
    }

    /** @return the list id of a row (set when it is shown), or -1 if it is no list row */
    private static long listIdAt(RecyclerView.ViewHolder holder) {
        final Object id = holder.itemView.getTag(R.id.task_list_drag_handle);
        return id instanceof Long value ? value : -1;
    }

    /** Moves list rows among themselves while dragged by the handle; the order is saved on drop. */
    private final class DragCallback extends ItemTouchHelper.Callback {

        private boolean mMoved;

        @Override
        public int getMovementFlags(@NonNull RecyclerView view,
                                    @NonNull RecyclerView.ViewHolder holder) {
            return listIdAt(holder) < 0 ? 0 : makeMovementFlags(
                ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0);
        }

        @Override
        public boolean isLongPressDragEnabled() {
            return false;
        }

        @Override
        public boolean onMove(@NonNull RecyclerView view,
                              @NonNull RecyclerView.ViewHolder from,
                              @NonNull RecyclerView.ViewHolder to) {
            final long a = listIdAt(from);
            final long b = listIdAt(to);
            final int i = mOrder.indexOf(a);
            final int j = mOrder.indexOf(b);
            if (a < 0 || b < 0 || i < 0 || j < 0) {
                return false;
            }
            // Only the rows move while dragging; the drop saves the order and shows the lists again.
            mOrder.add(j, mOrder.remove(i));
            if (view.getAdapter() != null) {
                view.getAdapter().notifyItemMoved(from.getBindingAdapterPosition(), to.getBindingAdapterPosition());
            }
            mMoved = true;
            return true;
        }

        @Override
        public void onSwiped(@NonNull RecyclerView.ViewHolder holder, int direction) {
        }

        @Override
        public void clearView(@NonNull RecyclerView view,
                              @NonNull RecyclerView.ViewHolder holder) {
            super.clearView(view, holder);
            if (!mMoved) {
                return;
            }
            mMoved = false;
            saveOrder();
        }
    }

    /** Saves the order on screen and shows the lists again. */
    private void saveOrder() {
        final List<Long> order = new ArrayList<>(mOrder);
        final Context appContext = requireContext().getApplicationContext();
        AppExecutors.getDiskIO().execute(() -> {
            TaskLists.reorder(appContext, order);
            AppExecutors.getMainThread().post(() -> {
                if (isAdded()) {
                    reload();
                }
            });
        });
    }

    /** "Move up" (-1) or "Move down" (1) of a screen reader: moves the list and saves, as a drag does. */
    private void moveList(long listId, int by) {
        final int from = mOrder.indexOf(listId);
        final int to = from + by;
        if (from < 0 || to < 0 || to >= mOrder.size()) {
            return;
        }
        mOrder.add(to, mOrder.remove(from));
        saveOrder();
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
        mNewButton.setOnClickListener(v -> {
            if (TaskLists.isFull(context)) {
                showFull(context);
            } else {
                startActivity(TaskListEditActivity.createIntent(context, 0));
            }
        });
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
            // Back from an editor (or after a restore): copies no list links go, and links whose
            // copy is gone get their file again from where it was picked, if it can be read.
            TaskListFiles.deleteUnlinked(appContext, TaskLists.fileUris(lists));
            TaskListFiles.restoreMissing(appContext);
            final List<CalendarProfile> profiles = CalendarProfile.getProfiles(appContext.getContentResolver());
            // How many upcoming alarms each list with regex coupling pops up at.
            final long now = System.currentTimeMillis();
            final Map<Long, Integer> upcoming = new HashMap<>();
            List<TaskListCoupling.Upcoming> alarms = null;
            for (TaskLists.TaskList list : lists) {
                if (list.coupling().isOn(now)) {
                    if (alarms == null) {
                        alarms = TaskListCoupling.loadUpcoming(
                            appContext.getContentResolver(), now);
                    }
                    upcoming.put(list.id(), TaskListCoupling.countPopping(
                        alarms, list, lists, now));
                }
            }
            AppExecutors.getMainThread().post(() -> show(lists, profiles, upcoming));
        });
    }

    private void show(List<TaskLists.TaskList> lists, List<CalendarProfile> profiles,
                      Map<Long, Integer> upcoming) {
        if (!isAdded()) {
            return;
        }
        final PreferenceCategory category = findPreference(KEY_LIST);
        if (category == null) {
            return;
        }
        final Context context = requireContext();
        category.removeAll();
        mOrder.clear();
        if (lists.isEmpty()) {
            final Preference empty = newRow(context, -1, null, null);
            empty.setTitle(R.string.task_lists_empty_title);
            empty.setSummary(R.string.task_lists_empty);
            empty.setSelectable(false);
            category.addPreference(empty);
        }
        for (TaskLists.TaskList list : lists) {
            final List<String> users = usersOf(list, profiles);
            final Preference row = newRow(context, list.id(), anchor -> showBubbles(anchor, list, users),
                () -> startActivity(TaskListEditActivity.createIntent(context, list.id())));
            row.setKey(ROW_KEY + list.id());
            mOrder.add(list.id());
            if (lists.size() > 1) {
                // The order of the lists is the order of the profile's list picker.
                row.setWidgetLayoutResource(R.layout.settings_task_list_drag_handle);
            }
            row.setTitle(list.name());
            final Integer count = upcoming.get(list.id());
            row.setSummary(describe(context, list, users, count == null ? -1 : count));
            category.addPreference(row);
        }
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
        return describe(context, list, users, -1);
    }

    /**
     * @param upcoming how many upcoming alarms its regex coupling pops it up at, -1 without coupling
     * @return like {@link #describe(Context, TaskLists.TaskList, List)}, with "regex Flight|Trip · 3
     * upcoming" for a list with regex coupling (then "not used" is left out)
     */
    @VisibleForTesting
    static String describe(Context context, TaskLists.TaskList list, List<String> users, int upcoming) {
        final String tasks = context.getResources().getQuantityString(R.plurals.task_lists_task_count,
            list.tasks().size(), list.tasks().size());
        final String regex = upcoming < 0 ? null
            : context.getString(R.string.task_lists_row_regex, list.coupling().regex(), upcoming);
        if (users.isEmpty()) {
            return regex == null ? context.getString(R.string.task_lists_row_unused, tasks) : tasks + " · " + regex;
        }
        final String used = context.getString(R.string.task_lists_row_used, tasks, String.join(", ", users));
        return regex == null ? used : used + " · " + regex;
    }

    /** Clone on the left, Delete on the right, below the pressed list. */
    @VisibleForTesting
    void showBubbles(View anchor, TaskLists.TaskList list, List<String> users) {
        dismissBubbles();
        anchor.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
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
                if (copy == null) {
                    showFull(appContext);
                } else if (isAdded()) {
                    startActivity(TaskListEditActivity.createIntent(requireContext(), copy.id()));
                }
            });
        });
    }

    /** There are already {@link TaskLists#MAX_LISTS} lists: say so, nothing is made. */
    private static void showFull(Context context) {
        CustomToast.showLong(context, context.getString(R.string.task_lists_full, TaskLists.MAX_LISTS));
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
    @VisibleForTesting
    void readImport(Uri uri) {
        final Context appContext = requireContext().getApplicationContext();
        // The app that has the file may never answer (#128).
        ForeignFileReader.read(() -> TaskListImport.parse(TaskListFiles.displayName(appContext, uri),
            readText(appContext, uri), TaskLists.MAX_TASKS), read -> {
            if (isAdded()) {
                showImport(read);
            }
        });
    }

    private static String readText(Context context, Uri uri) throws IOException {
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            if (in == null) {
                throw new IOException("no stream");
            }
            return TaskListImport.read(in);
        }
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
        for (int i = 0; i < result.tasks().size(); i++) {
            preview.append("• ").append(result.tasks().get(i));
            if (!result.files().get(i).isEmpty()) {
                preview.append(' ').append(getString(R.string.task_lists_import_link_preview));
            }
            preview.append('\n');
        }
        // The regex comes along, its coupling stays off until switched on in the editor.
        preview.append('\n').append(getString(R.string.task_lists_import_regex_preview, result.coupling().regex()));
        final Context appContext = context.getApplicationContext();
        new MaterialAlertDialogBuilder(context)
            .setTitle(getResources().getQuantityString(R.plurals.task_lists_import_confirm,
                result.tasks().size(), name, result.tasks().size()))
            .setMessage(preview.toString().trim())
            .setPositiveButton(R.string.task_lists_import_button, (dialog, which) ->
                AppExecutors.getDiskIO().execute(() -> {
                    final TaskLists.TaskList saved =
                        TaskLists.save(appContext, new TaskLists.TaskList(0, name, result.tasks(), result.files(),
                            Map.of(), result.coupling()));
                    AppExecutors.getMainThread().post(() -> {
                        if (saved == null) {
                            showFull(appContext);
                        } else {
                            CustomToast.show(appContext, appContext.getString(R.string.task_lists_imported, name));
                        }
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
            case TOO_MANY -> context.getString(R.string.task_lists_import_too_many, result.line());
            case REGEX_NOT_LAST -> context.getString(R.string.task_lists_import_regex_not_last, result.line());
            case INVALID_REGEX -> context.getString(R.string.task_lists_import_invalid_regex, result.line());
            case LINK_WITHOUT_TASK -> context.getString(R.string.task_lists_import_link_without_task, result.line());
            case INVALID_LINK -> context.getString(R.string.task_lists_import_invalid_link, result.line());
        };
    }

    /** A settings row; {@code onPress} gets the card to show the bubbles at, {@code onTap} edits the list. */
    private Preference newRow(Context context, long listId, @Nullable Consumer<View> onPress,
                              @Nullable Runnable onTap) {
        final Preference row = new Preference(context) {
            // The drag handle only starts a drag; a tap on the row edits the list.
            @SuppressLint("ClickableViewAccessibility")
            @Override
            public void onBindViewHolder(@NonNull PreferenceViewHolder holder) {
                super.onBindViewHolder(holder);
                holder.itemView.setTag(R.id.task_list_drag_handle, listId >= 0 ? listId : null);
                MoveActions.bind(holder.itemView, mOrder.indexOf(listId), mOrder.size(), by -> moveList(listId, by));
                if (!PressableRow.bind(holder, onPress, onTap)) {
                    return;
                }
                final View handle = holder.itemView.findViewById(R.id.task_list_drag_handle);
                if (handle != null) {
                    handle.setOnTouchListener((v, event) -> {
                        if (event.getActionMasked() == MotionEvent.ACTION_DOWN && mTouchHelper != null) {
                            mTouchHelper.startDrag(holder);
                        }
                        return true;
                    });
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
