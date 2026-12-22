// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static android.view.View.GONE;
import static android.view.View.VISIBLE;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.best.deskclock.R;
import com.best.deskclock.alarms.AlarmStateManager;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.databinding.CalendarProfileEditActivityBinding;
import com.best.deskclock.dialogfragment.VibrationPatternDialogFragment;
import com.best.deskclock.mighty.tasker.CalendarTasker;
import com.best.deskclock.mighty.tasker.TaskerBridge;
import com.best.deskclock.mighty.tasklist.CalendarTaskList;
import com.best.deskclock.mighty.tasklist.TaskLists;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.ringtone.RingtonePickerActivity;
import com.best.deskclock.settings.SettingsActivity;
import com.best.deskclock.uicomponents.CollapsingToolbarBaseActivity;
import com.best.deskclock.uicomponents.toast.CustomToast;
import com.best.deskclock.utils.RingtoneUtils;
import com.best.deskclock.utils.SdkUtils;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.List;

/**
 * Creates or edits a calendar alarm profile.
 */
public final class CalendarProfileEditActivity extends CollapsingToolbarBaseActivity {

    private static final String EXTRA_PROFILE_ID = "extra_profile_id";
    private static final String EXTRA_CLONE_FROM = "extra_clone_from";
    private static final String EXTRA_DELETED = "extra_deleted";
    /** The form's values, only there once the profile was read. */
    private static final String STATE_FORM = "state_form";
    private static final String STATE_CALENDAR_ID = "state_calendar_id";
    private static final String STATE_ACCOUNT_NAME = "state_account_name";
    private static final String STATE_CALENDAR_NAME = "state_calendar_name";
    private static final String STATE_RINGTONE = "state_ringtone";
    private static final String STATE_WIFI_NETWORKS = "state_wifi_networks";
    private static final String STATE_VIBRATE_WIFI_NETWORKS = "state_vibrate_wifi_networks";
    private static final String STATE_FLASH_WIFI_NETWORKS = "state_flash_wifi_networks";
    /** Which list a chosen network goes to: 0 ring condition, 1 vibrate only, 2 flash only. */
    private static final String STATE_WIFI_TARGET = "state_wifi_target";
    private static final String STATE_WIFI_CHOOSE = "state_wifi_choose";
    private static final String STATE_ALL_DAY_MINUTES = "state_all_day_minutes";
    private static final String STATE_OPENED_ENABLED = "state_opened_enabled";
    private static final String STATE_OPENED_CALENDAR_ID = "state_opened_calendar_id";
    private static final String STATE_TASKER_TASK = "state_tasker_task";
    private static final String STATE_TASKER_OFF_UNTIL = "state_tasker_off_until";
    private static final String STATE_FOCUS_OFF_UNTIL = "state_focus_off_until";
    private static final String STATE_TASK_LIST_ID = "state_task_list_id";
    private static final String STATE_TASK_LIST_OFF_UNTIL = "state_task_list_off_until";
    private static final String STATE_VIBRATION_PATTERN = "state_vibration_pattern";

    /** Default time for all-day events when they are first switched on: 8:00. */
    private static final int DEFAULT_ALL_DAY_MINUTES = 8 * 60;

    private CalendarProfileEditActivityBinding mBinding;

    /** The profile being edited; its form fields are only copied in on save. */
    private CalendarProfile mProfile;

    /**
     * The form's values from before the screen was rebuilt, or {@code null}. A result that arrives
     * before the profile is read is written here, so it is applied with them.
     */
    @Nullable
    private Bundle mSavedForm;

    /** Results that need the form and arrived before the profile was read. */
    private final List<Runnable> mWhenLoaded = new java.util.ArrayList<>();

    private boolean mIsNew;
    /** Shows a profile in Settings > Deleted profiles: its settings can't be changed, only restored. */
    private boolean mDeletedView;

    /**
     * Whether the profile was on, and its calendar, when this screen read it. On save, the stored
     * value is kept unless the user changed it here, so a pause that ended or a calendar check
     * that moved the profile meanwhile is not undone (issue #19).
     */
    private boolean mOpenedEnabled;
    private long mOpenedCalendarId = CalendarProfile.INVALID_ID;

    /** Set once Save or Delete was tapped, so a second tap does not save twice. */
    private boolean mFinishing;

    /** Time of day chosen for all-day events, kept even while the switch is off. */
    private int mAllDayMinutes = DEFAULT_ALL_DAY_MINUTES;

    /** Share profile: Send or Save as file (#115). */
    private final ProfileShareUi mShare = new ProfileShareUi(this);

    @VisibleForTesting
    ProfileShareUi getShare() {
        return mShare;
    }

