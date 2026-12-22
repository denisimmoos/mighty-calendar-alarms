// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import android.annotation.SuppressLint;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.PopupMenu;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.databinding.TaskListEditActivityBinding;
import com.best.deskclock.databinding.TaskListEditRowBinding;
import com.best.deskclock.uicomponents.CollapsingToolbarBaseActivity;
import com.best.deskclock.uicomponents.MoveActions;
import com.best.deskclock.uicomponents.toast.CustomToast;
import com.google.android.material.color.MaterialColors;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Edits one task list of Settings > Task lists: its name and tasks. Only the drag handle moves a
 * task, as in the Calendar tab; the clip links a file on this phone to a task; X removes it.
 * Save keeps the list; Back leaves it as it was.
 */
public final class TaskListEditActivity extends CollapsingToolbarBaseActivity {

    private static final String EXTRA_LIST_ID = "list_id";
    private static final String STATE_TASKS = "state_tasks";
    private static final String STATE_EXPORT = "state_export";
    private static final String STATE_FILE_URIS = "state_file_uris";
    private static final String STATE_FILE_NAMES = "state_file_names";
    private static final String STATE_PICKING = "state_picking";
    private static final String STATE_PICKED = "state_picked";
    private static final String STATE_CONTACT_KEYS = "state_contact_keys";
    private static final String STATE_CONTACT_LINKS = "state_contact_links";

