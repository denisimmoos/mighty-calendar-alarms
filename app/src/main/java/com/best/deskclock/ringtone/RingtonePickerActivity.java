/*
 * Copyright (C) 2016 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.ringtone;

import static android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION;
import static android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION;
import static android.media.RingtoneManager.TYPE_ALARM;
import static androidx.core.util.TypedValueCompat.dpToPx;
import static com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences;
import static com.best.deskclock.settings.PreferencesDefaultValues.AMOLED_DARK_MODE;

import android.app.Dialog;
import android.content.ContentResolver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.media.AudioManager;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Bundle;
import android.util.DisplayMetrics;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.VisibleForTesting;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.coordinatorlayout.widget.CoordinatorLayout;
import androidx.core.graphics.Insets;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentManager;
import androidx.loader.app.LoaderManager;
import androidx.loader.content.Loader;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.SimpleItemAnimator;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.data.CustomRingtone;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.databinding.DialogProgressBinding;
import com.best.deskclock.databinding.RingtoneAddButtonBinding;
import com.best.deskclock.databinding.RingtonePickerBinding;
import com.best.deskclock.mighty.calendar.CalendarAlarmSync;
import com.best.deskclock.provider.Alarm;
import com.best.deskclock.uicomponents.CollapsingToolbarBaseActivity;
import com.best.deskclock.uicomponents.CustomDialog;
import com.best.deskclock.utils.InsetsUtils;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.RingtoneUtils;
import com.best.deskclock.utils.SdkUtils;
import com.best.deskclock.utils.ThemeUtils;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.List;
import java.util.Objects;

/**
 * This activity presents a set of ringtones from which the user may select one. The set includes:
 * <ul>
 *     <li>system ringtones from the Android framework</li>
 *     <li>a ringtone representing pure silence</li>
 *     <li>a ringtone representing a default ringtone</li>
 *     <li>user-selected audio files available as ringtones</li>
 * </ul>
 */