    private final ActivityResultLauncher<Intent> mRingtonePickerLauncher = registerForActivityResult(
        new ActivityResultContracts.StartActivityForResult(), result -> {
            if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                final Uri uri = androidx.core.content.IntentCompat.getParcelableExtra(result.getData(),
                    RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri.class);
                final Uri sound = uri != null ? uri : RingtoneUtils.RINGTONE_SILENT;
                if (mProfile == null) {
                    if (mSavedForm != null) {
                        mSavedForm.putString(STATE_RINGTONE, sound.toString());
                    }
                    return;
                }
                mProfile.ringtone = sound;
                bindRingtone();
            }
        });

    /** The picked task list, 0 for none. */
    private long mTaskListId;
    /** While the task list switch is off: when it is on again by itself, 0 for never. */
    private long mTaskListOffUntil;
    /** The profile's vibration pattern key, empty for the one in Settings > Alarms. */
    private String mVibrationPattern = "";
    /** The "Off until" picker of the task list switch, while it shows. */
    @Nullable
    private CalendarPauseSheet mTaskListSheet;

    /** The picked Tasker task, empty for none (#77). */
    private String mTaskerTask = "";
    /** While the Tasker switch is off: when it is on again by itself, 0 for never. */
    private long mTaskerOffUntil;
    /** While the Focus switch is off: when it is on again by itself, 0 for never (#112). */
    private long mFocusOffUntil;
    /** The "Off until" picker of the Focus switch, while it shows. */
    private CalendarPauseSheet mFocusSheet;
    /** The "Off until" picker of the Tasker switch, while it shows. */
    @Nullable
    private CalendarPauseSheet mTaskerSheet;

    private final ActivityResultLauncher<Intent> mTaskerPickLauncher = registerForActivityResult(
        new ActivityResultContracts.StartActivityForResult(), result -> {
            final String task = TaskerBridge.pickedTask(result.getData());
            if (result.getResultCode() == RESULT_OK && task != null && mBinding != null) {
                if (mProfile == null) {
                    if (mSavedForm != null) {
                        mSavedForm.putString(STATE_TASKER_TASK, task);
                    }
                    return;
                }
                mTaskerTask = task;
                bindTaskerTask();
            }
        });

    private final ActivityResultLauncher<String> mTaskerPermissionLauncher = registerForActivityResult(
        new ActivityResultContracts.RequestPermission(), granted -> updateTaskerStatus());

    /** Wi-Fi networks chosen in the editor, kept while the Wi-Fi switch is off. */
    private final List<CalendarWifi.Network> mWifiNetworks = new java.util.ArrayList<>();
    /** Networks for "Vibrate only near these Wi-Fi networks" and "Flash only near..." (#35). */
    private final List<CalendarWifi.Network> mVibrateWifiNetworks = new java.util.ArrayList<>();
    private final List<CalendarWifi.Network> mFlashWifiNetworks = new java.util.ArrayList<>();
    /** The list that "Choose nearby network" and "Enter network" add to. */
    private List<CalendarWifi.Network> mWifiTarget = mWifiNetworks;

    /** What to do after the location permission was granted. */
    private boolean mChooseWifiAfterPermission;

    private final ActivityResultLauncher<String[]> mLocationPermissionLauncher = registerForActivityResult(
        new ActivityResultContracts.RequestMultiplePermissions(), result -> whenLoaded(() -> {
            if (CalendarWifi.hasForegroundPermission(this)) {
                if (mChooseWifiAfterPermission) {
                    mChooseWifiAfterPermission = false;
                    showNearbyNetworks();
                } else {
                    requestBackgroundLocation();
                }
            } else {
                mChooseWifiAfterPermission = false;
                CustomToast.showLong(this, getString(R.string.calendar_alarm_wifi_permission));
            }
            updateWifiPermission();
        }));

    private final ActivityResultLauncher<String> mBackgroundLocationLauncher = registerForActivityResult(
        new ActivityResultContracts.RequestPermission(), granted -> updateWifiPermission());

    private final ActivityResultLauncher<String> mWriteCalendarLauncher = registerForActivityResult(
        new ActivityResultContracts.RequestPermission(), granted -> whenLoaded(() -> {
            if (!granted && mBinding != null) {
                // Both options change the calendar: neither works without the permission.
                final boolean moving = mBinding.moveStartOnSnoozeSwitch.isChecked();
                mBinding.extendOnSnoozeSwitch.setChecked(false);
                mBinding.moveStartOnSnoozeSwitch.setChecked(false);
                CustomToast.showLong(this, getString(moving
                    ? R.string.calendar_alarm_move_start_permission : R.string.calendar_alarm_extend_permission));
            }
        }));

    private final ActivityResultLauncher<String> mPermissionLauncher = registerForActivityResult(
        new ActivityResultContracts.RequestPermission(), granted -> whenLoaded(() -> {
            if (granted) {
                chooseCalendar();
            } else {
                CustomToast.showLong(this, getString(R.string.calendar_alarm_permission_denied));
            }
        }));

    /** Runs {@code action} now, or once the profile is read. */
    private void whenLoaded(Runnable action) {
        if (mProfile == null) {
            mWhenLoaded.add(action);
        } else {
            action.run();
        }
    }

    public static Intent createIntent(Context context, long profileId) {
        return new Intent(context, CalendarProfileEditActivity.class).putExtra(EXTRA_PROFILE_ID, profileId);
    }

    /**
     * @return an intent that shows a deleted profile's settings, read-only, with Restore below
     */
    public static Intent createDeletedIntent(Context context, long profileId) {
        return createIntent(context, profileId).putExtra(EXTRA_DELETED, true);
    }

    /**
     * @return an intent that opens a new profile with all settings of the given one, except its
     * title pattern, which the user enters next.
     */
    public static Intent createCloneIntent(Context context, long sourceProfileId) {
        return new Intent(context, CalendarProfileEditActivity.class).putExtra(EXTRA_CLONE_FROM, sourceProfileId);
    }

    @Override
    protected String getActivityTitle() {
        if (mDeletedView) {
            return getString(R.string.deleted_profiles_view_title);
        }
        return getString(mIsNew ? R.string.calendar_alarm_new_profile : R.string.calendar_alarm_edit_profile);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        mBinding = CalendarProfileEditActivityBinding.inflate(getLayoutInflater(), mBaseBinding.contentFrame, true);
        mShare.restoreState(savedInstanceState);
        mSavedForm = savedInstanceState == null ? null : savedInstanceState.getBundle(STATE_FORM);

        final long profileId = getIntent().getLongExtra(EXTRA_PROFILE_ID, CalendarProfile.INVALID_ID);
        final boolean deletedExtra = getIntent().getBooleanExtra(EXTRA_DELETED, false);
        final long cloneFrom = getIntent().getLongExtra(EXTRA_CLONE_FROM, CalendarProfile.INVALID_ID);
        // Known before the profile is read, so the title is right from the start.
        mIsNew = profileId == CalendarProfile.INVALID_ID;
        mDeletedView = deletedExtra && !mIsNew;

        // The form is shown once the profile is read in the background.
        mBinding.getRoot().setVisibility(android.view.View.INVISIBLE);
        final android.content.ContentResolver resolver = getContentResolver();
        AppExecutors.getDiskIO().execute(() -> {
            final Loaded loaded = load(resolver, profileId, deletedExtra, cloneFrom);
            AppExecutors.getMainThread().post(() -> {
                if (mBinding != null && !isFinishing() && !isDestroyed()) {
                    onLoaded(loaded, mSavedForm);
                }
            });
        });
    }

    /** What the form needs from the database. */
    private static final class Loaded {
        /** The stored profile, or {@code null} for a new one. */
        CalendarProfile stored;
        /** A deleted profile that was restored or deleted permanently meanwhile. */
        boolean gone;
        /** The profile to copy, when cloning. */
        CalendarProfile source;
    }

    @androidx.annotation.WorkerThread
    private static Loaded load(android.content.ContentResolver resolver, long profileId, boolean deleted,
            long cloneFrom) {
        final Loaded loaded = new Loaded();
        if (profileId != CalendarProfile.INVALID_ID) {
            if (deleted) {
                final CalendarProfile profile = CalendarProfile.getProfileOrDeleted(resolver, profileId);
                if (profile == null || !profile.isDeleted()) {
                    loaded.gone = true;
                } else {
                    loaded.stored = profile;
                }
            } else {
                loaded.stored = CalendarProfile.getProfile(resolver, profileId);
            }
        }
        if (cloneFrom != CalendarProfile.INVALID_ID) {
            loaded.source = CalendarProfile.getProfile(resolver, cloneFrom);
        }
        return loaded;
    }

    /** @param savedInstanceState the form's values from before the screen was rebuilt, or {@code null} */
    private void onLoaded(Loaded loaded, @Nullable Bundle savedInstanceState) {
        if (loaded.gone) {
            // Restored or deleted permanently meanwhile.
            finish();
            return;
        }
        final CalendarProfile stored = loaded.stored;
        mIsNew = stored == null;
        mProfile = stored != null ? stored : new CalendarProfile();
        if (stored != null) {
            mOpenedEnabled = savedInstanceState != null
                ? savedInstanceState.getBoolean(STATE_OPENED_ENABLED, stored.enabled) : stored.enabled;
            mOpenedCalendarId = savedInstanceState != null
                ? savedInstanceState.getLong(STATE_OPENED_CALENDAR_ID, stored.calendarId) : stored.calendarId;
        }

        final CalendarProfile source = loaded.source;
        final boolean cloning = mIsNew && source != null;
        if (cloning) {
            // A copy with every setting, saved as a new profile. Only the title pattern is left
            // empty, so the copy matches other events.
            final long now = System.currentTimeMillis();
            source.id = CalendarProfile.INVALID_ID;
            source.name = getString(R.string.calendar_alarm_clone_name,
                source.name.isEmpty() ? source.calendarName : source.name);
            source.titleRegex = "";
            // The copy rings with sound: a silence belongs to the original only.
            source.silentUntil = 0;
            source.createdAt = now;
            source.updatedAt = now;
            mProfile = source;
        }

        if (mIsNew && !cloning && savedInstanceState == null && DefaultCalendar.isSet(this)) {
            applyDefaultCalendar();
        }
        if (savedInstanceState != null) {
            mProfile.calendarId = savedInstanceState.getLong(STATE_CALENDAR_ID, mProfile.calendarId);
            mProfile.accountName = savedInstanceState.getString(STATE_ACCOUNT_NAME, mProfile.accountName);
            mProfile.calendarName = savedInstanceState.getString(STATE_CALENDAR_NAME, mProfile.calendarName);
            final String ringtone = savedInstanceState.getString(STATE_RINGTONE);
            mProfile.ringtone = ringtone == null ? null : Uri.parse(ringtone);
        }
        if (mProfile.allDayMinutes >= 0) {
            mAllDayMinutes = mProfile.allDayMinutes;
        }
        mWifiNetworks.addAll(CalendarWifi.parse(savedInstanceState != null
            ? savedInstanceState.getString(STATE_WIFI_NETWORKS, mProfile.wifiNetworks) : mProfile.wifiNetworks));
        mVibrateWifiNetworks.addAll(CalendarWifi.parse(savedInstanceState != null
            ? savedInstanceState.getString(STATE_VIBRATE_WIFI_NETWORKS, mProfile.vibrateWifiNetworks)
            : mProfile.vibrateWifiNetworks));
        mFlashWifiNetworks.addAll(CalendarWifi.parse(savedInstanceState != null
            ? savedInstanceState.getString(STATE_FLASH_WIFI_NETWORKS, mProfile.flashWifiNetworks)
            : mProfile.flashWifiNetworks));
        if (savedInstanceState != null) {
            final int target = savedInstanceState.getInt(STATE_WIFI_TARGET, 0);
            mWifiTarget = target == 1 ? mVibrateWifiNetworks : target == 2 ? mFlashWifiNetworks : mWifiNetworks;
            mChooseWifiAfterPermission = savedInstanceState.getBoolean(STATE_WIFI_CHOOSE);
        }
        if (savedInstanceState != null) {
            mAllDayMinutes = savedInstanceState.getInt(STATE_ALL_DAY_MINUTES, mAllDayMinutes);
        }
        final long now = System.currentTimeMillis();
        mTaskerTask = mProfile.taskerTask == null ? "" : mProfile.taskerTask;
        mTaskerOffUntil = mProfile.taskerEnabled || mProfile.taskerOffUntil <= now ? 0 : mProfile.taskerOffUntil;
        mFocusOffUntil = mProfile.focusEnabled || mProfile.focusOffUntil <= now ? 0 : mProfile.focusOffUntil;
        mTaskListId = mProfile.taskListId;
        mVibrationPattern = mProfile.vibrationPattern == null ? "" : mProfile.vibrationPattern;
        if (savedInstanceState != null) {
            mVibrationPattern = savedInstanceState.getString(STATE_VIBRATION_PATTERN, mVibrationPattern);
        }
        mTaskListOffUntil = mProfile.taskListEnabled || mProfile.taskListOffUntil <= now ? 0 : mProfile.taskListOffUntil;
        if (savedInstanceState != null) {
            mTaskListId = savedInstanceState.getLong(STATE_TASK_LIST_ID, mTaskListId);
            mTaskListOffUntil = savedInstanceState.getLong(STATE_TASK_LIST_OFF_UNTIL, mTaskListOffUntil);
        }
        if (savedInstanceState != null) {
            mTaskerTask = savedInstanceState.getString(STATE_TASKER_TASK, mTaskerTask);
            mTaskerOffUntil = savedInstanceState.getLong(STATE_TASKER_OFF_UNTIL, mTaskerOffUntil);
            mFocusOffUntil = savedInstanceState.getLong(STATE_FOCUS_OFF_UNTIL, mFocusOffUntil);
        }

        bindForm(savedInstanceState == null);
        if (mDeletedView) {
            showReadOnly();
        }
        if (cloning && savedInstanceState == null) {
            // Ready to type the new pattern.
            mBinding.regexInput.requestFocus();
            getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
        mBinding.getRoot().setVisibility(VISIBLE);
        mBaseBinding.collapsingToolbar.setTitle(getActivityTitle());
        updateWifiPermission();
        mSavedForm = null;
        for (Runnable action : mWhenLoaded) {
            action.run();
        }
        mWhenLoaded.clear();
    }

    /**
     * A deleted profile: every setting is shown as it was, but can't be changed. The button below
     * them restores the profile instead of saving.
     */
    private void showReadOnly() {
        setEnabledBelow(mBinding.getRoot(), false);
        mBinding.saveButton.setEnabled(true);
        mBinding.saveButton.setText(R.string.deleted_profiles_restore);
        mBinding.saveButton.setIconResource(R.drawable.ic_restore_from_trash);
        mBinding.saveButton.setOnClickListener(v -> restoreDeleted());
        mBinding.deleteButton.setVisibility(GONE);
        mBinding.shareButton.setVisibility(GONE);
        // Some rows are switched on again by their own updates right after binding.
        mBinding.getRoot().post(() -> {
            if (mBinding != null) {
                setEnabledBelow(mBinding.getRoot(), false);
                mBinding.saveButton.setEnabled(true);
            }
        });
    }

    private static void setEnabledBelow(android.view.View view, boolean enabled) {
        view.setEnabled(enabled);
        if (view instanceof android.view.ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                setEnabledBelow(group.getChildAt(i), enabled);
            }
        }
    }

    private void restoreDeleted() {
        if (mFinishing) {
            return;
        }
        mFinishing = true;
        final Context appContext = getApplicationContext();
        final long profileId = mProfile.id;
        CalendarAlarmSync.EXECUTOR.execute(() -> {
            CalendarAlarmSync.restoreDeleted(appContext, profileId);
            CalendarAlarmWorker.ensureScheduled(appContext);
        });
        CustomToast.show(appContext, appContext.getString(R.string.deleted_profiles_restored));
        finish();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        mShare.saveState(outState);
        if (mProfile == null) {
            // Not read yet: only what was already there before is kept.
            outState.putBundle(STATE_FORM, mSavedForm);
            return;
        }
        final Bundle form = new Bundle();
        saveForm(form);
        outState.putBundle(STATE_FORM, form);
    }

    private void saveForm(Bundle outState) {
        outState.putLong(STATE_CALENDAR_ID, mProfile.calendarId);
        outState.putString(STATE_ACCOUNT_NAME, mProfile.accountName);
        outState.putString(STATE_CALENDAR_NAME, mProfile.calendarName);
        outState.putString(STATE_RINGTONE, mProfile.ringtone == null ? null : mProfile.ringtone.toString());
        outState.putInt(STATE_ALL_DAY_MINUTES, mAllDayMinutes);
        outState.putBoolean(STATE_OPENED_ENABLED, mOpenedEnabled);
        outState.putLong(STATE_OPENED_CALENDAR_ID, mOpenedCalendarId);
        outState.putString(STATE_WIFI_NETWORKS, CalendarWifi.toJson(mWifiNetworks));
        outState.putString(STATE_VIBRATE_WIFI_NETWORKS, CalendarWifi.toJson(mVibrateWifiNetworks));
        outState.putString(STATE_FLASH_WIFI_NETWORKS, CalendarWifi.toJson(mFlashWifiNetworks));
        outState.putString(STATE_TASKER_TASK, mTaskerTask);
        outState.putLong(STATE_TASK_LIST_ID, mTaskListId);
        outState.putString(STATE_VIBRATION_PATTERN, mVibrationPattern);
        outState.putLong(STATE_TASK_LIST_OFF_UNTIL, mTaskListOffUntil);
        outState.putLong(STATE_TASKER_OFF_UNTIL, mTaskerOffUntil);
        outState.putLong(STATE_FOCUS_OFF_UNTIL, mFocusOffUntil);
        outState.putInt(STATE_WIFI_TARGET, mWifiTarget == mVibrateWifiNetworks ? 1 : mWifiTarget == mFlashWifiNetworks ? 2 : 0);
        outState.putBoolean(STATE_WIFI_CHOOSE, mChooseWifiAfterPermission);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // The user may come back from the app settings with location allowed.
        if (mBinding != null && mProfile != null) {
            updateWifiPermission();
            // Tasker may have been installed or set up meanwhile.
            updateTaskerStatus();
            // Do Not Disturb access may have been allowed meanwhile.
            updateFocusFields();
            // A list may have been made, renamed or deleted, or "Display over other apps" allowed.
            bindTaskListName();
            updateTaskListOverlay();
            if (mDeletedView) {
                setEnabledBelow(mBinding.getRoot(), false);
                mBinding.saveButton.setEnabled(true);
            }
        }
    }

    @Override
    protected void onDestroy() {
        if (mTaskerSheet != null) {
            mTaskerSheet.getDialog().dismiss();
            mTaskerSheet = null;
        }
        if (mFocusSheet != null && mFocusSheet.getDialog() != null) {
            mFocusSheet.getDialog().dismiss();
            mFocusSheet = null;
        }
        if (mTaskListSheet != null && mTaskListSheet.getDialog() != null) {
            mTaskListSheet.getDialog().dismiss();
            mTaskListSheet = null;
        }
        mBinding = null;
        super.onDestroy();
    }

    /** Shows until when a paused profile is off, while its switch is still off. */
    private void bindOffUntil() {
        final boolean show = mProfile.isPaused() && !mBinding.enabledSwitch.isChecked();
        mBinding.enabledOffUntil.setVisibility(show ? android.view.View.VISIBLE : android.view.View.GONE);
        if (show) {
            mBinding.enabledOffUntil.setText(getString(R.string.calendar_pause_off_until,
                CalendarProfilePause.formatEnd(this, mProfile.offUntil)));
        }
    }

    /**
     * @param fillInputs {@code false} after a configuration change, where the views restore their
     *                   own text and checked state
     */
    private void bindForm(boolean fillInputs) {
        bindNameAndSwitch(fillInputs);
        bindFilters(fillInputs);
        bindTimes(fillInputs);
        bindSound(fillInputs);
        bindVibration(fillInputs);
        bindSnooze(fillInputs);
        bindWifi(fillInputs);
        bindFocus(fillInputs);
        bindLookahead(fillInputs);
        bindTaskList(fillInputs);
        bindTasker(fillInputs);
        bindCalendarButton();
        bindButtons();
    }

    /** Name and the on/off switch. */
    private void bindNameAndSwitch(boolean fillInputs) {
        if (fillInputs) {
            mBinding.nameInput.setText(mProfile.name);
            mBinding.enabledSwitch.setChecked(mProfile.enabled);
        }
        bindOffUntil();
        mBinding.enabledSwitch.setOnCheckedChangeListener((button, checked) -> bindOffUntil());
    }

    /** Title, location and description patterns, validated as the user types. */
    private void bindFilters(boolean fillInputs) {
        if (fillInputs) {
            mBinding.regexInput.setText(mProfile.titleRegex);
            mBinding.locationRegexInput.setText(mProfile.locationRegex);
            mBinding.descriptionRegexInput.setText(mProfile.descriptionRegex);
            mBinding.matchAllSwitch.setChecked(mProfile.matchAll);
            mBinding.ignoreCaseSwitch.setChecked(mProfile.ignoreCase);
            mBinding.skipDeclinedSwitch.setChecked(mProfile.skipDeclined);
            mBinding.skipTentativeSwitch.setChecked(mProfile.skipTentative);
            mBinding.showDetailsLockedSwitch.setChecked(mProfile.showDetailsLocked);
        }
        final TextWatcher filterWatcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                validateRegex();
                updateMatchAll();
            }
        };
        mBinding.regexInput.addTextChangedListener(filterWatcher);
        mBinding.locationRegexInput.addTextChangedListener(filterWatcher);
        mBinding.descriptionRegexInput.addTextChangedListener(filterWatcher);
        mBinding.matchAllSwitch.setOnCheckedChangeListener((button, checked) -> updateMatchAll());
        updateMatchAll();
        mBinding.ignoreCaseSwitch.setOnCheckedChangeListener((button, checked) -> validateRegex());
    }

    /** When it rings: offset, at start and end, all-day events, extending on snooze. */
    private void bindTimes(boolean fillInputs) {
        if (fillInputs) {
            mBinding.offsetSwitch.setChecked(mProfile.offsetEnabled);
            final int offset = CalendarProfile.clampOffsetMinutes(mProfile.offsetMinutes);
            final int days = offset / (24 * 60);
            final int hours = offset / 60 % 24;
            mBinding.offsetDaysInput.setText(days > 0 ? String.valueOf(days) : "");
            mBinding.offsetHoursInput.setText(days > 0 || hours > 0 ? String.valueOf(hours) : "");
            mBinding.offsetMinutesInput.setText(String.valueOf(offset % 60));
            mBinding.ringAtStartSwitch.setChecked(mProfile.ringAtStart);
            mBinding.ringAtEndSwitch.setChecked(mProfile.ringAtEnd);
            mBinding.extendOnSnoozeSwitch.setChecked(mProfile.extendOnSnooze);
            mBinding.moveStartOnSnoozeSwitch.setChecked(mProfile.moveStartOnSnooze);
            mBinding.ringBeforeEndSwitch.setChecked(mProfile.ringBeforeEnd && !mProfile.extendOnSnooze
                && !mProfile.moveStartOnSnooze);
            mBinding.endOffsetMinutesInput.setText(
                String.valueOf(CalendarProfile.clampEndOffsetMinutes(mProfile.endOffsetMinutes)));
            mBinding.allDaySwitch.setChecked(mProfile.allDayMinutes >= 0);
            mBinding.maxDurationInput.setText(mProfile.autoSilenceDuration > 0
                ? String.valueOf(Math.max(1, mProfile.autoSilenceDuration / 60)) : "");
        }

        // The offset minutes follow the offset switch
        mBinding.offsetFields.setVisibility(mBinding.offsetSwitch.isChecked() ? VISIBLE : GONE);
        mBinding.offsetSwitch.setOnCheckedChangeListener((button, checked) -> {
            mBinding.offsetFields.setVisibility(checked ? VISIBLE : GONE);
            keepLookaheadAtOffset(true);
            updateMoveStartVisibility();
        });
        // The look-ahead follows a long offset (issue #5).
        final TextWatcher offsetWatcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                keepLookaheadAtOffset(true);
            }
        };
        mBinding.offsetDaysInput.addTextChangedListener(offsetWatcher);
        mBinding.offsetHoursInput.addTextChangedListener(offsetWatcher);
        mBinding.offsetMinutesInput.addTextChangedListener(offsetWatcher);

        // Extending the event on snooze belongs to the alarm at the end, only makes sense when the
        // profile snoozes, and needs calendar write access.
        updateExtendOnSnoozeVisibility();
        mBinding.ringAtEndSwitch.setOnCheckedChangeListener((button, checked) -> updateExtendOnSnoozeVisibility());
        mBinding.extendOnSnoozeSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (checked && !CalendarEventExtender.hasPermission(this)) {
                mWriteCalendarLauncher.launch(Manifest.permission.WRITE_CALENDAR);
            }
            updateExtendOnSnoozeVisibility();
        });
        // Moving the start on snooze belongs to the alarms at or before the start.
        mBinding.ringAtStartSwitch.setOnCheckedChangeListener((button, checked) -> {
            updateMoveStartVisibility();
            updateExtendOnSnoozeVisibility();
        });
        mBinding.moveStartOnSnoozeSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (checked && !CalendarEventExtender.hasPermission(this)) {
                mWriteCalendarLauncher.launch(Manifest.permission.WRITE_CALENDAR);
            }
            // Moving the start and ringing before the end exclude each other, as extending does.
            updateExtendOnSnoozeVisibility();
        });
        updateMoveStartVisibility();
        // Ringing before the end and extending on snooze exclude each other (issue #2).
        mBinding.ringBeforeEndSwitch.setOnCheckedChangeListener((button, checked) -> updateExtendOnSnoozeVisibility());

        mBinding.allDaySwitch.setOnCheckedChangeListener((button, checked) -> updateAllDay());
        mBinding.allDayTimeButton.setOnClickListener(v -> chooseAllDayTime());
        updateAllDay();
    }

    /** Volume, alert sound and escalation. */
    private void bindSound(boolean fillInputs) {
        if (fillInputs) {
            mBinding.escalationSwitch.setChecked(mProfile.escalation);
            mBinding.volumeSlider.setValue(CalendarProfile.clampVolumePercent(mProfile.volumePercent));
        }
        updateVolumeLabel();
        mBinding.volumeSlider.addOnChangeListener((slider, value, fromUser) -> updateVolumeLabel());

        bindRingtone();
        mBinding.ringtoneButton.setOnClickListener(v -> mRingtonePickerLauncher.launch(
            RingtonePickerActivity.createCalendarProfileRingtonePickerIntent(this, mProfile.ringtone)));
    }

    /** Vibration, flash, "only" modes and vibration strength. */
    private void bindVibration(boolean fillInputs) {
        if (fillInputs) {
            mBinding.vibrateSwitch.setChecked(mProfile.vibrate);
            mBinding.flashSwitch.setChecked(mProfile.flash);
            mBinding.vibrateOnlySwitch.setChecked(mProfile.vibrateOnly && !mProfile.flashOnly);
            mBinding.flashOnlySwitch.setChecked(mProfile.flashOnly);
            mBinding.vibrateWifiSwitch.setChecked(mProfile.vibrateWifi);
            mBinding.flashWifiSwitch.setChecked(mProfile.flashWifi);
            // The slider moves in steps of 10.
            mBinding.vibrationStrengthSlider.setValue(
                Math.round(CalendarProfile.clampVibrationStrength(mProfile.vibrationStrength) / 10f) * 10f);
        }

        // Vibrate only hides the sound settings and always vibrates
        updateVibrateOnly();
        mBinding.vibrateOnlySwitch.setOnCheckedChangeListener((button, checked) -> {
            // Vibrate only and flash only exclude each other.
            if (checked) {
                mBinding.flashOnlySwitch.setChecked(false);
            }
            updateVibrateOnly();
        });
        mBinding.flashOnlySwitch.setOnCheckedChangeListener((button, checked) -> {
            if (checked) {
                mBinding.vibrateOnlySwitch.setChecked(false);
            }
            updateVibrateOnly();
        });

        // Vibrate only / flash only near chosen Wi-Fi networks (#35).
        mBinding.vibrateWifiSwitch.setOnCheckedChangeListener((button, checked) -> updateSoundWifi());
        mBinding.flashWifiSwitch.setOnCheckedChangeListener((button, checked) -> updateSoundWifi());
        mBinding.vibrateWifiChooseButton.setOnClickListener(v -> chooseNearbyNetwork(mVibrateWifiNetworks));
        mBinding.vibrateWifiEnterButton.setOnClickListener(v -> enterNetwork(mVibrateWifiNetworks));
        mBinding.flashWifiChooseButton.setOnClickListener(v -> chooseNearbyNetwork(mFlashWifiNetworks));
        mBinding.flashWifiEnterButton.setOnClickListener(v -> enterNetwork(mFlashWifiNetworks));
        updateSoundWifi();

        // Vibration strength: a short buzz lets the user feel each value
        updateVibrationStrength();
        mBinding.vibrateSwitch.setOnCheckedChangeListener((button, checked) -> updateVibrationStrength());
        mBinding.vibrationStrengthSlider.addOnChangeListener((slider, value, fromUser) -> {
            updateVibrationStrengthLabel();
            if (fromUser) {
                CalendarVibration.preview(this, (int) value);
            }
        });
        mBinding.vibrationStrengthHelp.setVisibility(CalendarVibration.hasAmplitudeControl(this) ? GONE : VISIBLE);

        // Vibration pattern: the one of Settings > Alarms unless the profile picks its own.
        bindVibrationPattern();
        mBinding.vibrationPatternButton.setOnClickListener(v -> pickVibrationPattern());
        getSupportFragmentManager().setFragmentResultListener(VibrationPatternDialogFragment.REQUEST_KEY, this,
            (requestKey, result) -> {
                final String pattern = result.getString(VibrationPatternDialogFragment.RESULT_PATTERN_KEY);
                mVibrationPattern = pattern == null ? "" : pattern;
                bindVibrationPattern();
            });
    }

    /** Shows the profile's vibration pattern on its button. */
    private void bindVibrationPattern() {
        mBinding.vibrationPatternButton.setText(getString(R.string.calendar_alarm_vibration_pattern,
            mVibrationPattern.isEmpty()
                ? VibrationPatternDialogFragment.appPatternName(this)
                : VibrationPatternDialogFragment.patternName(this, mVibrationPattern)));
    }

    /** Opens the app's vibration pattern picker; each tap vibrates at the profile's strength. */
    private void pickVibrationPattern() {
        VibrationPatternDialogFragment.show(getSupportFragmentManager(), VibrationPatternDialogFragment
            .newProfileInstance(mVibrationPattern, (int) mBinding.vibrationStrengthSlider.getValue()));
    }

    /** The three snooze lengths and the number of snoozes. */
    private void bindSnooze(boolean fillInputs) {
        if (fillInputs) {
            final boolean snoozeAllowed = mProfile.snoozeDuration != CalendarProfile.SNOOZE_DISABLED;
            mBinding.snoozeSwitch.setChecked(snoozeAllowed);
            mBinding.snoozeMinutesInput.setText(String.valueOf(snoozeAllowed
                ? mProfile.snoozeDuration : CalendarProfile.DEFAULT_SNOOZE_MINUTES));
            final int[] choices = snoozeAllowed ? mProfile.getSnoozeChoices() : new int[0];
            if (choices.length == 3) {
                mBinding.snoozeMinutesInput.setText(String.valueOf(choices[0]));
                mBinding.snoozeMinutes2Input.setText(String.valueOf(choices[1]));
                mBinding.snoozeMinutes3Input.setText(String.valueOf(choices[2]));
            } else {
                mBinding.snoozeMinutes2Input.setText(String.valueOf(mProfile.snoozeMinutes2));
                mBinding.snoozeMinutes3Input.setText(String.valueOf(mProfile.snoozeMinutes3));
            }
            mBinding.maxSnoozesInput.setText(mProfile.maxSnoozeCount > 0 ? String.valueOf(mProfile.maxSnoozeCount) : "");
        }

        // Snooze fields follow the snooze switch
        mBinding.snoozeFields.setVisibility(mBinding.snoozeSwitch.isChecked() ? VISIBLE : GONE);
        mBinding.snoozeSwitch.setOnCheckedChangeListener((button, checked) -> {
            mBinding.snoozeFields.setVisibility(checked ? VISIBLE : GONE);
            updateExtendOnSnoozeVisibility();
            updateMoveStartVisibility();
        });
        updateExtendOnSnoozeVisibility();
    }

    /** Wi-Fi condition: the networks and the permission hint follow the Wi-Fi switch. */
    private void bindWifi(boolean fillInputs) {
        if (fillInputs) {
            mBinding.wifiSwitch.setChecked(mProfile.wifiCheck);
            mBinding.wifiOffRingsSwitch.setChecked(mProfile.wifiOffRings);
        }
        mBinding.wifiHelp.setText(getString(R.string.calendar_alarm_wifi_help,
            WifiSeenWindow.describe(this, WifiSeenWindow.getMinutes(this))));
        mBinding.wifiFields.setVisibility(mBinding.wifiSwitch.isChecked() ? VISIBLE : GONE);
        mBinding.wifiSwitch.setOnCheckedChangeListener((button, checked) -> {
            mBinding.wifiFields.setVisibility(checked ? VISIBLE : GONE);
            updateWifiPermission();
        });
        mBinding.wifiChooseButton.setOnClickListener(v -> chooseNearbyNetwork(mWifiNetworks));
        mBinding.wifiEnterButton.setOnClickListener(v -> enterNetwork(mWifiNetworks));
        mBinding.wifiPermissionButton.setOnClickListener(v -> requestLocation(false));
        bindWifiNetworks();
        updateWifiPermission();
    }

    /** How many days ahead the calendar is read. */
    private void bindLookahead(boolean fillInputs) {
        if (fillInputs) {
            mBinding.lookaheadSlider.setValue(CalendarProfile.clampLookaheadDays(mProfile.lookaheadDays));
        }
        updateLookaheadLabel();
        mBinding.lookaheadSlider.addOnChangeListener((slider, value, fromUser) -> {
            if (fromUser) {
                // Never below the offset, or the alarm before the event could not ring.
                keepLookaheadAtOffset(false);
            }
            updateLookaheadLabel();
        });
    }

    private void bindCalendarButton() {
        bindCalendar();
        mBinding.calendarButton.setOnClickListener(v -> {
            if (DeviceCalendars.hasPermission(this)) {
                chooseCalendar();
            } else {
                mPermissionLauncher.launch(Manifest.permission.READ_CALENDAR);
            }
        });
    }

    /** Save, Share profile and Delete. */
    private void bindButtons() {
        mBinding.saveButton.setOnClickListener(v -> save());
        // Shares the profile as saved (#115), after asking to save changes (#121); a new profile
        // has nothing saved yet.
        mBinding.shareButton.setVisibility(mIsNew ? GONE : VISIBLE);
        mBinding.shareButton.setOnClickListener(v -> share());
        mBinding.deleteButton.setVisibility(mIsNew ? GONE : VISIBLE);
        mBinding.deleteButton.setOnClickListener(v -> confirmDelete());
    }

    /** @return the offset entered as days, hours and minutes; {@code null} if a field isn't a number */
    @Nullable
    private Integer enteredOffsetMinutes() {
        final Integer days = parseOptionalNumber(mBinding.offsetDaysInput.getText());
        final Integer hours = parseOptionalNumber(mBinding.offsetHoursInput.getText());
        final Integer minutes = parseOptionalNumber(mBinding.offsetMinutesInput.getText());
        if (days == null || hours == null || minutes == null) {
            return null;
        }
        return (days * 24 + hours) * 60 + minutes;
    }

    /** @return the look-ahead an offset needs: whole days, rounded up */
    static int lookaheadDaysFor(int offsetMinutes) {
        return (offsetMinutes + 24 * 60 - 1) / (24 * 60);
    }

    /**
     * Keeps the look-ahead at least as long as the offset, so the alarm before the event can
     * ring (issue #5). Offsets of up to 7 days never move it.
     *
     * @param tell {@code true} to say so when the look-ahead moves up
     */
    private void keepLookaheadAtOffset(boolean tell) {
        if (!mBinding.offsetSwitch.isChecked()) {
            return;
        }
        final Integer offset = enteredOffsetMinutes();
        if (offset == null || offset < CalendarProfile.MIN_OFFSET_MINUTES || offset > CalendarProfile.MAX_OFFSET_MINUTES) {
            return;
        }
        final int needed = CalendarProfile.clampLookaheadDays(lookaheadDaysFor(offset));
        if (mBinding.lookaheadSlider.getValue() < needed) {
            mBinding.lookaheadSlider.setValue(needed);
            if (tell) {
                CustomToast.show(this, getResources().getQuantityString(
                    R.plurals.calendar_alarm_lookahead_follows_offset, needed, needed));
            }
        }
    }

    private void updateLookaheadLabel() {
        final int days = (int) mBinding.lookaheadSlider.getValue();
        mBinding.lookaheadLabel.setText(getResources().getQuantityString(R.plurals.calendar_alarm_lookahead, days, days));
    }

    private void updateVolumeLabel() {
        mBinding.volumeLabel.setText(getString(R.string.calendar_alarm_volume,
            (int) mBinding.volumeSlider.getValue()));
    }

    /** Outlook calendars are never changed, so snoozing can't extend their events. */
    private boolean mCalendarIsOutlook;

    private void bindCalendar() {
        final android.content.Context appContext = getApplicationContext();
        final long calendarId = mProfile.calendarId;
        com.best.deskclock.base.AppExecutors.getDiskIO().execute(() -> {
            final boolean outlook = calendarId >= 0 && DeviceCalendars.isOutlookCalendar(appContext, calendarId);
            com.best.deskclock.base.AppExecutors.getMainThread().post(() -> {
                if (mBinding == null || mProfile.calendarId != calendarId) {
                    return;
                }
                mCalendarIsOutlook = outlook;
                updateExtendOnSnoozeVisibility();
                updateMoveStartVisibility();
            });
        });
        if (mProfile.calendarId < 0) {
            mBinding.calendarButton.setText(R.string.calendar_alarm_choose_calendar);
        } else if (TextUtils.isEmpty(mProfile.accountName) || mProfile.accountName.equals(mProfile.calendarName)) {
            mBinding.calendarButton.setText(mProfile.calendarName);
        } else {
            mBinding.calendarButton.setText(getString(R.string.two_lines, mProfile.calendarName, mProfile.accountName));
        }
    }

    /**
     * Vibrate only hides the sound settings and always vibrates. Flash only hides the sound and
     * vibration settings and always blinks the flashlight.
     */
    private void updateVibrateOnly() {
        final boolean vibrateOnly = mBinding.vibrateOnlySwitch.isChecked();
        final boolean flashOnly = mBinding.flashOnlySwitch.isChecked();
        mBinding.soundFields.setVisibility(vibrateOnly || flashOnly ? GONE : VISIBLE);
        // Without sound there is nothing to make quieter near a Wi-Fi.
        mBinding.soundWifiFields.setVisibility(vibrateOnly || flashOnly ? GONE : VISIBLE);
        if (vibrateOnly) {
            mBinding.vibrateSwitch.setChecked(true);
        }
        mBinding.vibrateSwitch.setVisibility(flashOnly ? GONE : VISIBLE);
        mBinding.vibrateSwitch.setEnabled(!vibrateOnly);
        if (flashOnly) {
            mBinding.flashSwitch.setChecked(true);
        }
        mBinding.flashSwitch.setEnabled(!flashOnly);
        // A flash only alarm has nothing that could get louder or stronger.
        mBinding.escalationSwitch.setVisibility(flashOnly ? GONE : VISIBLE);
        mBinding.escalationHelp.setVisibility(flashOnly ? GONE : VISIBLE);
        updateVibrationStrength();
    }

    private void updateVibrationStrength() {
        final boolean vibrates = !mBinding.flashOnlySwitch.isChecked()
            && (mBinding.vibrateSwitch.isChecked() || mBinding.vibrateOnlySwitch.isChecked());
        mBinding.vibrationStrengthFields.setVisibility(vibrates ? VISIBLE : GONE);
        updateVibrationStrengthLabel();
    }

    private void updateVibrationStrengthLabel() {
        mBinding.vibrationStrengthLabel.setText(getString(R.string.calendar_alarm_vibration_strength,
            (int) mBinding.vibrationStrengthSlider.getValue()));
    }

    // ---------------------------------------------------------------------------------------
    // Wi-Fi

    private void bindWifiNetworks() {
        bindNetworkList(mBinding.wifiNetworksContainer, mWifiNetworks);
        bindNetworkList(mBinding.vibrateWifiNetworksContainer, mVibrateWifiNetworks);
        bindNetworkList(mBinding.flashWifiNetworksContainer, mFlashWifiNetworks);
    }

    /** Shows the networks of one list, each with a delete button. */
    private void bindNetworkList(android.widget.LinearLayout container, List<CalendarWifi.Network> networks) {
        container.removeAllViews();
        if (networks.isEmpty()) {
            final android.widget.TextView none = new android.widget.TextView(this);
            none.setText(R.string.calendar_alarm_wifi_none);
            none.setTextSize(15);
            none.setMinHeight(dp(40));
            none.setGravity(android.view.Gravity.CENTER_VERTICAL);
            container.addView(none);
            return;
        }
        for (CalendarWifi.Network network : new java.util.ArrayList<>(networks)) {
            final android.widget.LinearLayout row = new android.widget.LinearLayout(this);
            row.setOrientation(android.widget.LinearLayout.HORIZONTAL);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            final android.widget.TextView text = new android.widget.TextView(this);
            text.setText(describe(network));
            text.setTextSize(16);
            row.addView(text, new android.widget.LinearLayout.LayoutParams(0,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            final android.widget.ImageButton remove = new android.widget.ImageButton(this);
            remove.setImageResource(R.drawable.ic_delete);
            remove.setBackgroundResource(android.R.color.transparent);
            remove.setContentDescription(getString(R.string.calendar_alarm_wifi_remove, describe(network)));
            remove.setOnClickListener(v -> {
                networks.remove(network);
                bindNetworkList(container, networks);
            });
            row.addView(remove, new android.widget.LinearLayout.LayoutParams(dp(48), dp(48)));
            container.addView(row);
        }
    }

    /** Shows the network lists of the switches that are on (#35). */
    private void updateSoundWifi() {
        final boolean vibrate = mBinding.vibrateWifiSwitch.isChecked();
        final boolean flash = mBinding.flashWifiSwitch.isChecked();
        mBinding.vibrateWifiFields.setVisibility(vibrate ? VISIBLE : GONE);
        mBinding.flashWifiFields.setVisibility(flash ? VISIBLE : GONE);
        mBinding.soundWifiHelp.setVisibility(vibrate || flash ? VISIBLE : GONE);
        // The check at ring time needs location "all the time"; without it the alarm rings normally.
        final boolean missing = (vibrate || flash) && !CalendarWifi.hasBackgroundPermission(this);
        final String help = getString(R.string.calendar_alarm_sound_wifi_help,
            WifiSeenWindow.describe(this, WifiSeenWindow.getMinutes(this)));
        mBinding.soundWifiHelp.setText(missing
            ? help + "\n\n" + getString(R.string.calendar_alarm_sound_wifi_permission) : help);
        mBinding.soundWifiHelp.setOnClickListener(missing ? v -> requestLocation(false) : null);
        mBinding.soundWifiHelp.setClickable(missing);
    }

    private String describe(CalendarWifi.Network network) {
        if (network.bssid.isEmpty()) {
            return getString(R.string.calendar_alarm_wifi_match_name, network.ssid);
        }
        if (network.ssid.isEmpty()) {
            return getString(R.string.calendar_alarm_wifi_match_mac, network.bssid);
        }
        return network.ssid + " · " + network.bssid;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void addNetwork(CalendarWifi.Network network) {
        if (!network.isEmpty() && !mWifiTarget.contains(network)) {
            mWifiTarget.add(network);
        }
        bindWifiNetworks();
    }

    private void updateWifiPermission() {
        if (mBinding == null) {
            return;
        }
        updateSoundWifi();
        final boolean missing = !CalendarWifi.hasBackgroundPermission(this);
        final boolean locationOff = !missing && !CalendarWifi.isLocationEnabled(this);
        mBinding.wifiPermissionFields.setVisibility(mBinding.wifiSwitch.isChecked() && (missing || locationOff)
            ? VISIBLE : GONE);
        mBinding.wifiPermissionText.setText(missing
            ? R.string.calendar_alarm_wifi_permission : R.string.calendar_alarm_wifi_location_off);
        mBinding.wifiPermissionButton.setVisibility(missing ? VISIBLE : GONE);
    }

    /**
     * Asks for location: first while the app is open, then, on Android 10 and newer, all the time.
     */
    private void requestLocation(boolean thenChooseWifi) {
        if (!CalendarWifi.hasForegroundPermission(this)) {
            mChooseWifiAfterPermission = thenChooseWifi;
            mLocationPermissionLauncher.launch(new String[]{
                Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION});
        } else if (thenChooseWifi) {
            showNearbyNetworks();
        } else {
            requestBackgroundLocation();
        }
    }

    private void requestBackgroundLocation() {
        if (!SdkUtils.isAtLeastAndroid10() || CalendarWifi.hasBackgroundPermission(this)) {
            updateWifiPermission();
            return;
        }
        new MaterialAlertDialogBuilder(this)
            .setTitle(R.string.calendar_alarm_wifi_background_title)
            .setMessage(R.string.calendar_alarm_wifi_background_message)
            .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                if (SdkUtils.isAtLeastAndroid11()) {
                    // Android 11 and newer only offer "Allow all the time" in the app's settings.
                    try {
                        startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", getPackageName(), null)));
                        return;
                    } catch (android.content.ActivityNotFoundException ignored) {
                        // Fall back to asking directly below.
                    }
                }
                mBackgroundLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION);
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private void chooseNearbyNetwork(List<CalendarWifi.Network> target) {
        mWifiTarget = target;
        if (!CalendarWifi.hasForegroundPermission(this)) {
            requestLocation(true);
        } else {
            showNearbyNetworks();
        }
    }

    private void showNearbyNetworks() {
        final Context appContext = getApplicationContext();
        AppExecutors.getDiskIO().execute(() -> {
            final List<CalendarWifi.Seen> seen = CalendarWifi.getNearbyNetworks(appContext);
            AppExecutors.getMainThread().post(() -> {
                if (mBinding == null || isFinishing()) {
                    return;
                }
                if (seen.isEmpty()) {
                    new MaterialAlertDialogBuilder(this)
                        .setTitle(R.string.calendar_alarm_wifi_list_title)
                        .setMessage(CalendarWifi.isLocationEnabled(this)
                            ? R.string.calendar_alarm_wifi_list_empty : R.string.calendar_alarm_wifi_location_off)
                        .setPositiveButton(android.R.string.ok, null)
                        .show();
                    return;
                }
                final CharSequence[] items = new CharSequence[seen.size()];
                for (int i = 0; i < seen.size(); i++) {
                    final CalendarWifi.Seen network = seen.get(i);
                    final String name = network.ssid.isEmpty()
                        ? getString(R.string.calendar_alarm_wifi_hidden_name) : network.ssid;
                    // How old the scan is tells whether the phone sees the network now.
                    final String age = network.ageSeconds < 0 ? ""
                        : " · " + getString(R.string.calendar_alarm_wifi_seen_ago, network.ageSeconds < 120
                            ? getString(R.string.calendar_alarm_wifi_seconds, network.ageSeconds)
                            : getString(R.string.calendar_alarm_wifi_minutes, network.ageSeconds / 60));
                    items[i] = name + "\n" + network.bssid + " · " + network.level + " dBm"
                        + (network.connected ? " · " + getString(R.string.calendar_alarm_wifi_connected) : "") + age;
                }
                new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.calendar_alarm_wifi_list_title)
                    .setItems(items, (dialog, which) -> chooseMatch(seen.get(which)))
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
            });
        });
    }

    /**
     * Lets the user pick whether a network from the list is matched by name, MAC address, or both.
     */
    private void chooseMatch(CalendarWifi.Seen seen) {
        if (seen.ssid.isEmpty()) {
            // A hidden network only has its MAC address.
            addNetwork(new CalendarWifi.Network("", seen.bssid));
            return;
        }
        final CharSequence[] options = {
            getString(R.string.calendar_alarm_wifi_match_name, seen.ssid),
            getString(R.string.calendar_alarm_wifi_match_mac, seen.bssid),
            getString(R.string.calendar_alarm_wifi_match_both)
        };
        new MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.calendar_alarm_wifi_match_title, seen.ssid))
            .setItems(options, (dialog, which) -> {
                switch (which) {
                    case 0 -> addNetwork(new CalendarWifi.Network(seen.ssid, ""));
                    case 1 -> addNetwork(new CalendarWifi.Network("", seen.bssid));
                    default -> addNetwork(new CalendarWifi.Network(seen.ssid, seen.bssid));
                }
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private void enterNetwork(List<CalendarWifi.Network> target) {
        mWifiTarget = target;
        final android.widget.LinearLayout fields = new android.widget.LinearLayout(this);
        fields.setOrientation(android.widget.LinearLayout.VERTICAL);
        fields.setPadding(dp(24), dp(8), dp(24), 0);
        final android.widget.EditText ssid = new android.widget.EditText(this);
        ssid.setHint(R.string.calendar_alarm_wifi_ssid_hint);
        ssid.setSingleLine(true);
        final android.widget.EditText bssid = new android.widget.EditText(this);
        bssid.setHint(R.string.calendar_alarm_wifi_bssid_hint);
        bssid.setSingleLine(true);
        fields.addView(ssid);
        fields.addView(bssid);
        final androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(this)
            .setTitle(R.string.calendar_alarm_wifi_enter)
            .setView(fields)
            .setPositiveButton(android.R.string.ok, null)
            .setNegativeButton(android.R.string.cancel, null)
            .create();
        dialog.setOnShowListener(d -> dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE)
            .setOnClickListener(v -> {
                final CalendarWifi.Network network =
                    new CalendarWifi.Network(textOf(ssid.getText()), textOf(bssid.getText()));
                if (network.isEmpty() || !CalendarWifi.isValidBssid(network.bssid)) {
                    CustomToast.showLong(this, getString(R.string.calendar_alarm_wifi_error_entry));
                    return;
                }
                addNetwork(network);
                dialog.dismiss();
            }));
        dialog.show();
    }

    private void updateAllDay() {
        mBinding.allDayTimeButton.setVisibility(mBinding.allDaySwitch.isChecked() ? VISIBLE : GONE);
        mBinding.allDayHelp.setVisibility(mBinding.allDaySwitch.isChecked() ? VISIBLE : GONE);
        updateAllDayNotes();
        final java.util.Calendar time = java.util.Calendar.getInstance();
        time.set(java.util.Calendar.HOUR_OF_DAY, mAllDayMinutes / 60);
        time.set(java.util.Calendar.MINUTE, mAllDayMinutes % 60);
        mBinding.allDayTimeButton.setText(getString(R.string.calendar_alarm_all_day_time,
            android.text.format.DateFormat.getTimeFormat(this).format(time.getTime())));
        updateTaskerChips();
    }

    /**
     * While all-day events ring, the choices that only apply to events with a time say so. They
     * stay usable: the profile rings for events with a time too.
     */
    private void updateAllDayNotes() {
        final boolean allDay = mBinding.allDaySwitch.isChecked();
        final int note = allDay ? VISIBLE : GONE;
        mBinding.ringAtStartAllDayNote.setVisibility(note);
        mBinding.offsetAllDayNote.setVisibility(note);
        mBinding.ringBeforeEndAllDayNote.setVisibility(note);
        mBinding.ringAtEndAllDayNote.setVisibility(note);
        mBinding.moveStartAllDayNote.setVisibility(
            allDay && mBinding.moveStartOnSnoozeSwitch.getVisibility() == VISIBLE ? VISIBLE : GONE);
        mBinding.extendOnSnoozeAllDayNote.setVisibility(
            allDay && mBinding.extendOnSnoozeSwitch.getVisibility() == VISIBLE ? VISIBLE : GONE);
    }

    private void chooseAllDayTime() {
        new android.app.TimePickerDialog(this, (picker, hour, minute) -> {
            mAllDayMinutes = hour * 60 + minute;
            updateAllDay();
        }, mAllDayMinutes / 60, mAllDayMinutes % 60, android.text.format.DateFormat.is24HourFormat(this)).show();
    }

    private void bindRingtone() {
        final Uri uri = mProfile.ringtone != null
            ? mProfile.ringtone
            : DataModel.getDataModel().getAlarmRingtoneUriFromSettings();
        mBinding.ringtoneButton.setText(DataModel.getDataModel().getRingtoneTitle(uri));
    }

    /**
     * Checks the title, location and description filters: each one filled in must be a valid
     * regular expression, and at least one must be filled in.
     *
     * @return {@code true} if the filters can be saved
     */
    private boolean validateRegex() {
        final boolean ignoreCase = mBinding.ignoreCaseSwitch.isChecked();
        final String title = textOf(mBinding.regexInput.getText());
        final String location = textOf(mBinding.locationRegexInput.getText());
        final String description = textOf(mBinding.descriptionRegexInput.getText());
        final boolean none = title.isEmpty() && location.isEmpty() && description.isEmpty();
        boolean valid = !none;
        if (none) {
            mBinding.regexLayout.setError(getString(R.string.calendar_alarm_error_no_filter));
        } else {
            valid &= showRegexError(mBinding.regexLayout, title, ignoreCase);
        }
        valid &= showRegexError(mBinding.locationRegexLayout, location, ignoreCase);
        valid &= showRegexError(mBinding.descriptionRegexLayout, description, ignoreCase);
        return valid;
    }

    /** @return {@code true} if the regex is empty or valid; shows an error on the field if not. */
    private boolean showRegexError(com.google.android.material.textfield.TextInputLayout layout,
                                   String regex, boolean ignoreCase) {
        final boolean valid = regex.isEmpty() || CalendarProfile.compileTitlePattern(regex, ignoreCase) != null;
        layout.setError(valid ? null : getString(R.string.calendar_alarm_title_regex_invalid));
        return valid;
    }

    /** "All filters must match" only matters, and is only shown, with more than one filter. */
    private void updateMatchAll() {
        int filled = 0;
        for (android.widget.EditText input : new android.widget.EditText[]{mBinding.regexInput,
            mBinding.locationRegexInput, mBinding.descriptionRegexInput}) {
            if (!textOf(input.getText()).isEmpty()) {
                filled++;
            }
        }
        mBinding.matchAllFields.setVisibility(filled > 1 ? VISIBLE : GONE);
        mBinding.matchAllHelp.setText(mBinding.matchAllSwitch.isChecked()
            ? R.string.calendar_alarm_match_all_help : R.string.calendar_alarm_match_any_help);
    }

    /** A new profile starts with the default calendar of the settings, when it still exists. */
    private void applyDefaultCalendar() {
        final Context appContext = getApplicationContext();
        AppExecutors.getDiskIO().execute(() -> {
            final DeviceCalendars.CalendarInfo info =
                DefaultCalendar.find(appContext, DeviceCalendars.getCalendars(appContext));
            AppExecutors.getMainThread().post(() -> {
                if (mBinding == null || isFinishing() || info == null || mProfile.calendarId >= 0) {
                    return;
                }
                mProfile.calendarId = info.id;
                mProfile.accountName = info.accountName;
                mProfile.calendarName = info.displayName;
                bindCalendar();
            });
        });
    }

    private void chooseCalendar() {
        final Context appContext = getApplicationContext();
        AppExecutors.getDiskIO().execute(() -> {
            final List<DeviceCalendars.CalendarInfo> calendars = DeviceCalendars.getCalendars(appContext);
            AppExecutors.getMainThread().post(() -> {
                if (mBinding == null || isFinishing()) {
                    return;
                }
                if (calendars.isEmpty()) {
                    CustomToast.showLong(this, getString(R.string.calendar_alarm_no_calendars));
                    return;
                }

                // Grouped by account, with the source of each.
                CalendarPicker.show(this, calendars, mProfile.calendarId, false, info -> {
                    mProfile.calendarId = info.id;
                    mProfile.accountName = info.accountName;
                    mProfile.calendarName = info.displayName;
                    bindCalendar();
                });
            });
        });
    }

    private void save() {
        if (mFinishing || !applyForm()) {
            return;
        }
        persist(true, null);
    }

    /**
     * Checks the form and writes it into {@link #mProfile}. Shows what is wrong and returns
     * {@code false} if it can't be saved like this.
     */
    private boolean applyForm() {
        if (mProfile.calendarId < 0) {
            CustomToast.showLong(this, getString(R.string.calendar_alarm_error_no_calendar));
            return false;
        }
        if (!validateRegex()) {
            if (mBinding.locationRegexLayout.getError() != null) {
                mBinding.locationRegexInput.requestFocus();
            } else if (mBinding.descriptionRegexLayout.getError() != null) {
                mBinding.descriptionRegexInput.requestFocus();
            } else {
                mBinding.regexInput.requestFocus();
            }
            return false;
        }

        final Integer maxDurationMinutes = parseOptionalNumber(mBinding.maxDurationInput.getText());
        final Integer snoozeMinutes = parseOptionalNumber(mBinding.snoozeMinutesInput.getText());
        final Integer snoozeMinutes2 = parseOptionalNumber(mBinding.snoozeMinutes2Input.getText());
        final Integer snoozeMinutes3 = parseOptionalNumber(mBinding.snoozeMinutes3Input.getText());
        final Integer maxSnoozes = parseOptionalNumber(mBinding.maxSnoozesInput.getText());
        if (maxDurationMinutes == null || snoozeMinutes == null || snoozeMinutes2 == null
                || snoozeMinutes3 == null || maxSnoozes == null) {
            CustomToast.showLong(this, getString(R.string.calendar_alarm_error_number));
            return false;
        }

        if (mBinding.taskListSwitch.isChecked() && TaskLists.get(this, mTaskListId) == null) {
            CustomToast.showLong(this, getString(R.string.task_list_error_no_list));
            mBinding.taskListButton.requestFocus();
            return false;
        }
        if (mBinding.taskListSwitch.isChecked() && (taskListWhenFromChips() & enabledTaskerChips()) == 0) {
            CustomToast.showLong(this, getString(R.string.task_list_error_no_when));
            return false;
        }

        if (mBinding.taskerSwitch.isChecked() && mTaskerTask.trim().isEmpty()) {
            CustomToast.showLong(this, getString(R.string.tasker_error_no_task));
            mBinding.taskerTaskButton.requestFocus();
            return false;
        }
        if (mBinding.taskerSwitch.isChecked() && (taskerWhenFromChips() & enabledTaskerChips()) == 0) {
            CustomToast.showLong(this, getString(R.string.tasker_error_no_when));
            return false;
        }

        if (mBinding.wifiSwitch.isChecked() && mWifiNetworks.isEmpty()) {
            CustomToast.showLong(this, getString(R.string.calendar_alarm_wifi_error_no_network));
            return false;
        }

        // Empty snooze fields fall back to 5, 10 and 20 minutes.
        final int snooze1 = snoozeMinutes > 0 ? snoozeMinutes : CalendarProfile.DEFAULT_SNOOZE_MINUTES;
        final int snooze2 = snoozeMinutes2 > 0 ? snoozeMinutes2 : CalendarProfile.DEFAULT_SNOOZE_MINUTES_2;
        final int snooze3 = snoozeMinutes3 > 0 ? snoozeMinutes3 : CalendarProfile.DEFAULT_SNOOZE_MINUTES_3;
        if (mBinding.snoozeSwitch.isChecked() && !CalendarProfile.isSnoozeOrderValid(snooze1, snooze2, snooze3)) {
            CustomToast.showLong(this, getString(R.string.calendar_alarm_error_snooze_order));
            mBinding.snoozeMinutes2Input.requestFocus();
            return false;
        }

        final Integer offsetMinutes = enteredOffsetMinutes();
        final boolean offsetEnabled = mBinding.offsetSwitch.isChecked();
        if (offsetEnabled && (offsetMinutes == null || offsetMinutes < CalendarProfile.MIN_OFFSET_MINUTES
            || offsetMinutes > CalendarProfile.MAX_OFFSET_MINUTES)) {
            CustomToast.showLong(this, getString(R.string.calendar_alarm_error_offset));
            mBinding.offsetMinutesInput.requestFocus();
            return false;
        }

        final boolean ringBeforeEnd = mBinding.ringBeforeEndSwitch.isChecked() && !extendsOnSnooze()
            && !movesStartOnSnooze();
        // A profile without any time to ring would never ring (all-day events ring at their own time).
        if (!mBinding.ringAtStartSwitch.isChecked() && !offsetEnabled && !ringBeforeEnd
            && !mBinding.ringAtEndSwitch.isChecked() && !mBinding.allDaySwitch.isChecked()) {
            CustomToast.showLong(this, getString(R.string.calendar_alarm_error_no_ring_time));
            mBinding.ringAtStartSwitch.requestFocus();
            return false;
        }
        final Integer endOffsetMinutes = parseOptionalNumber(mBinding.endOffsetMinutesInput.getText());
        if (ringBeforeEnd && (endOffsetMinutes == null || endOffsetMinutes < CalendarProfile.MIN_END_OFFSET_MINUTES
            || endOffsetMinutes > CalendarProfile.MAX_END_OFFSET_MINUTES)) {
            CustomToast.showLong(this, getString(R.string.calendar_alarm_error_end_offset));
            mBinding.endOffsetMinutesInput.requestFocus();
            return false;
        }

        final String name = textOf(mBinding.nameInput.getText()).trim();
        mProfile.name = name.isEmpty() ? mProfile.calendarName : name;
        mProfile.enabled = mBinding.enabledSwitch.isChecked();
        mProfile.titleRegex = textOf(mBinding.regexInput.getText());
        mProfile.locationRegex = textOf(mBinding.locationRegexInput.getText());
        mProfile.descriptionRegex = textOf(mBinding.descriptionRegexInput.getText());
        mProfile.matchAll = mBinding.matchAllSwitch.isChecked();
        mProfile.ignoreCase = mBinding.ignoreCaseSwitch.isChecked();
        mProfile.skipDeclined = mBinding.skipDeclinedSwitch.isChecked();
        mProfile.skipTentative = mBinding.skipTentativeSwitch.isChecked();
        mProfile.showDetailsLocked = mBinding.showDetailsLockedSwitch.isChecked();
        mProfile.offsetEnabled = offsetEnabled;
        if (offsetEnabled) {
            mProfile.offsetMinutes = offsetMinutes;
        }
        mProfile.ringAtStart = mBinding.ringAtStartSwitch.isChecked();
        mProfile.ringAtEnd = mBinding.ringAtEndSwitch.isChecked();
        // Without an alarm at the end or without snooze there is nothing to extend.
        mProfile.extendOnSnooze = extendsOnSnooze();
        mProfile.moveStartOnSnooze = movesStartOnSnooze();
        mProfile.ringBeforeEnd = ringBeforeEnd;
        if (ringBeforeEnd) {
            mProfile.endOffsetMinutes = endOffsetMinutes;
        }
        mProfile.wifiCheck = mBinding.wifiSwitch.isChecked();
        mProfile.wifiOffRings = mBinding.wifiOffRingsSwitch.isChecked();
        mProfile.wifiNetworks = CalendarWifi.toJson(mWifiNetworks);
        mProfile.vibrateWifi = mBinding.vibrateWifiSwitch.isChecked() && !mVibrateWifiNetworks.isEmpty();
        mProfile.vibrateWifiNetworks = CalendarWifi.toJson(mVibrateWifiNetworks);
        mProfile.flashWifi = mBinding.flashWifiSwitch.isChecked() && !mFlashWifiNetworks.isEmpty();
        mProfile.flashWifiNetworks = CalendarWifi.toJson(mFlashWifiNetworks);
        // Flash only cannot escalate, see updateVibrateOnly().
        mProfile.escalation = mBinding.escalationSwitch.isChecked() && !mBinding.flashOnlySwitch.isChecked();
        mProfile.allDayMinutes = mBinding.allDaySwitch.isChecked() ? mAllDayMinutes : CalendarProfile.ALL_DAY_IGNORED;
        mProfile.volumePercent = CalendarProfile.clampVolumePercent((int) mBinding.volumeSlider.getValue());
        mProfile.lookaheadDays = CalendarProfile.clampLookaheadDays(Math.max(
            (int) mBinding.lookaheadSlider.getValue(), offsetEnabled ? lookaheadDaysFor(offsetMinutes) : 0));
        mProfile.vibrate = mBinding.vibrateSwitch.isChecked();
        mProfile.flash = mBinding.flashSwitch.isChecked();
        mProfile.vibrateOnly = mBinding.vibrateOnlySwitch.isChecked();
        mProfile.flashOnly = mBinding.flashOnlySwitch.isChecked();
        mProfile.vibrationStrength = (int) mBinding.vibrationStrengthSlider.getValue();
        mProfile.vibrationPattern = mVibrationPattern;
        mProfile.autoSilenceDuration = maxDurationMinutes > 0
            ? maxDurationMinutes * 60
            : CalendarProfile.RING_UNTIL_DISMISSED;

        if (mBinding.snoozeSwitch.isChecked()) {
            mProfile.snoozeDuration = snooze1;
            mProfile.snoozeMinutes2 = snooze2;
            mProfile.snoozeMinutes3 = snooze3;
            mProfile.maxSnoozeCount = Math.max(0, maxSnoozes);
        } else {
            mProfile.snoozeDuration = CalendarProfile.SNOOZE_DISABLED;
            mProfile.maxSnoozeCount = 0;
        }

        mProfile.taskListEnabled = mBinding.taskListSwitch.isChecked();
        mProfile.taskListOffUntil = mProfile.taskListEnabled ? 0 : mTaskListOffUntil;
        mProfile.taskListId = mTaskListId;
        mProfile.taskListWhen = taskListWhenFromChips();

        mProfile.focusEnabled = mBinding.focusSwitch.isChecked();
        mProfile.focusOffUntil = mProfile.focusEnabled ? 0 : mFocusOffUntil;
        mProfile.focusFilter = mBinding.focusPriority.isChecked()
            ? CalendarProfile.FOCUS_PRIORITY : CalendarProfile.FOCUS_ALARMS_ONLY;

        mProfile.taskerEnabled = mBinding.taskerSwitch.isChecked();
        mProfile.taskerOffUntil = mProfile.taskerEnabled ? 0 : mTaskerOffUntil;
        mProfile.taskerTask = mTaskerTask;
        mProfile.taskerWhen = taskerWhenFromChips();
        mProfile.taskerOnSnooze = mBinding.taskerOnSnoozeSwitch.isChecked();
        mProfile.taskerOnSnoozeRing = mBinding.taskerOnSnoozeRingSwitch.isChecked();

        // A calendar alarm is always dismissed with its Dismiss button; there is no slider.
        mProfile.dismissMethod = CalendarProfile.DISMISS_METHOD_BUTTON;
        return true;
    }

    /**
     * Saves {@link #mProfile} in the background and brings its alarms up to date.
     *
     * @param close  close the screen (Save), or stay (Save and share)
     * @param then   runs on the main thread once it is saved, or {@code null}
     */
    private void persist(boolean close, @Nullable Runnable then) {
        final Context appContext = getApplicationContext();
        final boolean wasOff = mProfile.id != CalendarProfile.INVALID_ID && !mOpenedEnabled;
        if (wasOff && mProfile.enabled) {
            // Switched on here: what started while it was off doesn't ring late, and a pause
            // ended early.
            final CalendarProfile paused = new CalendarProfile();
            paused.id = mProfile.id;
            paused.name = mProfile.name;
            paused.calendarName = mProfile.calendarName;
            paused.enabled = false;
            paused.offUntil = mProfile.offUntil;
            CalendarAlarmSync.EXECUTOR.execute(() -> CalendarProfilePause.recordManualResume(appContext, paused));
        }
        final CalendarProfile profile = mProfile;
        final boolean isNew = mIsNew;
        final boolean openedEnabled = mOpenedEnabled;
        final long openedCalendarId = mOpenedCalendarId;
        if (close) {
            mFinishing = true;
        } else {
            // Saved: a later Save compares with what is stored now.
            mOpenedEnabled = profile.enabled;
            mOpenedCalendarId = profile.calendarId;
        }
        CalendarAlarmSync.EXECUTOR.execute(() -> {
            if (isNew) {
                profile.addProfile(appContext.getContentResolver());
            } else {
                // Read it again: the app may have changed it while this screen was open.
                final CalendarProfile current = CalendarProfile.getProfile(appContext.getContentResolver(), profile.id);
                if (current == null) {
                    // Deleted meanwhile.
                    return;
                }
                keepConcurrentChanges(profile, current, openedEnabled, openedCalendarId);
                profile.updateProfile(appContext.getContentResolver());
                if (!profile.enabled) {
                    // Switched off (or kept off) here: its ringing and snoozed alarms stop (#109).
                    AlarmStateManager.dismissAllForProfileOff(appContext, profile.id);
                }
            }
            CalendarAlarmSync.syncProfile(appContext, profile.id);
            CalendarAlarmWorker.ensureScheduled(appContext);
            if (then != null) {
                AppExecutors.getMainThread().post(then);
            }
        });
        if (close) {
            finish();
        }
    }

    /**
     * Share profile (#121): shares the saved profile. With changes not saved yet it asks first,
     * so the file never leaves out what the screen shows.
     */
    private void share() {
        if (mFinishing || !applyForm()) {
            return;
        }
        final CalendarProfile edited = mProfile;
        final boolean openedEnabled = mOpenedEnabled;
        final long openedCalendarId = mOpenedCalendarId;
        final android.content.ContentResolver resolver = getContentResolver();
        AppExecutors.getDiskIO().execute(() -> {
            final CalendarProfile stored = CalendarProfile.getProfile(resolver, edited.id);
            final boolean changed = stored != null
                && hasUnsavedChanges(edited, stored, openedEnabled, openedCalendarId);
            AppExecutors.getMainThread().post(() -> {
                if (stored == null || mBinding == null || isFinishing() || isDestroyed()) {
                    return;
                }
                if (!changed) {
                    mShare.share(stored);
                    return;
                }
                new MaterialAlertDialogBuilder(this)
                    .setMessage(R.string.profile_share_unsaved)
                    .setPositiveButton(R.string.profile_share_save_and_share,
                        (dialog, which) -> persist(false, () -> {
                            if (!isFinishing() && !isDestroyed()) {
                                mShare.share(mProfile);
                            }
                        }))
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
            });
        });
    }

    /**
     * @return {@code true} if the form holds changes that are not stored: everything the screen
     * edits, except what the app may change meanwhile without the user (see
     * {@link #keepConcurrentChanges})
     */
    @VisibleForTesting
    static boolean hasUnsavedChanges(CalendarProfile edited, CalendarProfile stored, boolean openedEnabled,
            long openedCalendarId) {
        final android.content.ContentValues form = edited.createContentValues();
        final android.content.ContentValues saved = stored.createContentValues();
        final java.util.List<String> ignored = new java.util.ArrayList<>(java.util.List.of(
            CalendarProfile.SILENT_UNTIL, CalendarProfile.SORT_ORDER, CalendarProfile.DELETED_AT,
            CalendarProfile.CREATED_AT, CalendarProfile.UPDATED_AT));
        if (edited.enabled == openedEnabled) {
            ignored.add(CalendarProfile.ENABLED);
            ignored.add(CalendarProfile.OFF_UNTIL);
        }
        if (edited.calendarId == openedCalendarId) {
            ignored.add(CalendarProfile.CALENDAR_ID);
            ignored.add(CalendarProfile.ACCOUNT_NAME);
            ignored.add(CalendarProfile.CALENDAR_NAME);
        }
        for (String key : ignored) {
            form.remove(key);
            saved.remove(key);
        }
        return !form.equals(saved);
    }

    /**
     * Keeps what the app changed while the screen was open: the screen's copy only wins for what
     * the user changed here (issue #19).
     *
     * <ul>
     *   <li>On/off and the pause end: the stored values, unless the user flipped the switch.
     *       A pause may have ended, or the widget may have paused the profile.</li>
     *   <li>The calendar: the stored one, unless the user picked another. The calendar check moves
     *       a profile to its calendar's new id or name.</li>
     *   <li>Order in the list and the dates: always the stored ones; the screen doesn't edit them.</li>
     * </ul>
     *
     * @param edited the screen's copy with the form's values, changed in place
     * @param current the profile as stored now
     * @param openedEnabled whether the profile was on when the screen read it
     * @param openedCalendarId the profile's calendar when the screen read it
     */
    static void keepConcurrentChanges(CalendarProfile edited, CalendarProfile current, boolean openedEnabled,
            long openedCalendarId) {
        if (edited.enabled == openedEnabled) {
            edited.enabled = current.enabled;
            edited.offUntil = current.offUntil;
        }
        // The bell on the profile card sets the silence; this screen never changes it.
        edited.silentUntil = current.silentUntil;
        if (edited.calendarId == openedCalendarId) {
            edited.calendarId = current.calendarId;
            edited.accountName = current.accountName;
            edited.calendarName = current.calendarName;
        }
        edited.sortOrder = current.sortOrder;
        edited.deletedAt = current.deletedAt;
        edited.createdAt = current.createdAt;
    }

    private void confirmDelete() {
        new MaterialAlertDialogBuilder(this)
            .setMessage(R.string.calendar_alarm_delete_confirm)
            .setPositiveButton(R.string.calendar_alarm_delete_profile, (dialog, which) -> {
                if (mFinishing) {
                    return;
                }
                mFinishing = true;
                final Context appContext = getApplicationContext();
                final long profileId = mProfile.id;
                // Moved to Settings > Deleted profiles right away, so it is gone from every list
                // even while a calendar check is still running. Its alarms are removed right after.
                AppExecutors.getDiskIO().execute(() -> {
                    CalendarProfile.markDeleted(appContext.getContentResolver(), profileId, System.currentTimeMillis());
                    AppExecutors.getMainThread().post(() -> {
                        CustomToast.show(appContext, appContext.getString(R.string.calendar_alarm_profile_deleted));
                        finish();
                    });
                    CalendarAlarmSync.EXECUTOR.execute(() -> {
                        CalendarAlarmSync.moveToDeleted(appContext, profileId);
                        CalendarAlarmWorker.ensureScheduled(appContext);
                    });
                });
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    /**
     * @return {@code true} if snoozing the end alarm extends the event: only with an alarm at the
     * end, with snooze, and not for an Outlook calendar
     */
    private boolean extendsOnSnooze() {
        return mBinding.extendOnSnoozeSwitch.isChecked() && !mCalendarIsOutlook
            && mBinding.ringAtEndSwitch.isChecked() && mBinding.snoozeSwitch.isChecked();
    }

    /**
     * @return {@code true} if snoozing the alarm at the start moves the event's start: only with
     *     an alarm at or before the start, with snooze, and not for an Outlook calendar
     */
    private boolean movesStartOnSnooze() {
        return mBinding.moveStartOnSnoozeSwitch.isChecked() && !mCalendarIsOutlook && startRings()
            && mBinding.snoozeSwitch.isChecked();
    }

    private boolean startRings() {
        return mBinding.ringAtStartSwitch.isChecked() || mBinding.offsetSwitch.isChecked();
    }

    private void updateMoveStartVisibility() {
        final boolean shown = startRings() && mBinding.snoozeSwitch.isChecked();
        mBinding.moveStartOnSnoozeSwitch.setVisibility(shown ? VISIBLE : GONE);
        // Outlook events are never changed: grayed out, and the hint says why.
        if (mCalendarIsOutlook) {
            mBinding.moveStartOnSnoozeSwitch.setChecked(false);
        }
        mBinding.moveStartOnSnoozeSwitch.setEnabled(!mCalendarIsOutlook);
        mBinding.moveStartOnSnoozeHint.setText(mCalendarIsOutlook
            ? R.string.calendar_alarm_extend_outlook : R.string.calendar_alarm_move_start_hint);
        mBinding.moveStartOnSnoozeHint.setVisibility(shown ? VISIBLE : GONE);
        updateTaskerChips();
        updateAllDayNotes();
    }

    private void updateExtendOnSnoozeVisibility() {
        final boolean shown = mBinding.ringAtEndSwitch.isChecked() && mBinding.snoozeSwitch.isChecked();
        mBinding.extendOnSnoozeSwitch.setVisibility(shown ? VISIBLE : GONE);
        updateAllDayNotes();
        // Outlook events are never changed: the option is grayed out and says why.
        if (mCalendarIsOutlook) {
            mBinding.extendOnSnoozeSwitch.setChecked(false);
        }
        // Extending and ringing before the end exclude each other: the one that is on grays out
        // the other, which says why (issue #2). Moving the start on snooze turns ringing before
        // the end off too: a moved start would leave it at a time that no longer fits.
        final boolean extending = extendsOnSnooze();
        final boolean moving = movesStartOnSnooze();
        if ((extending || moving) && mBinding.ringBeforeEndSwitch.isChecked()) {
            mBinding.ringBeforeEndSwitch.setChecked(false);
        }
        final boolean beforeEnd = mBinding.ringBeforeEndSwitch.isChecked() && !extending && !moving;
        mBinding.extendOnSnoozeSwitch.setEnabled(!mCalendarIsOutlook && !beforeEnd);
        mBinding.extendOnSnoozeOutlookNote.setVisibility(shown && mCalendarIsOutlook ? VISIBLE : GONE);
        mBinding.extendOnSnoozeBeforeEndNote.setVisibility(shown && !mCalendarIsOutlook && beforeEnd ? VISIBLE : GONE);
        mBinding.ringBeforeEndSwitch.setEnabled(!extending && !moving);
        mBinding.ringBeforeEndExtendNote.setText(moving && !extending
            ? R.string.calendar_alarm_ring_before_end_not_with_move_start
            : R.string.calendar_alarm_ring_before_end_not_with_extend);
        mBinding.ringBeforeEndExtendNote.setVisibility(extending || moving ? VISIBLE : GONE);
        mBinding.ringBeforeEndFields.setVisibility(beforeEnd ? VISIBLE : GONE);
        updateTaskerChips();
    }

    // Task list

    /** The Task list section: switch, the list, the alarms that show it. */
    private void bindTaskList(boolean fillInputs) {
        if (fillInputs) {
            mBinding.taskListSwitch.setChecked(mProfile.isTaskListOn(System.currentTimeMillis()));
            final int when = mProfile.taskListWhen;
            mBinding.taskListWhenBeforeStart.setChecked((when & CalendarTasker.WHEN_BEFORE_START) != 0);
            mBinding.taskListWhenStart.setChecked((when & CalendarTasker.WHEN_START) != 0);
            mBinding.taskListWhenBeforeEnd.setChecked((when & CalendarTasker.WHEN_BEFORE_END) != 0);
            mBinding.taskListWhenEnd.setChecked((when & CalendarTasker.WHEN_END) != 0);
        }
        mBinding.taskListSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (checked) {
                mTaskListOffUntil = 0;
                // Switched on without a chosen alarm: the start, which every profile can ring at.
                if (taskListWhenFromChips() == 0 && mBinding.taskListWhenStart.isEnabled()) {
                    mBinding.taskListWhenStart.setChecked(true);
                }
            }
            updateTaskListFields();
        });
        // A long press switches it off until a set time.
        mBinding.taskListSwitch.setOnLongClickListener(v -> {
            if (!mBinding.taskListSwitch.isEnabled()) {
                return false;
            }
            mTaskListSheet = CalendarPauseSheet.showTaskList(this, getSupportFragmentManager(), mTaskListOffUntil, end -> {
                mBinding.taskListSwitch.setChecked(false);
                mTaskListOffUntil = end;
                updateTaskListFields();
            });
            return true;
        });
        mBinding.taskListButton.setOnClickListener(v -> pickTaskList());
        mBinding.taskListOverlayButton.setOnClickListener(v -> startSafely(
            CalendarTaskList.createOverlaySettingsIntent(this)));
        mBinding.taskListSwitch.setEnabled(!mDeletedView);
        bindTaskListName();
        updateTaskListFields();
    }

    private void bindTaskListName() {
        if (mBinding == null) {
            return;
        }
        final TaskLists.TaskList list =
            TaskLists.get(this, mTaskListId);
        mBinding.taskListButton.setText(list == null
            ? getString(R.string.task_list_pick) : getString(R.string.task_list_button, list.name()));
    }

    /** The lists of Settings > Task lists to pick from, and a way there to make or change one. */
    private void pickTaskList() {
        final List<TaskLists.TaskList> lists =
            TaskLists.getAll(this);
        final String[] names = new String[lists.size()];
        int checked = -1;
        for (int i = 0; i < lists.size(); i++) {
            names[i] = lists.get(i).name();
            if (lists.get(i).id() == mTaskListId) {
                checked = i;
            }
        }
        new MaterialAlertDialogBuilder(this)
            .setTitle(R.string.task_list_pick_title)
            .setSingleChoiceItems(names, checked, (dialog, which) -> {
                mTaskListId = lists.get(which).id();
                bindTaskListName();
                dialog.dismiss();
            })
            .setNeutralButton(R.string.task_list_manage, (dialog, which) -> startActivity(
                new Intent(this, SettingsActivity.class)
                    .putExtra(SettingsActivity.EXTRA_OPEN_TASK_LISTS, true)))
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private void updateTaskListFields() {
        final boolean on = mBinding.taskListSwitch.isChecked();
        mBinding.taskListFields.setVisibility(on ? VISIBLE : GONE);
        showOffUntil(mBinding.taskListOffUntil, on, mTaskListOffUntil);
        updateTaskListOverlay();
    }

    /** Without "Display over other apps" a note says the list only pops up over the lock screen. */
    private void updateTaskListOverlay() {
        if (mBinding == null) {
            return;
        }
        mBinding.taskListOverlayFields.setVisibility(mBinding.taskListSwitch.isChecked()
            && !android.provider.Settings.canDrawOverlays(this) ? VISIBLE : GONE);
    }

    private int taskListWhenFromChips() {
        int when = 0;
        if (mBinding.taskListWhenBeforeStart.isChecked()) {
            when |= CalendarTasker.WHEN_BEFORE_START;
        }
        if (mBinding.taskListWhenStart.isChecked()) {
            when |= CalendarTasker.WHEN_START;
        }
        if (mBinding.taskListWhenBeforeEnd.isChecked()) {
            when |= CalendarTasker.WHEN_BEFORE_END;
        }
        if (mBinding.taskListWhenEnd.isChecked()) {
            when |= CalendarTasker.WHEN_END;
        }
        return when;
    }

    // Focus (#112)

    /** The Focus section: switch with "Off until", what gets through, Do Not Disturb access. */
    private void bindFocus(boolean fillInputs) {
        if (fillInputs) {
            mBinding.focusSwitch.setChecked(mProfile.isFocusOn(System.currentTimeMillis()));
            final boolean priority = mProfile.focusFilter == CalendarProfile.FOCUS_PRIORITY;
            mBinding.focusPriority.setChecked(priority);
            mBinding.focusAlarmsOnly.setChecked(!priority);
        }
        mBinding.focusSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (checked) {
                // Switched on by hand: no "Off until" any more.
                mFocusOffUntil = 0;
            }
            updateFocusFields();
        });
        // Like every switch: a long press turns it off until a set time.
        mBinding.focusSwitch.setOnLongClickListener(v -> {
            if (!mBinding.focusSwitch.isEnabled()) {
                return false;
            }
            mFocusSheet = CalendarPauseSheet.showFocus(this, getSupportFragmentManager(), mFocusOffUntil, end -> {
                mBinding.focusSwitch.setChecked(false);
                mFocusOffUntil = end;
                updateFocusFields();
            });
            return true;
        });
        mBinding.focusAccessButton.setOnClickListener(v -> {
            try {
                startActivity(CalendarFocus.createAccessIntent());
            } catch (android.content.ActivityNotFoundException e) {
                LogUtils.e("CalendarProfileEditActivity: no Do Not Disturb access screen", e);
                CustomToast.showLong(this, getString(R.string.focus_no_access));
            }
        });
        updateFocusFields();
    }

    /** Fields while the switch is on, the access note while access is missing, "Off until" while paused. */
    private void updateFocusFields() {
        if (mBinding == null) {
            return;
        }
        final boolean on = mBinding.focusSwitch.isChecked();
        mBinding.focusFields.setVisibility(on ? VISIBLE : GONE);
        mBinding.focusAccessFields.setVisibility(on && !CalendarFocus.hasAccess(this) ? VISIBLE : GONE);
        showOffUntil(mBinding.focusOffUntil, on, mFocusOffUntil);
    }

    /**
     * The "Off until ..." line under a switch of this screen: shown while the switch is off with
     * an end still to come.
     */
    private void showOffUntil(android.widget.TextView line, boolean on, long offUntil) {
        final boolean paused = !on && offUntil > System.currentTimeMillis();
        line.setVisibility(paused ? VISIBLE : GONE);
        if (paused) {
            line.setText(getString(R.string.calendar_pause_off_until, CalendarProfilePause.formatEnd(this, offUntil)));
        }
    }

    // Tasker (#77)

    /** The Tasker section: switch, task, the alarms that start it, snooze options. */
    private void bindTasker(boolean fillInputs) {
        mBinding.taskerIntro.setText(androidx.core.text.HtmlCompat.fromHtml(getString(R.string.tasker_intro),
            androidx.core.text.HtmlCompat.FROM_HTML_MODE_COMPACT));
        mBinding.taskerIntro.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
        if (fillInputs) {
            mBinding.taskerSwitch.setChecked(mProfile.isTaskerOn(System.currentTimeMillis()));
            mBinding.taskerOnSnoozeSwitch.setChecked(mProfile.taskerOnSnooze);
            mBinding.taskerOnSnoozeRingSwitch.setChecked(mProfile.taskerOnSnoozeRing);
            mBinding.taskerWhenBeforeStart.setChecked((mProfile.taskerWhen & CalendarTasker.WHEN_BEFORE_START) != 0);
            mBinding.taskerWhenStart.setChecked((mProfile.taskerWhen & CalendarTasker.WHEN_START) != 0);
            mBinding.taskerWhenBeforeEnd.setChecked((mProfile.taskerWhen & CalendarTasker.WHEN_BEFORE_END) != 0);
            mBinding.taskerWhenEnd.setChecked((mProfile.taskerWhen & CalendarTasker.WHEN_END) != 0);
        }
        mBinding.taskerSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (checked) {
                // Switched on by hand: no "Off until" any more.
                mTaskerOffUntil = 0;
                if (!TaskerBridge.hasPermission(this)) {
                    mTaskerPermissionLauncher.launch(TaskerBridge.PERMISSION_RUN_TASKS);
                }
            }
            updateTaskerFields();
            updateTaskerStatus();
        });
        // Like every switch: a long press turns it off until a set time.
        mBinding.taskerSwitch.setOnLongClickListener(v -> {
            if (!mBinding.taskerSwitch.isEnabled()) {
                return false;
            }
            mTaskerSheet = CalendarPauseSheet.showTasker(this, getSupportFragmentManager(), mTaskerOffUntil, end -> {
                mBinding.taskerSwitch.setChecked(false);
                mTaskerOffUntil = end;
                updateTaskerFields();
            });
            return true;
        });
        mBinding.taskerTaskButton.setOnClickListener(v -> pickTaskerTask());
        bindTaskerTask();
        updateTaskerFields();
        updateTaskerChips();
        updateTaskerStatus();
    }

    private void bindTaskerTask() {
        mBinding.taskerTaskButton.setText(mTaskerTask.isEmpty()
            ? getString(R.string.tasker_pick_task) : getString(R.string.tasker_task_button, mTaskerTask));
    }

    private void pickTaskerTask() {
        try {
            mTaskerPickLauncher.launch(TaskerBridge.createPickIntent(this));
        } catch (android.content.ActivityNotFoundException | SecurityException e) {
            CustomToast.showLong(this, getString(R.string.tasker_pick_failed));
        }
    }

    /** The task's fields show while the switch is on; "Off until" while it is off with an end. */
    private void updateTaskerFields() {
        final boolean on = mBinding.taskerSwitch.isChecked();
        mBinding.taskerFields.setVisibility(on && mBinding.taskerSwitch.isEnabled() ? VISIBLE : GONE);
        showOffUntil(mBinding.taskerOffUntil, on, mTaskerOffUntil);
    }

    /** Only the alarms switched on under Timing can start the task: the others are grayed out. */
    private void updateTaskerChips() {
        if (mBinding == null) {
            return;
        }
        final boolean offset = mBinding.offsetSwitch.isChecked();
        mBinding.taskerWhenBeforeStart.setEnabled(offset);
        // An all-day event rings once, at its all-day time, which counts as its start.
        mBinding.taskerWhenStart.setEnabled(mBinding.ringAtStartSwitch.isChecked() || mBinding.allDaySwitch.isChecked());
        mBinding.taskerWhenBeforeEnd.setEnabled(mBinding.ringBeforeEndSwitch.isChecked()
            && mBinding.ringBeforeEndSwitch.isEnabled());
        mBinding.taskerWhenEnd.setEnabled(mBinding.ringAtEndSwitch.isChecked());
        // The task list follows the same alarms.
        mBinding.taskListWhenBeforeStart.setEnabled(mBinding.taskerWhenBeforeStart.isEnabled());
        mBinding.taskListWhenStart.setEnabled(mBinding.taskerWhenStart.isEnabled());
        mBinding.taskListWhenBeforeEnd.setEnabled(mBinding.taskerWhenBeforeEnd.isEnabled());
        mBinding.taskListWhenEnd.setEnabled(mBinding.taskerWhenEnd.isEnabled());
    }

    /** @return the bits of the chips that can be picked now, see {@link #updateTaskerChips()} */
    private int enabledTaskerChips() {
        return (mBinding.taskerWhenBeforeStart.isEnabled() ? CalendarTasker.WHEN_BEFORE_START : 0)
            | (mBinding.taskerWhenStart.isEnabled() ? CalendarTasker.WHEN_START : 0)
            | (mBinding.taskerWhenBeforeEnd.isEnabled() ? CalendarTasker.WHEN_BEFORE_END : 0)
            | (mBinding.taskerWhenEnd.isEnabled() ? CalendarTasker.WHEN_END : 0);
    }

    private int taskerWhenFromChips() {
        int when = 0;
        if (mBinding.taskerWhenBeforeStart.isChecked()) {
            when |= CalendarTasker.WHEN_BEFORE_START;
        }
        if (mBinding.taskerWhenStart.isChecked()) {
            when |= CalendarTasker.WHEN_START;
        }
        if (mBinding.taskerWhenBeforeEnd.isChecked()) {
            when |= CalendarTasker.WHEN_BEFORE_END;
        }
        if (mBinding.taskerWhenEnd.isChecked()) {
            when |= CalendarTasker.WHEN_END;
        }
        return when;
    }

    /**
     * Without Tasker the switch is grayed out and a note links to Tasker's website. With Tasker,
     * while the switch is on, a note says what still blocks it, with a button that helps.
     */
    private void updateTaskerStatus() {
        final Context appContext = getApplicationContext();
        AppExecutors.getDiskIO().execute(() -> {
            final TaskerBridge.Status status = TaskerBridge.status(appContext);
            AppExecutors.getMainThread().post(() -> showTaskerStatus(status));
        });
    }

    private void showTaskerStatus(TaskerBridge.Status status) {
        if (mBinding == null || isFinishing()) {
            return;
        }
        final boolean installed = status != TaskerBridge.Status.NOT_INSTALLED;
        mBinding.taskerSwitch.setEnabled(installed && !mDeletedView);
        updateTaskerFields();
        final boolean show = !installed || (status != TaskerBridge.Status.OK && mBinding.taskerSwitch.isChecked());
        mBinding.taskerStatusFields.setVisibility(show ? VISIBLE : GONE);
        if (!show) {
            return;
        }
        final int text;
        final int button;
        final Runnable action;
        switch (status) {
            case NOT_INSTALLED -> {
                text = R.string.tasker_missing;
                button = R.string.tasker_button_website;
                action = () -> startSafely(TaskerBridge.createWebsiteIntent());
            }
            case NO_PERMISSION -> {
                text = TaskerBridge.describe(status);
                button = R.string.tasker_button_allow;
                action = () -> mTaskerPermissionLauncher.launch(TaskerBridge.PERMISSION_RUN_TASKS);
            }
            case TASKER_OFF -> {
                text = TaskerBridge.describe(status);
                button = R.string.tasker_button_open;
                action = () -> {
                    final String pkg = TaskerBridge.installedPackage(this);
                    final Intent open = pkg == null ? null : getPackageManager().getLaunchIntentForPackage(pkg);
                    if (open != null) {
                        startSafely(open);
                    }
                };
            }
            default -> {
                text = TaskerBridge.describe(status);
                button = R.string.tasker_button_settings;
                action = () -> startSafely(TaskerBridge.createAccessSettingsIntent(this));
            }
        }
        mBinding.taskerStatusText.setText(text);
        mBinding.taskerStatusButton.setText(button);
        mBinding.taskerStatusButton.setOnClickListener(v -> action.run());
        mBinding.taskerStatusButton.setEnabled(!mDeletedView || status == TaskerBridge.Status.NOT_INSTALLED);
    }

    private void startSafely(Intent intent) {
        try {
            startActivity(intent);
        } catch (android.content.ActivityNotFoundException | SecurityException e) {
            CustomToast.showLong(this, getString(R.string.tasker_open_failed));
        }
    }

    /**
     * @return the number, 0 for an empty field, or {@code null} if the text is not a number
     */
    @Nullable
    private static Integer parseOptionalNumber(@Nullable Editable text) {
        final String value = textOf(text).trim();
        if (value.isEmpty()) {
            return 0;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String textOf(@Nullable Editable text) {
        return text == null ? "" : text.toString();
    }
}