    private TaskListEditActivityBinding mBinding;
    private long mListId;
    private final List<String> mTasks = new ArrayList<>();
    /** One per task, {@link TaskLists.TaskFile#NONE} where no file is linked. */
    private final List<TaskLists.TaskFile> mFiles = new ArrayList<>();
    /** The task whose file is being picked, or -1. */
    private int mPicking = -1;
    private ActivityResultLauncher<String[]> mPickFile;
    /** The file picker; for a task that had a file it opens where that file was picked. */
    private final TaskFileRepickActivity.PickAt mPickAt = new TaskFileRepickActivity.PickAt(null);
    private ActivityResultLauncher<Intent> mPickContact;
    private ActivityResultLauncher<String> mContactsPermission;
    private ActivityResultLauncher<String> mExport;
    private ActivityResultLauncher<Intent> mPickShortcut;
    /** The text being exported, while the file picker is open. */
    private String mExportText;
    /** Files picked here: if the list isn't saved, their access goes back. */
    private final Set<String> mPicked = new HashSet<>();
    /** Contacts picked with Add contact, see {@link TaskLists.TaskList#contacts()}. */
    private final Map<String, String> mContacts = new TreeMap<>();
    private boolean mSaved;
    /** Whether the list was read; before, there is nothing to keep when the screen is rebuilt. */
    private boolean mLoaded;
    private TaskAdapter mAdapter;
    private ItemTouchHelper mTouchHelper;
    /** Index of a task just added, to give it the keyboard once it is shown. */
    private int mFocusIndex = -1;
    private TaskListCouplingEditor mCoupling;
    private TaskListBringBackEditor mBringBack;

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
        mPickFile = registerForActivityResult(mPickAt, this::onFilePicked);
        mPickContact = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),
            result -> onContactPicked(result.getData() == null ? null : result.getData().getData()));
        // Allowed or not, the picker opens next: without the permission the task has no email.
        mContactsPermission = registerForActivityResult(new ActivityResultContracts.RequestPermission(),
            granted -> launchContactPicker());
        mPickShortcut = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),
            result -> onShortcutPicked(result.getResultCode() == RESULT_OK ? result.getData() : null));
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
                move(a, b);
                return true;
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder holder, int direction) {
            }
        });
        mTouchHelper.attachToRecyclerView(mBinding.taskListTasks);
        mBinding.taskListAdd.setOnClickListener(v -> addTask(""));
        mBinding.taskListAddContact.setOnClickListener(v -> pickContact());
        mBinding.taskListAddApp.setOnClickListener(v -> pickApp());
        mBinding.taskListSave.setOnClickListener(v -> save());
        mBinding.taskListTest.setOnClickListener(v -> test());
        mExport = registerForActivityResult(new ActivityResultContracts.CreateDocument("text/plain"), this::onExport);
        mBinding.taskListExport.setOnClickListener(v -> export());
        mCoupling = new TaskListCouplingEditor(this, mBinding,
            () -> TaskLists.clean(mListId, currentName(), mTasks, mFiles, mContacts));
        mBringBack = new TaskListBringBackEditor(this, mBinding);

        if (savedInstanceState != null && savedInstanceState.containsKey(STATE_TASKS)) {
            mLoaded = true;
            mTasks.addAll(savedInstanceState.getStringArrayList(STATE_TASKS));
            final ArrayList<String> uris = savedInstanceState.getStringArrayList(STATE_FILE_URIS);
            final ArrayList<String> names = savedInstanceState.getStringArrayList(STATE_FILE_NAMES);
            for (int i = 0; i < mTasks.size(); i++) {
                mFiles.add(uris == null || names == null || i >= uris.size() || i >= names.size()
                    ? TaskLists.TaskFile.NONE : new TaskLists.TaskFile(uris.get(i), names.get(i)));
            }
            mPicking = savedInstanceState.getInt(STATE_PICKING, -1);
            final ArrayList<String> picked = savedInstanceState.getStringArrayList(STATE_PICKED);
            if (picked != null) {
                mPicked.addAll(picked);
            }
            final ArrayList<String> keys = savedInstanceState.getStringArrayList(STATE_CONTACT_KEYS);
            final ArrayList<String> links = savedInstanceState.getStringArrayList(STATE_CONTACT_LINKS);
            for (int i = 0; keys != null && links != null && i < keys.size() && i < links.size(); i++) {
                mContacts.put(keys.get(i), links.get(i));
            }
            mAdapter.notifyItemRangeInserted(0, mTasks.size());
            mCoupling.restoreState(savedInstanceState);
            mBringBack.restoreState(savedInstanceState);
            mExportText = savedInstanceState.getString(STATE_EXPORT);
            return;
        }
        final Context appContext = getApplicationContext();
        AppExecutors.getDiskIO().execute(() -> {
            final TaskLists.TaskList list = TaskLists.get(appContext, mListId);
            AppExecutors.getMainThread().post(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                mLoaded = true;
                if (list != null) {
                    mBinding.taskListNameInput.setText(list.name());
                    mTasks.addAll(list.tasks());
                    mFiles.addAll(list.files());
                    mContacts.putAll(list.contacts());
                } else {
                    mListId = 0;
                    mTasks.add("");
                    mFiles.add(TaskLists.TaskFile.NONE);
                }
                mCoupling.bind(list == null ? TaskLists.Coupling.OFF : list.coupling(), System.currentTimeMillis());
                mBringBack.bind(list == null ? TaskLists.BringBack.DEFAULT : list.bringBack());
                mAdapter.notifyItemRangeInserted(0, mTasks.size());
            });
        });
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (!mLoaded) {
            return;
        }
        outState.putStringArrayList(STATE_TASKS, new ArrayList<>(mTasks));
        final ArrayList<String> uris = new ArrayList<>();
        final ArrayList<String> names = new ArrayList<>();
        for (TaskLists.TaskFile file : mFiles) {
            uris.add(file.uri());
            names.add(file.name());
        }
        outState.putStringArrayList(STATE_FILE_URIS, uris);
        outState.putStringArrayList(STATE_FILE_NAMES, names);
        outState.putInt(STATE_PICKING, mPicking);
        outState.putStringArrayList(STATE_PICKED, new ArrayList<>(mPicked));
        outState.putStringArrayList(STATE_CONTACT_KEYS, new ArrayList<>(mContacts.keySet()));
        outState.putStringArrayList(STATE_CONTACT_LINKS, new ArrayList<>(mContacts.values()));
        mCoupling.saveState(outState);
        mBringBack.saveState(outState);
        outState.putString(STATE_EXPORT, mExportText);
    }

    /** Moves a task with its file to another place; the tasks between shift by one. */
    private void move(int from, int to) {
        mTasks.add(to, mTasks.remove(from));
        mFiles.add(to, mFiles.remove(from));
        mAdapter.notifyItemMoved(from, to);
        bindMoveActions();
    }

    /** After a change of the list: the first task can't move up, the last can't move down. */
    private void bindMoveActions() {
        final RecyclerView list = mBinding.taskListTasks;
        for (int i = 0; i < list.getChildCount(); i++) {
            ((TaskHolder) list.getChildViewHolder(list.getChildAt(i))).bindMoveActions();
        }
    }

    /** Adds a task at the end, empty or with a text, and puts the cursor in it. */
    private void addTask(String text) {
        addTask(text, TaskLists.TaskFile.NONE);
    }

    /** Adds a task with a linked file or app. */
    private void addTask(String text, TaskLists.TaskFile file) {
        if (mTasks.size() >= TaskLists.MAX_TASKS) {
            CustomToast.showLong(this, getString(R.string.task_list_too_many, TaskLists.MAX_TASKS));
            return;
        }
        mTasks.add(text);
        mFiles.add(file);
        mFocusIndex = mTasks.size() - 1;
        mAdapter.notifyItemInserted(mFocusIndex);
        bindMoveActions();
    }

    /**
     * Opens Android's contact picker for a phone number. The first time, it asks for the optional
     * contacts permission, which adds the contact's email address to the task.
     */
    private void pickContact() {
        if (mTasks.size() >= TaskLists.MAX_TASKS) {
            CustomToast.showLong(this, getString(R.string.task_list_too_many, TaskLists.MAX_TASKS));
            return;
        }
        if (TaskListContacts.askForPermission(this)) {
            mContactsPermission.launch(android.Manifest.permission.READ_CONTACTS);
            return;
        }
        launchContactPicker();
    }

    /** Only the picked number is handed over; the app reads nothing else without the permission. */
    private void launchContactPicker() {
        try {
            mPickContact.launch(TaskListContacts.createPickIntent());
        } catch (ActivityNotFoundException e) {
            CustomToast.show(this, getString(R.string.task_list_no_app));
        }
    }

    /**
     * The picked contact becomes a task: "Name: number", which the pop-up lets you call. The
     * contact is kept with the list, so the pop-up's edit button opens it.
     */
    private void onContactPicked(Uri uri) {
        if (uri == null) {
            return;
        }
        final Context appContext = getApplicationContext();
        AppExecutors.getDiskIO().execute(() -> {
            final TaskListContacts.Picked picked = TaskListContacts.read(appContext, uri);
            AppExecutors.getMainThread().post(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (picked == null) {
                    CustomToast.show(this, getString(R.string.task_list_contact_unreadable));
                    return;
                }
                if (picked.contact() != null && mTasks.size() < TaskLists.MAX_TASKS) {
                    mContacts.put(TaskLists.numberKey(picked.number()), picked.contact());
                }
                addTask(picked.text());
            });
        });
    }

    private void save() {
        final String name = currentName();
        if (name.isEmpty()) {
            CustomToast.showLong(this, getString(R.string.task_list_error_no_name));
            mBinding.taskListNameInput.requestFocus();
            return;
        }
        final TaskLists.TaskList list = TaskLists.clean(mListId, name, mTasks, mFiles, mContacts,
            mCoupling.coupling(), mBringBack.bringBack());
        if (list.tasks().isEmpty()) {
            CustomToast.showLong(this, getString(R.string.task_list_error_no_task));
            return;
        }
        final int couplingError = mCoupling.error();
        if (couplingError != 0) {
            CustomToast.showLong(this, getString(couplingError));
            mBinding.taskListCouplingRegex.requestFocus();
            return;
        }
        final Context appContext = getApplicationContext();
        mSaved = true;
        AppExecutors.getDiskIO().execute(() -> {
            final TaskLists.TaskList saved = TaskLists.save(appContext, list);
            AppExecutors.getMainThread().post(() -> CustomToast.showLong(appContext, saved != null
                ? appContext.getString(R.string.task_list_saved)
                : appContext.getString(R.string.task_lists_full, TaskLists.MAX_LISTS)));
        });
        finish();
    }

    @Override
    protected void onDestroy() {
        if (mCoupling != null) {
            mCoupling.onDestroy();
        }
        if (isFinishing() && !mSaved && !mPicked.isEmpty()) {
            final Context appContext = getApplicationContext();
            final Set<String> picked = new HashSet<>(mPicked);
            AppExecutors.getDiskIO().execute(() -> TaskLists.dropUnlinked(appContext, picked));
        }
        super.onDestroy();
    }

    /** Test task list: the pop-up with the tasks as they are here, saved or not. */
    private void test() {
        final TaskLists.TaskList list = TaskLists.clean(mListId, currentName(), mTasks, mFiles, mContacts);
        if (list.tasks().isEmpty()) {
            CustomToast.showLong(this, getString(R.string.task_list_error_no_task));
            return;
        }
        CalendarTaskList.showTest(this, list.name().isEmpty()
            ? new TaskLists.TaskList(list.id(), getString(R.string.task_list_new_title), list.tasks(), list.files(),
                list.contacts())
            : list);
    }

    /**
     * Export as .txt: the list as it is here (name, tasks, last line its regex), into a file the
     * user picks. Import in Settings › Task lists reads it back; linked files and contacts stay here.
     */
    private void export() {
        final TaskLists.TaskList list = TaskLists.clean(mListId, currentName(), mTasks, mFiles, mContacts,
            mCoupling.coupling());
        if (list.tasks().isEmpty()) {
            CustomToast.showLong(this, getString(R.string.task_list_error_no_task));
            return;
        }
        final TaskLists.TaskList named = list.name().isEmpty() ? new TaskLists.TaskList(list.id(),
            getString(R.string.task_list_new_title), list.tasks(), list.files(), list.contacts(), list.coupling())
            : list;
        mExportText = TaskListImport.toText(named);
        try {
            mExport.launch(TaskListImport.fileName(named));
        } catch (ActivityNotFoundException e) {
            mExportText = null;
            CustomToast.show(this, getString(R.string.task_list_no_app));
        }
    }

    private void onExport(Uri uri) {
        final String text = mExportText;
        mExportText = null;
        if (uri == null || text == null) {
            return;
        }
        final Context appContext = getApplicationContext();
        AppExecutors.getDiskIO().execute(() -> {
            boolean ok;
            try (java.io.OutputStream out = appContext.getContentResolver().openOutputStream(uri, "wt")) {
                if (out == null) {
                    throw new java.io.IOException("no stream");
                }
                out.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                ok = true;
            } catch (java.io.IOException | SecurityException | IllegalArgumentException e) {
                ok = false;
            }
            final boolean written = ok;
            AppExecutors.getMainThread().post(() -> CustomToast.show(appContext, appContext.getString(written
                ? R.string.task_list_exported : R.string.task_list_export_failed)));
        });
    }

    private String currentName() {
        return mBinding.taskListNameInput.getText() == null
            ? "" : mBinding.taskListNameInput.getText().toString().trim();
    }

    /**
     * Add app or shortcut: the phone's apps with a launcher icon, and the shortcuts apps offer,
     * A to Z, with a search field. A picked app becomes a task with its name; a picked shortcut
     * maker opens its app to choose the spot first. The pop-up opens them only on a tap.
     */
    private void pickApp() {
        if (mTasks.size() >= TaskLists.MAX_TASKS) {
            CustomToast.showLong(this, getString(R.string.task_list_too_many, TaskLists.MAX_TASKS));
            return;
        }
        final Context appContext = getApplicationContext();
        AppExecutors.getDiskIO().execute(() -> {
            final List<TaskListApps.App> apps = TaskListApps.launcherApps(appContext);
            final List<TaskListApps.App> makers = TaskListApps.shortcutMakers(appContext);
            AppExecutors.getMainThread().post(() -> {
                if (!isFinishing() && !isDestroyed()) {
                    TaskListAppPicker.show(this, apps, makers, this::onAppPicked);
                }
            });
        });
    }

    private void onAppPicked(TaskListApps.App app) {
        if (app.shortcut() == null) {
            addTask(app.label(), TaskListApps.link(app.packageName(), app.label()));
            return;
        }
        try {
            mPickShortcut.launch(new Intent(Intent.ACTION_CREATE_SHORTCUT).setComponent(app.shortcut()));
        } catch (ActivityNotFoundException | SecurityException e) {
            CustomToast.show(this, getString(R.string.task_list_shortcut_unusable));
        }
    }

    /** The other app's answer: its shortcut becomes a task named like the shortcut. */
    @SuppressWarnings("deprecation") // EXTRA_SHORTCUT_*: what apps return to a picker that is no launcher
    private void onShortcutPicked(@Nullable Intent data) {
        if (data == null) {
            return;
        }
        Intent shortcut;
        try {
            shortcut = data.getParcelableExtra(Intent.EXTRA_SHORTCUT_INTENT);
        } catch (RuntimeException e) {
            shortcut = null;
        }
        final String name = data.getStringExtra(Intent.EXTRA_SHORTCUT_NAME);
        final String label = name == null || name.trim().isEmpty()
            ? getString(R.string.task_list_shortcut) : name.trim();
        final TaskLists.TaskFile link = TaskListApps.shortcutLink(shortcut, label);
        if (link == null) {
            CustomToast.showLong(this, getString(R.string.task_list_shortcut_unusable));
            return;
        }
        if (mTasks.size() >= TaskLists.MAX_TASKS) {
            CustomToast.showLong(this, getString(R.string.task_list_too_many, TaskLists.MAX_TASKS));
            return;
        }
        addTask(label, link);
    }

    private void onFileButton(View anchor, int position) {
        if (position < 0 || position >= mFiles.size()) {
            return;
        }
        final TaskLists.TaskFile file = mFiles.get(position);
        if (file.isEmpty()) {
            pickFile(position);
            return;
        }
        if (TaskListApps.isApp(file)) {
            onAppButton(anchor, position, file);
            return;
        }
        final PopupMenu menu = new PopupMenu(this, anchor);
        if (!file.name().isEmpty()) {
            menu.getMenu().add(0, 0, 0, TaskListFiles.canOpen(this, file) ? file.name()
                : getString(R.string.task_list_file_missing_short, file.name())).setEnabled(false);
        }
        menu.getMenu().add(0, 1, 1, R.string.task_list_file_open);
        menu.getMenu().add(0, 2, 2, R.string.task_list_file_change);
        menu.getMenu().add(0, 3, 3, R.string.task_list_file_remove);
        menu.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1 -> {
                    if (TaskListFiles.canOpen(this, file)) {
                        TaskListLinks.start(this, TaskListFiles.openIntent(this, file));
                    } else {
                        // Gone: pick it again, the picker opens where it was.
                        pickFile(position);
                    }
                }
                case 2 -> pickFile(position);
                case 3 -> {
                    mFiles.set(position, TaskLists.TaskFile.NONE);
                    mAdapter.notifyItemChanged(position);
                }
                default -> {
                }
            }
            return true;
        });
        menu.show();
    }

    /** The app or shortcut of a task: its name, Open, Remove the link. */
    private void onAppButton(View anchor, int position, TaskLists.TaskFile file) {
        final PopupMenu menu = new PopupMenu(this, anchor);
        final boolean installed = TaskListApps.launchIntent(this, file) != null;
        menu.getMenu().add(0, 0, 0, installed ? file.name()
            : TaskListApps.missingText(this, file, file.name())).setEnabled(false);
        final boolean shortcut = TaskListApps.isShortcut(file);
        menu.getMenu().add(0, 1, 1, shortcut ? R.string.task_list_shortcut_open_menu
            : R.string.task_list_app_open_menu).setEnabled(installed);
        menu.getMenu().add(0, 2, 2, shortcut ? R.string.task_list_shortcut_remove : R.string.task_list_app_remove);
        menu.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 1) {
                final Intent launch = TaskListApps.launchIntent(this, file);
                if (launch != null) {
                    TaskListLinks.start(this, launch);
                }
            } else if (item.getItemId() == 2) {
                mFiles.set(position, TaskLists.TaskFile.NONE);
                mAdapter.notifyItemChanged(position);
            }
            return true;
        });
        menu.show();
    }

    private void pickFile(int position) {
        mPicking = position;
        final TaskLists.TaskFile current = position < mFiles.size() ? mFiles.get(position) : TaskLists.TaskFile.NONE;
        mPickAt.setInitial(current.isEmpty() || TaskListApps.isApp(current) ? null
            : TaskListFiles.sourceOf(this, current));
        try {
            mPickFile.launch(new String[]{"*/*"});
        } catch (ActivityNotFoundException e) {
            mPicking = -1;
            CustomToast.showLong(this, getString(R.string.task_lists_import_no_picker));
        }
    }

    /**
     * A file was picked for task {@link #mPicking}: copied into the app, so it opens every time,
     * then linked to the task.
     */
    private void onFilePicked(Uri uri) {
        final int position = mPicking;
        mPicking = -1;
        if (uri == null || position < 0 || position >= mFiles.size()) {
            return;
        }
        final Context appContext = getApplicationContext();
        AppExecutors.getDiskIO().execute(() -> {
            final TaskListFiles.Result result = TaskListFiles.copy(appContext, uri);
            AppExecutors.getMainThread().post(() -> {
                if (result.file() == null) {
                    CustomToast.showLong(appContext, appContext.getString(
                        result.problem() == TaskListFiles.Problem.TOO_LARGE
                            ? R.string.task_list_file_too_large : R.string.task_list_file_unreadable,
                        TaskListFiles.MAX_BYTES / (1024 * 1024)));
                    return;
                }
                if (isFinishing() || isDestroyed() || position >= mFiles.size()) {
                    // Left meanwhile: the copy goes again.
                    final Set<String> copy = Set.of(result.file().uri());
                    AppExecutors.getDiskIO().execute(() -> TaskLists.dropUnlinked(appContext, copy));
                    return;
                }
                mPicked.add(result.file().uri());
                mFiles.set(position, result.file());
                mAdapter.notifyItemChanged(position);
            });
        });
    }

    private final class TaskAdapter extends RecyclerView.Adapter<TaskHolder> {

        @NonNull
        @Override
        public TaskHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new TaskHolder(TaskListEditRowBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull TaskHolder holder, int position) {
            holder.bind(mTasks.get(position), mFiles.get(position));
            holder.bindMoveActions();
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
                    mFiles.remove(position);
                    mAdapter.notifyItemRemoved(position);
                    TaskListEditActivity.this.bindMoveActions();
                }
            });
            binding.taskFile.setOnClickListener(v -> onFileButton(v, getBindingAdapterPosition()));
            binding.taskDragHandle.setOnTouchListener((v, event) -> {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    mTouchHelper.startDrag(this);
                }
                return true;
            });
        }

        /** "Move up" and "Move down" are on the drag handle: the row itself takes no focus. */
        void bindMoveActions() {
            MoveActions.bind(mBinding.taskDragHandle, getBindingAdapterPosition(), mTasks.size(), by -> {
                final int from = getBindingAdapterPosition();
                if (from >= 0 && from + by >= 0 && from + by < mTasks.size()) {
                    move(from, from + by);
                }
            });
        }

        void bind(String text, TaskLists.TaskFile file) {
            mSettingText = true;
            mBinding.taskText.setText(text);
            mSettingText = false;
            // The clip is colored while a file is linked, red when the file is gone (the link
            // stays until it is changed or removed); its name is read out.
            final boolean missing = !file.isEmpty() && !TaskListFiles.canOpen(TaskListEditActivity.this, file);
            // A linked app shows its own icon in place of the clip; a red app sign if it is not installed.
            if (TaskListApps.isApp(file)) {
                final boolean installed = TaskListApps.launchIntent(TaskListEditActivity.this, file) != null;
                final android.graphics.drawable.Drawable icon = installed
                    ? TaskListApps.icon(TaskListEditActivity.this, file) : null;
                mBinding.taskFile.setSelected(true);
                if (icon != null) {
                    mBinding.taskFile.setImageDrawable(icon);
                    mBinding.taskFile.setImageTintList(null);
                } else {
                    mBinding.taskFile.setImageResource(R.drawable.ic_apps);
                    mBinding.taskFile.setImageTintList(ColorStateList.valueOf(MaterialColors.getColor(
                        mBinding.taskFile, installed ? androidx.appcompat.R.attr.colorPrimary
                            : androidx.appcompat.R.attr.colorError)));
                }
                mBinding.taskFile.setContentDescription(installed
                    ? getString(TaskListApps.isShortcut(file) ? R.string.task_list_shortcut : R.string.task_list_app)
                        + ": " + file.name()
                    : TaskListApps.missingText(TaskListEditActivity.this, file, file.name()));
                return;
            }
            mBinding.taskFile.setImageResource(R.drawable.ic_attach_file);
            mBinding.taskFile.setSelected(!file.isEmpty());
            mBinding.taskFile.setImageTintList(ColorStateList.valueOf(
                MaterialColors.getColor(mBinding.taskFile, file.isEmpty()
                    ? com.google.android.material.R.attr.colorOnSurfaceVariant
                    : missing ? androidx.appcompat.R.attr.colorError : androidx.appcompat.R.attr.colorPrimary)));
            mBinding.taskFile.setContentDescription(file.isEmpty() ? getString(R.string.task_list_file_add)
                : missing ? getString(R.string.task_list_file_missing_short, file.name())
                : getString(R.string.task_list_file) + ": " + file.name());
        }
    }
}
