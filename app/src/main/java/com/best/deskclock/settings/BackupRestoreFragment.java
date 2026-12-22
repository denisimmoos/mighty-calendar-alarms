// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.settings;

import static com.best.deskclock.settings.PreferencesKeys.*;
import static com.best.deskclock.utils.NotificationUtils.EXTRA_UPDATE_ALARM_NOTIFICATIONS;
import static com.best.deskclock.utils.WidgetUtils.EXTRA_UPDATE_WIDGETS;
import static com.best.deskclock.settings.PreferencesDefaultValues.DEFAULT_TAB_TO_DISPLAY_INTEGER;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.os.storage.StorageManager;
import android.service.quicksettings.TileService;
import android.text.format.DateFormat;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.SwitchPreferenceCompat;

import com.best.deskclock.DeskClock;
import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.base.KeepAliveService;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.mighty.backup.BackupWorker;
import com.best.deskclock.mighty.backup.JsonBackupManager;
import com.best.deskclock.mighty.calendar.ProfileShareUi;
import com.best.deskclock.tiles.StopwatchTileService;
import com.best.deskclock.tiles.TimerTileService;
import com.best.deskclock.uicomponents.toast.CustomToast;
import com.best.deskclock.uidata.UiDataModel;
import com.best.deskclock.utils.BackupAndRestoreUtils;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.NotificationUtils;
import com.best.deskclock.utils.Utils;

import org.json.JSONException;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Settings > Backup &amp; Restore: back up everything to a ZIP file or restore it from one, and the
 * automatic backup into a folder. Both write the same full backup.
 */