public class RingtonePickerActivity extends CollapsingToolbarBaseActivity
    implements LoaderManager.LoaderCallbacks<List<RingtoneAdapter.RingtoneItem>> {

    /**
     * Key to an extra that defines resource id to the title of this activity.
     */
    private static final String EXTRA_TITLE = "extra_title";

    /**
     * Key to an extra that identifies the selected ringtone.
     */
    private static final String EXTRA_RINGTONE_URI = "extra_ringtone_uri";

    /**
     * Key to an extra that defines the uri representing the default ringtone.
     */
    private static final String EXTRA_DEFAULT_RINGTONE_URI = "extra_default_ringtone_uri";

    /**
     * Key to an extra that defines the name of the default ringtone.
     */
    private static final String EXTRA_DEFAULT_RINGTONE_NAME = "extra_default_ringtone_name";

    /**
     * Extra key used to indicate that the ringtone picker should only return the selected URI
     * as an activity result, rather than automatically saving it to the data model.
     */
    public static final String EXTRA_RETURN_RESULT_ONLY = "extra_return_result_only";

    /** Whether the profile has no sound of its own: it uses the app's default alarm sound. */
    private static final String EXTRA_FOLLOWS_DEFAULT = "extra_follows_default";

    /** Instance state: {@link #mChosen}. */
    private static final String STATE_KEY_CHOSEN = "extra_is_chosen";

    /** Instance state: {@link #mImportId}. */
    private static final String STATE_KEY_IMPORT = "extra_import_id";

    private static final int PROGRESS_DELAY_MS = 300;

    /**
     * Key to an instance state value indicating if the selected ringtone is currently playing.
     */
    private static final String STATE_KEY_PLAYING = "extra_is_playing";

    /**
     * Stores the set of ItemHolders that wrap the selectable ringtones.
     */
    private RingtoneAdapter mRingtoneAdapter;

    /**
     * The title of the default ringtone.
     */
    private String mDefaultRingtoneTitle;

    /**
     * The uri of the default ringtone.
     */
    private Uri mDefaultRingtoneUri;

    /**
     * The uri of the ringtone to select after data is loaded.
     */
    private Uri mSelectedRingtoneUri;

    /**
     * {@code true} indicates the {@link #mSelectedRingtoneUri} must be played after data load.
     */
    private boolean mIsPlaying;

    /**
     * Identifies the title of the ringtone picker activity that appears in the action bar.
     */
    private int mTitleResourceId;

    private boolean mReturnResultOnly;

    /** Whether the user chose a sound here; without a choice, no result is returned. */
    private boolean mChosen;

    /** The {@link SoundImport} this screen waits for, 0 if none. */
    private long mImportId;

    private RingtonePickerBinding mRingtonePickerBinding;
    private RingtoneAddButtonBinding mAddButtonBinding;
    private DialogProgressBinding mDialogProgressBinding;

    private FragmentManager mFragmentManager;
    private DisplayMetrics mDisplayMetrics;
    private AlertDialog mProgressDialog;

    /**
     * Callback for getting the result from Activity
     */
    private final ActivityResultLauncher<Intent> getActivityOnClick = registerForActivityResult(
        new ActivityResultContracts.StartActivityForResult(), (result) -> {
            if (result.getResultCode() != RESULT_OK) {
                return;
            }

            Intent intent = result.getData();
            final Uri uri = intent == null ? null : intent.getData();
            if (uri == null) {
                return;
            }

            // Bail if the permission to read (playback) the audio at the uri was not granted.
            final int flags = intent.getFlags() & FLAG_GRANT_READ_URI_PERMISSION;
            if (flags != FLAG_GRANT_READ_URI_PERMISSION) {
                return;
            }

            // Start a task to fetch the display name of the audio content and add the custom ringtone.
            startImport(uri, false);
        });

    /**
     * Callback for getting the result from Activity
     */
    private final ActivityResultLauncher<Intent> getActivityOnLongClick = registerForActivityResult(
        new ActivityResultContracts.StartActivityForResult(), (result) -> {
            if (result.getResultCode() != RESULT_OK) {
                return;
            }

            Intent intent = result.getData();
            final Uri treeUri = intent == null ? null : intent.getData();
            if (treeUri == null) {
                return;
            }

            // Take persistent permission
            getContentResolver().takePersistableUriPermission(
                treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION
            );

            // Start a task to fetch the display name of the audio content and add the custom ringtone.
            startImport(treeUri, true);
        });

    /**
     * @return an intent that launches the ringtone picker for a calendar alarm profile. The picked
     * ringtone is only returned as a result, and only if the user chose one.
     *
     * @param currentRingtone the profile's sound, {@code null} for the app's default alarm sound
     */
    public static Intent createCalendarProfileRingtonePickerIntent(Context context, Uri currentRingtone) {
        final Uri defaultUri = RingtoneManager.getDefaultUri(TYPE_ALARM);
        return new Intent(context, RingtonePickerActivity.class)
            .putExtra(EXTRA_TITLE, R.string.alarm_sound)
            .putExtra(EXTRA_RINGTONE_URI, currentRingtone != null ? currentRingtone
                : DataModel.getDataModel().getAlarmRingtoneUriFromSettings())
            .putExtra(EXTRA_FOLLOWS_DEFAULT, currentRingtone == null)
            .putExtra(EXTRA_DEFAULT_RINGTONE_URI, defaultUri)
            .putExtra(EXTRA_DEFAULT_RINGTONE_NAME, R.string.default_alarm_ringtone_title)
            .putExtra(EXTRA_RETURN_RESULT_ONLY, true);
    }

    /**
     * @return an intent that launches the ringtone picker to edit the ringtone of all timers
     */
    public static Intent createTimerRingtonePickerIntent(Context context) {
        final DataModel dataModel = DataModel.getDataModel();
        return new Intent(context, RingtonePickerActivity.class)
            .putExtra(EXTRA_TITLE, R.string.timer_sound)
            .putExtra(EXTRA_RINGTONE_URI, dataModel.getTimerRingtoneUri())
            .putExtra(EXTRA_DEFAULT_RINGTONE_URI, dataModel.getDefaultTimerRingtoneUri())
            .putExtra(EXTRA_DEFAULT_RINGTONE_NAME, R.string.default_timer_ringtone_title);
    }

    /**
     * @return an intent that launches the ringtone picker to edit the ringtone of all alarms in the settings
     */
    public static Intent createAlarmRingtonePickerIntentForSettings(Context context) {
        final DataModel dataModel = DataModel.getDataModel();
        return new Intent(context, RingtonePickerActivity.class)
            .putExtra(EXTRA_TITLE, R.string.default_alarm_ringtone_title)
            .putExtra(EXTRA_RINGTONE_URI, dataModel.getAlarmRingtoneUriFromSettings())
            .putExtra(EXTRA_DEFAULT_RINGTONE_URI, dataModel.getDefaultAlarmRingtoneUriFromSettings())
            .putExtra(EXTRA_DEFAULT_RINGTONE_NAME, R.string.default_alarm_ringtone_title);
    }

    @Override
    protected String getActivityTitle() {
        return getString(R.string.alarm_sound);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        mRingtonePickerBinding = RingtonePickerBinding.inflate(getLayoutInflater(), mBaseBinding.contentFrame);

        SharedPreferences prefs = getDefaultSharedPreferences(this);
        mDisplayMetrics = getResources().getDisplayMetrics();
        mFragmentManager = getSupportFragmentManager();

        // To manually manage insets
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);

        setVolumeControlStream(AudioManager.STREAM_ALARM);

        final Context context = getApplicationContext();
        final Intent intent = getIntent();

        if (savedInstanceState != null) {
            mIsPlaying = savedInstanceState.getBoolean(STATE_KEY_PLAYING);
            mChosen = savedInstanceState.getBoolean(STATE_KEY_CHOSEN);
            final long importId = savedInstanceState.getLong(STATE_KEY_IMPORT);
            mImportId = SoundImport.isCurrent(importId) ? importId : 0;
            mSelectedRingtoneUri = SdkUtils.isAtLeastAndroid13()
                ? savedInstanceState.getParcelable(EXTRA_RINGTONE_URI, Uri.class)
                : savedInstanceState.getParcelable(EXTRA_RINGTONE_URI);
        }

        if (mSelectedRingtoneUri == null) {
            mSelectedRingtoneUri = SdkUtils.isAtLeastAndroid13()
                ? intent.getParcelableExtra(EXTRA_RINGTONE_URI, Uri.class)
                : intent.getParcelableExtra(EXTRA_RINGTONE_URI);
        }

        mReturnResultOnly = intent.getBooleanExtra(EXTRA_RETURN_RESULT_ONLY, false);

        mDefaultRingtoneUri = SdkUtils.isAtLeastAndroid13()
            ? intent.getParcelableExtra(EXTRA_DEFAULT_RINGTONE_URI, Uri.class)
            : intent.getParcelableExtra(EXTRA_DEFAULT_RINGTONE_URI);
        final int defaultRingtoneTitleId = intent.getIntExtra(EXTRA_DEFAULT_RINGTONE_NAME, 0);
        mDefaultRingtoneTitle = getString(defaultRingtoneTitleId);

        mTitleResourceId = intent.getIntExtra(EXTRA_TITLE, 0);
        setTitle(getString(mTitleResourceId));

        mRingtonePickerBinding.ringtoneContent.setLayoutManager(new LinearLayoutManager(context));

        mAddButtonBinding = RingtoneAddButtonBinding.inflate(getLayoutInflater(), mBaseBinding.coordinatorLayout, true);

        mAddButtonBinding.addRingtoneButton.setOnClickListener(v -> {
            stopPlayingRingtone(getSelectedRingtoneHolder(), false);
            getActivityOnClick.launch(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addFlags(FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("audio/*"));
        });

        mAddButtonBinding.addRingtoneButton.setOnLongClickListener(v -> {
            stopPlayingRingtone(getSelectedRingtoneHolder(), false);
            getActivityOnLongClick.launch(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                .addFlags(FLAG_GRANT_READ_URI_PERMISSION | FLAG_GRANT_PERSISTABLE_URI_PERMISSION));

            return true;
        });

        mDialogProgressBinding = DialogProgressBinding.inflate(getLayoutInflater());
        mDialogProgressBinding.dialogProgressText.setTypeface(ThemeUtils.loadFont(SettingsDAO.getGeneralFont(prefs)));

        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(this)
            .setView(mDialogProgressBinding.getRoot())
            // Leaving it ends the waiting, for a file that never comes.
            .setOnCancelListener(dialog -> {
                SoundImport.cancel(mImportId);
                mImportId = 0;
            });

        mProgressDialog = builder.create();
        mProgressDialog.setCanceledOnTouchOutside(false);

        applyWindowInsets();

        String generalFontPath = SettingsDAO.getGeneralFont(prefs);
        boolean isAmoledDarkMode = AMOLED_DARK_MODE.equals(SettingsDAO.getDarkMode(prefs));
        Typeface generalTypeface = ThemeUtils.loadFont(generalFontPath);

        mDialogProgressBinding.dialogProgressText.setTypeface(generalTypeface);

        mRingtoneAdapter = new RingtoneAdapter(this, generalTypeface, isAmoledDarkMode,
            new RingtoneAdapter.OnRingtoneClickListener() {

            @Override
            public void onRingtoneClick(RingtoneHolder newSelection) {
                mChosen = true;
                final RingtoneHolder oldSelection = getSelectedRingtoneHolder();

                if (oldSelection == newSelection) {
                    if (newSelection.isPlaying()) {
                        stopPlayingRingtone(newSelection, false);
                    } else {
                        startPlayingRingtone(newSelection);
                    }
                } else {
                    stopPlayingRingtone(oldSelection, true);
                    startPlayingRingtone(newSelection);
                }
            }

            @Override
            public void onRemoveRingtoneClick(RingtoneHolder toRemove) {
                ConfirmRemoveCustomRingtoneDialogFragment.show(mFragmentManager, toRemove.getUri());
            }
        });

        mRingtonePickerBinding.ringtoneContent.setAdapter(mRingtoneAdapter);

        RecyclerView.ItemAnimator animator = mRingtonePickerBinding.ringtoneContent.getItemAnimator();
        if (animator instanceof SimpleItemAnimator) {
            // Disable flash/blinking during updates (notifyItemChanged)
            ((SimpleItemAnimator) animator).setSupportsChangeAnimations(false);
        }

        LoaderManager.getInstance(this).initLoader(0, null, this);

        if (mImportId != 0) {
            showProgressSoon();
        }
        SoundImport.state().observe(this, this::onImportChanged);
    }

    @Override
    protected void onDestroy() {
        // Closed for good (not rotated): nobody waits for the import any more.
        if (isFinishing()) {
            SoundImport.cancel(mImportId);
        }
        mProgressDialog.dismiss();
        super.onDestroy();
    }

    @Override
    protected void onPause() {
        if (mSelectedRingtoneUri != null && !mReturnResultOnly) {
            if (mTitleResourceId == R.string.default_alarm_ringtone_title) {
                final Uri previous = DataModel.getDataModel().getAlarmRingtoneUriFromSettings();
                DataModel.getDataModel().setAlarmRingtoneUriFromSettings(mSelectedRingtoneUri);
                // Alarms already set from profiles with the default sound take the new one now,
                // not only at the next calendar check.
                if (!mSelectedRingtoneUri.equals(previous)) {
                    final android.content.Context appContext = getApplicationContext();
                    CalendarAlarmSync.EXECUTOR.execute(() ->
                        CalendarAlarmSync.syncAll(appContext));
                }
            } else {
                DataModel.getDataModel().setTimerRingtoneUri(mSelectedRingtoneUri);
            }
        }

        super.onPause();
    }

    @Override
    protected void onStop() {
        if (!isChangingConfigurations()) {
            stopPlayingRingtone(getSelectedRingtoneHolder(), false);
        }

        super.onStop();
    }

    @Override
    public void finish() {
        if (mReturnResultOnly && mChosen && mSelectedRingtoneUri != null) {
            Intent resultIntent = new Intent();
            resultIntent.putExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, mSelectedRingtoneUri);
            setResult(RESULT_OK, resultIntent);
        }
        super.finish();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);

        outState.putBoolean(STATE_KEY_PLAYING, mIsPlaying);
        outState.putBoolean(STATE_KEY_CHOSEN, mChosen);
        outState.putLong(STATE_KEY_IMPORT, mImportId);
        outState.putParcelable(EXTRA_RINGTONE_URI, mSelectedRingtoneUri);
    }

    @NonNull
    @Override
    public Loader<List<RingtoneAdapter.RingtoneItem>> onCreateLoader(int id, Bundle args) {
        return new RingtoneLoader(getApplicationContext(), mDefaultRingtoneUri, mDefaultRingtoneTitle);
    }

    @Override
    public void onLoadFinished(@NonNull Loader<List<RingtoneAdapter.RingtoneItem>> loader,
                               List<RingtoneAdapter.RingtoneItem> itemHolders) {

        // Update the adapter with fresh data.
        mRingtoneAdapter.setItems(itemHolders);

        // Attempt to select the requested ringtone.
        final RingtoneHolder toSelect = getRingtoneHolder(mSelectedRingtoneUri);
        if (toSelect != null) {
            toSelect.setSelected(true);
            mSelectedRingtoneUri = toSelect.getUri();
            mRingtoneAdapter.notifyItemChanged(findPositionByHolder(toSelect));

            // Start playing the ringtone if indicated.
            if (mIsPlaying) {
                startPlayingRingtone(toSelect);
            }
        } else {
            // Clear the selection since it does not exist in the data.
            RingtonePreviewKlaxon.stop();
            mSelectedRingtoneUri = null;
            mIsPlaying = false;
        }
    }

    @Override
    public void onLoaderReset(@NonNull Loader<List<RingtoneAdapter.RingtoneItem>> loader) {
    }

    /**
     * This method adjusts the space occupied by system elements (such as the status bar,
     * navigation bar or screen notch) and adjust the display of the application interface
     * accordingly.
     */
    private void applyWindowInsets() {
        InsetsUtils.doOnApplyWindowInsets(mBaseBinding.coordinatorLayout, (v, insets) -> {
            // Get the system bar and notch insets
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());

            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);

            mAddButtonBinding.addRingtoneButton.post(() -> {
                int buttonHeight = mAddButtonBinding.addRingtoneButton.getHeight();
                int bottomButtonMargin =
                    ((CoordinatorLayout.LayoutParams) mAddButtonBinding.addRingtoneButton.getLayoutParams()).bottomMargin;
                int safetyPadding = (int) dpToPx(10, mDisplayMetrics);

                mRingtonePickerBinding.ringtoneContent.setPadding(0, 0, 0, buttonHeight + bottomButtonMargin + safetyPadding);
            });
        });
    }

    private int findPositionByHolder(RingtoneAdapter.RingtoneItem holder) {
        return mRingtoneAdapter.getItems().indexOf(holder);
    }

    private RingtoneHolder getRingtoneHolder(Uri uri) {
        if (uri == null) {
            return null;
        }

        for (RingtoneAdapter.RingtoneItem item : mRingtoneAdapter.getItems()) {
            if (item instanceof RingtoneHolder ringtoneHolder) {
                if (uri.equals(ringtoneHolder.getUri())) {
                    return ringtoneHolder;
                }
            }
        }
        return null;
    }

    @VisibleForTesting()
    RingtoneHolder getSelectedRingtoneHolder() {
        return getRingtoneHolder(mSelectedRingtoneUri);
    }

    /**
     * The given {@code ringtone} will be selected as a side effect of playing the ringtone.
     *
     * @param ringtone the ringtone to be played
     */
    private void startPlayingRingtone(RingtoneHolder ringtone) {
        Uri ringtoneUri = ringtone.getUri();
        if (RingtoneUtils.isRandomRingtone(ringtoneUri)) {
            ringtoneUri = RingtoneUtils.getRandomRingtoneUri();
        } else if (RingtoneUtils.isRandomCustomRingtone(ringtoneUri)) {
            ringtoneUri = RingtoneUtils.getRandomCustomRingtoneUri();
        }

        if (!ringtone.isPlaying() && !ringtone.isSilent()) {
            if (RingtoneUtils.isRingtoneUriReadable(this, ringtoneUri)) {
                RingtonePreviewKlaxon.start(ringtoneUri);
                ringtone.setPlaying(true);
                mIsPlaying = true;
            } else {
                ConfirmRemoveCustomRingtoneDialogFragment.show(mFragmentManager, ringtoneUri);
            }
        }

        if (!ringtone.isSelected()) {
            ringtone.setSelected(true);
            mSelectedRingtoneUri = ringtone.getUri();
        }

        int position = findPositionByHolder(ringtone);
        if (position != -1) {
            mRingtoneAdapter.notifyItemChanged(position);
        }
    }

    /**
     * @param ringtone the ringtone to stop playing
     * @param deselect {@code true} indicates the ringtone should also be deselected;
     *                 {@code false} indicates its selection state should remain unchanged
     */
    private void stopPlayingRingtone(RingtoneHolder ringtone, boolean deselect) {
        if (ringtone == null) {
            return;
        }

        if (ringtone.isPlaying()) {
            RingtonePreviewKlaxon.stop();
            ringtone.setPlaying(false);
            mIsPlaying = false;
        }

        if (deselect && ringtone.isSelected()) {
            ringtone.setSelected(false);
            mSelectedRingtoneUri = null;
        }

        int position = findPositionByHolder(ringtone);
        if (position != -1) {
            mRingtoneAdapter.notifyItemChanged(position);
        }
    }

    /**
     * This DialogFragment informs the user of the side effects of removing a custom ringtone while
     * it is in use by alarms and/or timers and prompts them to confirm the removal.
     */
    public static class ConfirmRemoveCustomRingtoneDialogFragment extends DialogFragment {

        private static final String ARG_RINGTONE_URI_TO_REMOVE = "arg_ringtone_uri_to_remove";

        static void show(FragmentManager manager, Uri toRemove) {
            if (manager.isDestroyed()) {
                return;
            }

            final Bundle args = new Bundle();
            args.putParcelable(ARG_RINGTONE_URI_TO_REMOVE, toRemove);

            final DialogFragment fragment = new ConfirmRemoveCustomRingtoneDialogFragment();
            fragment.setArguments(args);
            fragment.show(manager, "confirm_ringtone_remove");
        }

        @NonNull
        @Override
        public Dialog onCreateDialog(Bundle savedInstanceState) {
            final Bundle arguments = requireArguments();
            final Uri toRemove = SdkUtils.isAtLeastAndroid13()
                ? arguments.getParcelable(ARG_RINGTONE_URI_TO_REMOVE, Uri.class)
                : arguments.getParcelable(ARG_RINGTONE_URI_TO_REMOVE);

            final DialogInterface.OnClickListener okListener = (dialog, which) ->
                ((RingtonePickerActivity) requireActivity()).removeCustomRingtoneAsync(toRemove);

            final int message = RingtoneUtils.isRingtoneUriReadable(requireContext(), toRemove)
                ? R.string.confirm_remove_custom_ringtone
                : R.string.custom_ringtone_lost_permissions;

            return CustomDialog.create(
                requireContext(),
                null,
                AppCompatResources.getDrawable(requireContext(), R.drawable.ic_error),
                getString(R.string.warning),
                getString(message),
                null,
                getString(R.string.remove_sound),
                okListener,
                getString(android.R.string.cancel),
                null,
                null,
                null,
                null,
                CustomDialog.SoftInputMode.NONE
            );
        }
    }

    /** Adds a sound, or all sounds of a folder, and shows the progress until it has ended. */
    @VisibleForTesting
    void startImport(Uri uri, boolean folder) {
        SoundImport.cancel(mImportId);
        mImportId = SoundImport.start(this, uri, folder);
        showProgressSoon();
    }

    /** A small file is there at once: its progress would only flash up. */
    private void showProgressSoon() {
        final long id = mImportId;
        AppExecutors.getMainThread().postDelayed(() -> {
            if (id != 0 && id == mImportId && !isFinishing() && !isDestroyed()) {
                mProgressDialog.show();
            }
        }, PROGRESS_DELAY_MS);
    }

    private void onImportChanged(@Nullable SoundImport.State state) {
        if (state == null || mImportId == 0 || state.id() != mImportId) {
            return;
        }
        if (!state.ended()) {
            mDialogProgressBinding.dialogProgressIndicator.setMax(Math.max(1, state.total()));
            mDialogProgressBinding.dialogProgressIndicator.setProgress(state.done());
            mDialogProgressBinding.dialogProgressText.setText(
                getString(R.string.progress_ringtones, state.done(), state.total()));
            if (state.done() > 0) {
                LoaderManager.getInstance(this).restartLoader(0, null, this);
            }
            return;
        }
        SoundImport.cancel(mImportId);
        mImportId = 0;
        mProgressDialog.dismiss();
        if (state.added() != null) {
            // When the loader completes, it must play the new ringtone.
            mSelectedRingtoneUri = state.added();
            mChosen = true;
            mIsPlaying = true;
        }
        // Reload the data to reflect the change in the UI.
        LoaderManager.getInstance(this).restartLoader(0, null, this);
    }

    /**
     * Removes a custom ringtone with the given uri. Taking this action has side effects because
     * calendar profiles that use the custom ringtone go back to the default alarm ringtone. If the application's default alarm ringtone is being removed, it is reset to the
     * Android system default alarm ringtone. If the application's timer ringtone is being removed,
     * it is reset to the application's default timer ringtone.
     */
    private void removeCustomRingtoneAsync(Uri removeUri) {
        final Context appContext = getApplicationContext();

        AppExecutors.getDiskIO().execute(() -> {
            final Uri systemDefaultRingtoneUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);

            final ContentResolver cr = appContext.getContentResolver();

            // Calendar alarm profiles that used this ringtone go back to the app's default
            // ringtone; their alarms follow at the next check below.
            boolean profilesChanged = false;
            for (com.best.deskclock.provider.CalendarProfile profile
                : com.best.deskclock.provider.CalendarProfile.getProfiles(cr)) {
                if (removeUri.equals(profile.ringtone)) {
                    profile.ringtone = null;
                    profile.updateProfile(cr);
                    profilesChanged = true;
                }
            }
            // Calendar alarms that still ring with this ringtone (also through the default
            // ringtone setting) are rebuilt from their profiles below.
            boolean alarmsUseRingtone = false;
            for (Alarm alarm : Alarm.getAlarms(cr, null)) {
                if (removeUri.equals(alarm.alert)) {
                    alarmsUseRingtone = true;
                    break;
                }
            }
            final boolean syncCalendarAlarms = profilesChanged || alarmsUseRingtone;

            try {
                // Release the permission to read (playback) the audio at the uri.
                cr.releasePersistableUriPermission(removeUri, FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException ignore) {
                // If the file was already deleted from the file system, a SecurityException is
                // thrown indicating this app did not hold the read permission being released.
                LogUtils.w("SecurityException while releasing read permission for " + removeUri);
            }

            AppExecutors.getMainThread().post(() -> {
                // The settings and calendar alarms are updated even if the screen was closed
                // meanwhile; only the list below needs the screen.

                // Reset the default alarm ringtone if it was just removed.
                if (removeUri.equals(DataModel.getDataModel().getAlarmRingtoneUriFromSettings())) {
                    DataModel.getDataModel().setAlarmRingtoneUriFromSettings(systemDefaultRingtoneUri);
                }

                // Reset the timer ringtone if it was just removed.
                if (removeUri.equals(DataModel.getDataModel().getTimerRingtoneUri())) {
                    final Uri timerRingtoneUri = DataModel.getDataModel().getDefaultTimerRingtoneUri();
                    DataModel.getDataModel().setTimerRingtoneUri(timerRingtoneUri);
                }

                // Remove the corresponding custom ringtone.
                DataModel.getDataModel().removeCustomRingtone(removeUri);

                // Rebuild calendar alarms now that the default ringtone setting is up to date.
                if (syncCalendarAlarms) {
                    CalendarAlarmSync.EXECUTOR.execute(() ->
                        CalendarAlarmSync.syncAll(appContext));
                }

                if (isFinishing() || isDestroyed()) {
                    return;
                }

                // Find the ringtone to be removed from the adapter.
                final RingtoneHolder toRemove = getRingtoneHolder(removeUri);
                if (toRemove == null) {
                    return;
                }

                final Uri selectedBefore = mSelectedRingtoneUri;
                final List<CustomRingtone> customRingtones = DataModel.getDataModel().getCustomRingtones();
                int remainingCount = customRingtones.size();

                // If "Random Ringtone" is selected and there is only one ringtone left,
                // select that ringtone.
                // Otherwise, if the ringtone to remove is also the selected ringtone,
                // select the default system ringtone.
                if (RingtoneUtils.isRandomCustomRingtone(mSelectedRingtoneUri) && remainingCount == 1) {
                    Uri remainingUri = null;

                    for (CustomRingtone ringtone : customRingtones) {
                        if (!ringtone.getUri().equals(removeUri)) {
                            remainingUri = ringtone.getUri();
                            break;
                        }
                    }

                    if (remainingUri != null) {
                        mSelectedRingtoneUri = remainingUri;

                        RingtoneHolder remainingHolder = getRingtoneHolder(remainingUri);
                        if (remainingHolder != null) {
                            stopPlayingRingtone(toRemove, false);
                            remainingHolder.setSelected(true);
                            int position = findPositionByHolder(remainingHolder);
                            if (position != -1) {
                                mRingtoneAdapter.notifyItemChanged(position);
                            }
                        }
                    }
                } else if (toRemove.isSelected()) {
                    stopPlayingRingtone(toRemove, false);
                    final RingtoneHolder defaultRingtone = getRingtoneHolder(mDefaultRingtoneUri);
                    if (defaultRingtone != null) {
                        defaultRingtone.setSelected(true);
                        mSelectedRingtoneUri = defaultRingtone.getUri();
                        int position = findPositionByHolder(defaultRingtone);
                        if (position != -1) {
                            mRingtoneAdapter.notifyItemChanged(position);
                        }
                    }
                }

                // The profile's own sound is gone: it gets the one selected instead. A profile
                // that uses the default keeps doing so.
                if (!Objects.equals(selectedBefore, mSelectedRingtoneUri)
                    && !getIntent().getBooleanExtra(EXTRA_FOLLOWS_DEFAULT, false)) {
                    mChosen = true;
                }

                // Remove the ringtone from the adapter.
                int positionToRemove = findPositionByHolder(toRemove);
                if (positionToRemove != -1) {
                    mRingtoneAdapter.getItems().remove(positionToRemove);
                    mRingtoneAdapter.notifyItemRemoved(positionToRemove);
                }

                // Reload the data to reflect the change in the UI.
                LoaderManager.getInstance(this).restartLoader(0, null, RingtonePickerActivity.this);
            });
        });
    }
}