public class BackupRestoreFragment extends ScreenFragment
    implements Preference.OnPreferenceClickListener, Preference.OnPreferenceChangeListener {

    private static final String BACKUP_JSON_FILE_NAME = "settings.json";

    // Far above any real backup: a larger file is damaged or made to fill the phone.
    private static final long MAX_SETTINGS_BYTES = 32L << 20;
    private static final long MAX_ENTRY_BYTES = 256L << 20;
    private static final long MAX_TOTAL_BYTES = 2L << 30;
    private static final int MAX_ENTRIES = 5000;

    Preference mBackupToFilePref;
    Preference mRestoreFromFilePref;
    Preference mBackupFolderPref;
    SwitchPreferenceCompat mBackupScheduleEnabledPref;
    ListPreference mBackupIntervalPref;
    Preference mBackupNowPref;

    private AlertDialog mRestartDialog;

    /**
     * Callback for getting the backup result.
     */
    private final ActivityResultLauncher<Intent> backupToFile = registerForActivityResult(
        new ActivityResultContracts.StartActivityForResult(), (result) -> {
            if (result.getResultCode() != Activity.RESULT_OK) {
                return;
            }

            Intent intent = result.getData();
            final Uri uri = intent == null ? null : intent.getData();
            if (uri == null) {
                return;
            }

            final Context appContext = requireContext().getApplicationContext();

            AppExecutors.getDiskIO().execute(() -> {
                try {
                    backupPreferences(appContext, uri);

                    AppExecutors.getMainThread().post(() -> CustomToast.show(appContext, R.string.toast_message_for_backup));
                } catch (Exception e) {
                    LogUtils.e("Error during backup", e);

                    AppExecutors.getMainThread().post(() -> CustomToast.show(appContext, R.string.toast_message_backup_error));
                }
            });
        });

    /**
     * Callback for getting the restoration result.
     */
    private final ActivityResultLauncher<Intent> restoreFromFile = registerForActivityResult(
        new ActivityResultContracts.StartActivityForResult(), (result) -> {
            if (result.getResultCode() != Activity.RESULT_OK) {
                return;
            }

            Intent intent = result.getData();
            final Uri uri = intent == null ? null : intent.getData();
            if (uri == null) {
                return;
            }

            final Context appContext = requireContext().getApplicationContext();

            BackupAndRestoreUtils.isRestoringBackupOrIsResettingApp = true;

            AppExecutors.getDiskIO().execute(() -> {
                try {
                    BackupAndRestoreUtils.failedRestoreParts = restoreBackup(appContext, uri);
                    // Linked task-list files are not in the backup: links whose copy is gone get
                    // their file again from where it was picked, where that can still be read.
                    com.best.deskclock.mighty.tasklist.TaskListFiles.restoreMissing(appContext);

                    AppExecutors.getMainThread().post(() -> {
                        applySettingsAfterRestore(appContext);

                        BackupAndRestoreUtils.appNeedsRestart = true;

                        if (isAdded() && getActivity() != null && !getActivity().isFinishing()) {
                            mRestartDialog = restartAppDialog(appContext, false);
                            mRestartDialog.show();
                        } else {
                            // If the user has left the screen, clear the notifications and force a restart without the dialog.
                            NotificationUtils.clearAllNotifications(appContext);

                            Utils.applyAppLanguage(appContext, false);

                            Intent restartIntent = new Intent(appContext, DeskClock.class);
                            restartIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                            restartIntent.putExtra(EXTRA_UPDATE_WIDGETS, true);
                            restartIntent.putExtra(EXTRA_UPDATE_ALARM_NOTIFICATIONS, true);
                            restartIntent.putIntegerArrayListExtra(DeskClock.EXTRA_FAILED_RESTORE_PARTS,
                                new ArrayList<>(BackupAndRestoreUtils.failedRestoreParts));

                            appContext.startActivity(restartIntent);
                            Runtime.getRuntime().exit(0);
                        }
                    });
                } catch (Exception | OutOfMemoryError | StackOverflowError e) {
                    LogUtils.e("Error reading the restore file", e);

                    AppExecutors.getMainThread().post(() -> {
                        BackupAndRestoreUtils.isRestoringBackupOrIsResettingApp = false;

                        CustomToast.show(appContext, R.string.toast_message_restore_error);
                    });
                }
            });
        });

    /** Import profile: one profile from a .json.mca file (#115). */
    private final ProfileShareUi mProfileImport = new ProfileShareUi(this);

    @VisibleForTesting
    public ProfileShareUi getProfileImport() {
        return mProfileImport;
    }

    private final ActivityResultLauncher<Intent> mBackupFolderPicker = registerForActivityResult(
        new ActivityResultContracts.StartActivityForResult(), result -> {
            if (result.getResultCode() != Activity.RESULT_OK || result.getData() == null) {
                return;
            }
            final Uri treeUri = result.getData().getData();
            if (treeUri == null) {
                return;
            }
            requireContext().getContentResolver().takePersistableUriPermission(treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            JsonBackupManager.setTreeUri(requireContext(), treeUri);
            refreshSummaries();
        });

    @Override
    protected String getFragmentTitle() {
        return getString(R.string.backup_restore_title);
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        addPreferencesFromResource(R.xml.settings_backup_restore);

        mBackupToFilePref = findPreference(KEY_BACKUP_TO_FILE);
        mRestoreFromFilePref = findPreference(KEY_RESTORE_FROM_FILE);
        mBackupFolderPref = findPreference(KEY_MIGHTY_BACKUP_FOLDER);
        mBackupScheduleEnabledPref = findPreference(KEY_MIGHTY_BACKUP_SCHEDULE_ENABLED);
        mBackupIntervalPref = findPreference(KEY_MIGHTY_BACKUP_INTERVAL_HOURS);
        mBackupNowPref = findPreference(KEY_MIGHTY_BACKUP_NOW);

        mBackupToFilePref.setOnPreferenceClickListener(this);
        mRestoreFromFilePref.setOnPreferenceClickListener(this);
        final Preference importProfilePref = findPreference(KEY_IMPORT_PROFILE);
        if (importProfilePref != null) {
            importProfilePref.setOnPreferenceClickListener(this);
        }
        mBackupFolderPref.setOnPreferenceClickListener(this);
        mBackupScheduleEnabledPref.setOnPreferenceChangeListener(this);
        mBackupIntervalPref.setOnPreferenceChangeListener(this);
        mBackupNowPref.setOnPreferenceClickListener(this);

        refreshSummaries();
    }

    @Override
    public void onResume() {
        super.onResume();

        if (BackupAndRestoreUtils.appNeedsRestart && (mRestartDialog == null || !mRestartDialog.isShowing())) {
            mRestartDialog = restartAppDialog(requireContext().getApplicationContext(), false);
            mRestartDialog.show();
        }

        refreshSummaries();
    }

    @Override
    public void onDestroyView() {
        if (mRestartDialog != null && mRestartDialog.isShowing()) {
            mRestartDialog.dismiss();
            mRestartDialog = null;
        }

        super.onDestroyView();
    }

    @Override
    public void onDestroy() {
        nullifyPreferenceListeners(mBackupToFilePref, mRestoreFromFilePref, mBackupFolderPref,
            mBackupScheduleEnabledPref, mBackupIntervalPref, mBackupNowPref);

        mBackupToFilePref = null;
        mRestoreFromFilePref = null;
        mBackupFolderPref = null;
        mBackupScheduleEnabledPref = null;
        mBackupIntervalPref = null;
        mBackupNowPref = null;

        super.onDestroy();
    }

    private void refreshSummaries() {
        if (!isAdded() || mBackupFolderPref == null) {
            return;
        }
        final Context context = requireContext();
        final Uri backupUri = JsonBackupManager.getTreeUri(context);
        mBackupFolderPref.setSummary(backupUri != null ? backupUri.toString() : getString(R.string.mighty_backup_folder_not_set));
        mBackupScheduleEnabledPref.setChecked(JsonBackupManager.isScheduleEnabled(context));
        mBackupIntervalPref.setValue(String.valueOf(JsonBackupManager.getIntervalHours(context)));
        mBackupIntervalPref.setSummary(mBackupIntervalPref.getEntry());
        // When the last backup ran and whether it worked, so a failing one is noticed (issue #56).
        final long last = JsonBackupManager.getLastBackupTime(context);
        if (last <= 0) {
            mBackupNowPref.setSummary(R.string.mighty_backup_now_summary);
        } else {
            final String when = android.text.format.DateUtils.formatDateTime(context, last,
                android.text.format.DateUtils.FORMAT_SHOW_DATE | android.text.format.DateUtils.FORMAT_SHOW_TIME);
            mBackupNowPref.setSummary(JsonBackupManager.wasLastBackupOk(context)
                ? getString(R.string.mighty_backup_last_ok, when)
                : getString(R.string.mighty_backup_last_failed, when));
        }
    }

    @Override
    public boolean onPreferenceClick(@NonNull Preference pref) {
        final Context context = requireContext();

        switch (pref.getKey()) {
            case KEY_BACKUP_TO_FILE -> {
                final String currentDateAndTime = DateFormat.format("yyyy_MM_dd_HH-mm-ss", new Date()).toString();
                final Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .putExtra(Intent.EXTRA_TITLE, context.getString(R.string.app_label)
                        + "_backup_" + currentDateAndTime + ".zip")
                    .setType("application/zip");
                backupToFile.launch(intent);
            }

            case KEY_RESTORE_FROM_FILE -> {
                final Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/zip");
                restoreFromFile.launch(intent);
            }

            case KEY_IMPORT_PROFILE -> mProfileImport.startImport();

            case KEY_MIGHTY_BACKUP_FOLDER -> mBackupFolderPicker.launch(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION));

            case KEY_MIGHTY_BACKUP_NOW -> {
                final Context appContext = context.getApplicationContext();
                AppExecutors.getDiskIO().execute(() -> {
                    final boolean success = JsonBackupManager.exportNow(appContext);
                    com.best.deskclock.mighty.backup.BackupFailureNotice.update(appContext, success);
                    AppExecutors.getMainThread().post(() -> {
                        CustomToast.show(appContext, success ? R.string.mighty_backup_now_success : R.string.mighty_backup_now_failure);
                        refreshSummaries();
                    });
                });
            }
        }

        return true;
    }

    @Override
    public boolean onPreferenceChange(@NonNull Preference pref, Object newValue) {
        final Context context = requireContext();

        switch (pref.getKey()) {
            case KEY_MIGHTY_BACKUP_SCHEDULE_ENABLED -> {
                final boolean enabled = (boolean) newValue;
                JsonBackupManager.setScheduleEnabled(context, enabled);
                if (enabled) {
                    BackupWorker.schedulePeriodic(context, JsonBackupManager.getIntervalHours(context));
                } else {
                    BackupWorker.cancel(context);
                }
            }

            case KEY_MIGHTY_BACKUP_INTERVAL_HOURS -> {
                final int hours = Integer.parseInt((String) newValue);
                JsonBackupManager.setIntervalHours(context, hours);
                if (JsonBackupManager.isScheduleEnabled(context)) {
                    BackupWorker.schedulePeriodic(context, hours);
                }
                final int index = mBackupIntervalPref.findIndexOfValue((String) newValue);
                if (index >= 0) {
                    mBackupIntervalPref.setSummary(mBackupIntervalPref.getEntries()[index]);
                }
            }
        }

        return true;
    }

    private void backupPreferences(Context context, Uri uri) throws IOException, JSONException {
        try (OutputStream outputStream = context.getContentResolver().openOutputStream(uri)) {
            BackupAndRestoreUtils.writeFullBackup(context, mPrefs, outputStream);
        }
    }

    @SuppressLint("ApplySharedPref")
    private void wipeCustomMediaBeforeRestore(Context context) {
        SharedPreferences.Editor editor = mPrefs.edit();
        editor.remove(KEY_GENERAL_FONT);
        editor.remove(KEY_ALARM_FONT);
        editor.remove(KEY_ALARM_BACKGROUND_IMAGE);
        editor.remove(KEY_TIMER_DURATION_FONT);
        editor.remove(KEY_TIMER_BACKGROUND_IMAGE);
        editor.remove(KEY_SW_FONT);
        editor.remove(KEY_DIGITAL_CLOCK_FONT);
        editor.commit();

        wipeAllCustomFiles(context);
    }

    /**
     * Restores a backup. The whole file is checked first: a ZIP that isn't a backup of this app,
     * or a broken one, changes nothing (issue #55).
     *
     * @return the names (string resources) of the parts that could not be restored
     */
    @VisibleForTesting
    List<Integer> restoreBackup(Context context, Uri uri) throws IOException, JSONException {
        // Files that don't fit on the phone must be found before the old ones are deleted too.
        final long free = freeSpace(context);
        try (InputStream check = context.getContentResolver().openInputStream(uri)) {
            if (!isReadableBackup(check, MAX_SETTINGS_BYTES, MAX_ENTRY_BYTES,
                free > 0 ? Math.min(free, MAX_TOTAL_BYTES) : MAX_TOTAL_BYTES, MAX_ENTRIES)) {
                throw new IOException("Not a readable backup of this app");
            }
        }

        wipeCustomMediaBeforeRestore(context);

        return restorePreferences(context, uri);
    }

    /** @return the bytes that fit on the phone, with the cache Android can clear; 0 if unknown */
    private static long freeSpace(Context context) {
        try {
            final StorageManager storage = context.getSystemService(StorageManager.class);
            return storage.getAllocatableBytes(storage.getUuidForPath(context.getFilesDir()));
        } catch (IOException | RuntimeException e) {
            LogUtils.w("BackupRestoreFragment: the free space is unknown", e);
            return 0;
        }
    }

    static boolean isReadableBackup(@androidx.annotation.Nullable InputStream in) {
        return isReadableBackup(in, MAX_SETTINGS_BYTES, MAX_ENTRY_BYTES, MAX_TOTAL_BYTES, MAX_ENTRIES);
    }

    /**
     * @return {@code true} if the stream is a complete ZIP that contains a {@code settings.json}
     *     with the settings sections of this app's backups. Reads every entry to the end, so a
     *     cut-off file is found before anything is changed. A file above one of the limits is
     *     refused.
     */
    @VisibleForTesting
    static boolean isReadableBackup(@androidx.annotation.Nullable InputStream in, long maxSettings, long maxEntry,
                                    long maxTotal, int maxEntries) {
        if (in == null) {
            return false;
        }
        boolean settingsOk = false;
        try (ZipInputStream zip = new ZipInputStream(in)) {
            final byte[] buffer = new byte[8192];
            ZipEntry entry;
            long total = 0;
            int entries = 0;
            while ((entry = zip.getNextEntry()) != null) {
                if (++entries > maxEntries) {
                    throw new IOException("Too many files");
                }
                long size = 0;
                final java.io.ByteArrayOutputStream json = BACKUP_JSON_FILE_NAME.equals(entry.getName())
                    ? new java.io.ByteArrayOutputStream() : null;
                int read;
                while ((read = zip.read(buffer)) > 0) {
                    size += read;
                    total += read;
                    if (size > (json != null ? maxSettings : maxEntry) || total > maxTotal) {
                        throw new IOException("Too large: " + entry.getName());
                    }
                    if (json != null) {
                        json.write(buffer, 0, read);
                    }
                }
                if (json != null) {
                    final org.json.JSONObject settings = new org.json.JSONObject(
                        json.toString(java.nio.charset.StandardCharsets.UTF_8.name()));
                    BackupAndRestoreUtils.checkStructure(settings);
                    settingsOk = true;
                }
                zip.closeEntry();
            }
        } catch (IOException | JSONException | RuntimeException | OutOfMemoryError | StackOverflowError e) {
            LogUtils.w("Restore: the file is not a readable backup: " + e.getClass().getSimpleName());
            return false;
        }
        return settingsOk;
    }

    private List<Integer> restorePreferences(Context context, Uri uri) throws IOException, JSONException {
        try (InputStream inputStream = context.getContentResolver().openInputStream(uri);
             ZipInputStream zipInputStream = new ZipInputStream(inputStream)) {

            final Set<Integer> failedParts = new LinkedHashSet<>();
            ZipEntry zipEntry;

            while ((zipEntry = zipInputStream.getNextEntry()) != null) {
                if (zipEntry.getName().equals(BACKUP_JSON_FILE_NAME)) {
                    failedParts.addAll(BackupAndRestoreUtils.readJson(context, mPrefs, zipInputStream));
                } else if (!zipEntry.isDirectory()) {
                    try {
                        restoreFileFromZip(context, zipInputStream, zipEntry.getName());
                    } catch (IOException e) {
                        // The other files and the settings still come back.
                        LogUtils.e("Could not restore " + zipEntry.getName(), e);
                        failedParts.add(R.string.restore_part_files);
                    }
                }

                zipInputStream.closeEntry();
            }
            return new ArrayList<>(failedParts);
        }
    }

    private void restoreFileFromZip(Context context, ZipInputStream zipInputStream, String fileName)
        throws IOException {

        if (fileName.startsWith("screensaver_")) {
            // Font or background of the removed screensaver, from an older backup.
            return;
        }

        final String prefKey = getCustomFilePrefKey(fileName);
        // Fonts and images go where picked ones are, so the alarm screen has them before the first
        // unlock. Custom sounds are moved there with the settings.
        final File dir = (prefKey == null ? context : Utils.getSafeStorageContext(context)).getFilesDir();
        File outputFile = new File(dir, fileName);
        // Only files inside the app's folder, such as the custom sounds in their own folder.
        final String base = dir.getCanonicalPath() + File.separator;
        if (!outputFile.getCanonicalPath().startsWith(base)) {
            LogUtils.w("Backup entry outside the app's folder ignored: " + fileName);
            return;
        }
        final File parent = outputFile.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            throw new IOException("No folder for " + fileName);
        }

        try (FileOutputStream fos = new FileOutputStream(outputFile)) {
            byte[] buffer = new byte[4096];
            int length;
            while ((length = zipInputStream.read(buffer)) > 0) {
                fos.write(buffer, 0, length);
            }
        } catch (IOException e) {
            clearFile(outputFile.getAbsolutePath());
            throw e;
        }

        if (prefKey != null) {
            String oldFilePath = mPrefs.getString(prefKey, null);

            if (oldFilePath != null && !oldFilePath.equals(outputFile.getAbsolutePath())) {
                clearFile(oldFilePath);
            }

            mPrefs.edit().putString(prefKey, outputFile.getAbsolutePath()).apply();
        }
    }

    private void applySettingsAfterRestore(Context context) {
        // Required to update the timer list.
        DataModel.getDataModel().loadTimers();

        // Required to update the tab to display.
        final int tabToDisplay = SettingsDAO.getTabToDisplay(mPrefs);
        if (tabToDisplay != DEFAULT_TAB_TO_DISPLAY_INTEGER) {
            UiDataModel.getUiDataModel().setSelectedTab(UiDataModel.Tab.fromStoredId(tabToDisplay));
        }

        // Required to start/stop the foreground notification
        if (SettingsDAO.isForegroundServiceEnabled(mPrefs)) {
            ContextCompat.startForegroundService(context, new Intent(context, KeepAliveService.class));
        } else {
            Utils.stopService(context, KeepAliveService.class);
        }

        // Required to update the tiles
        TileService.requestListeningState(context, new ComponentName(context, TimerTileService.class));
        TileService.requestListeningState(context, new ComponentName(context, StopwatchTileService.class));
    }
}
