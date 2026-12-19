// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.FileProvider;
import androidx.fragment.app.Fragment;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.mighty.tasklist.TaskListFiles;
import com.best.deskclock.mighty.tasklist.TaskListImport;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.uicomponents.toast.CustomToast;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Share profile (long press a profile) and Import profile (long press +) of the Calendar tab:
 * a profile as a {@code <name>.json.mca} file ({@link ProfileFile}). An import never overwrites
 * without asking: a profile of the same name brings up Overwrite / Keep both / Cancel.
 */
final class ProfileShareUi {

    /** Where the file to send is written; the folder is emptied before each send. */
    private static final String SEND_FOLDER = "shared_profiles";
    private static final String STATE_SAVE_PROFILE = "profile_share_save_profile";

    private final Fragment mFragment;
    private final ActivityResultLauncher<String> mSaveLauncher;
    private final ActivityResultLauncher<String[]> mOpenLauncher;
    /** The profile "Save as file" writes once the user picked where. */
    private long mSaveProfileId = CalendarProfile.INVALID_ID;
    @Nullable
    private AlertDialog mDialog;

    /** Must be created while the fragment is created, as it registers for activity results. */
    ProfileShareUi(Fragment fragment) {
        mFragment = fragment;
        mSaveLauncher = fragment.registerForActivityResult(
            new ActivityResultContracts.CreateDocument(ProfileFile.MIME_TYPE), this::onSaveTo);
        mOpenLauncher = fragment.registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), this::onOpened);
    }

    void saveState(Bundle out) {
        out.putLong(STATE_SAVE_PROFILE, mSaveProfileId);
    }

    void restoreState(@Nullable Bundle in) {
        if (in != null) {
            mSaveProfileId = in.getLong(STATE_SAVE_PROFILE, CalendarProfile.INVALID_ID);
        }
    }

    /** The last dialog shown, for tests and screenshots. */
    @Nullable
    @VisibleForTesting
    AlertDialog getDialog() {
        return mDialog;
    }

    /** Share profile: asks Send or Save as file. */
    void share(CalendarProfile profile) {
        final Context context = mFragment.requireContext();
        final CharSequence[] items = {
            context.getString(R.string.profile_share_send),
            context.getString(R.string.profile_share_save),
        };
        mDialog = new MaterialAlertDialogBuilder(context)
            .setTitle(context.getString(R.string.profile_share_title, profile.name))
            .setItems(items, (dialog, which) -> {
                if (which == 0) {
                    send(profile.id);
                } else {
                    mSaveProfileId = profile.id;
                    mSaveLauncher.launch(ProfileFile.fileName(profile.name));
                }
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    /** Import profile: picks the file. */
    void startImport() {
        try {
            mOpenLauncher.launch(new String[]{"*/*"});
        } catch (ActivityNotFoundException e) {
            toast(R.string.profile_import_unreadable);
        }
    }

    /** Writes the file into the app's cache and hands it to Android's share sheet. */
    private void send(long profileId) {
        final Context appContext = mFragment.requireContext().getApplicationContext();
        AppExecutors.getDiskIO().execute(() -> {
            Uri uri = null;
            String name = null;
            try {
                final CalendarProfile profile = CalendarProfile.getProfile(appContext.getContentResolver(), profileId);
                if (profile != null) {
                    final File folder = new File(appContext.getCacheDir(), SEND_FOLDER);
                    final File[] old = folder.listFiles();
                    if (old != null) {
                        for (File file : old) {
                            //noinspection ResultOfMethodCallIgnored
                            file.delete();
                        }
                    }
                    if (folder.isDirectory() || folder.mkdirs()) {
                        final File file = new File(folder, ProfileFile.fileName(profile.name));
                        try (OutputStream out = new FileOutputStream(file)) {
                            out.write(ProfileFile.toText(appContext, profile).getBytes(StandardCharsets.UTF_8));
                        }
                        uri = FileProvider.getUriForFile(appContext, TaskListFiles.authority(appContext), file);
                        name = profile.name;
                    }
                }
            } catch (Exception e) {
                uri = null;
            }
            final Uri sent = uri;
            final String subject = name;
            AppExecutors.getMainThread().post(() -> {
                if (sent == null) {
                    toast(R.string.profile_share_failed);
                } else if (mFragment.isAdded()) {
                    final Intent send = new Intent(Intent.ACTION_SEND)
                        .setType(ProfileFile.MIME_TYPE)
                        .putExtra(Intent.EXTRA_STREAM, sent)
                        .putExtra(Intent.EXTRA_SUBJECT, subject)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    // The share sheet's preview and the receiving app get read access this way.
                    send.setClipData(ClipData.newRawUri(subject, sent));
                    mFragment.startActivity(Intent.createChooser(send,
                        mFragment.getString(R.string.profile_share_title, subject)));
                }
            });
        });
    }

    /** "Save as file": writes the file where the user picked. */
    private void onSaveTo(@Nullable Uri uri) {
        final long profileId = mSaveProfileId;
        mSaveProfileId = CalendarProfile.INVALID_ID;
        if (uri == null || profileId == CalendarProfile.INVALID_ID) {
            return;
        }
        final Context appContext = mFragment.requireContext().getApplicationContext();
        AppExecutors.getDiskIO().execute(() -> {
            boolean ok;
            try (OutputStream out = appContext.getContentResolver().openOutputStream(uri, "wt")) {
                final CalendarProfile profile = CalendarProfile.getProfile(appContext.getContentResolver(), profileId);
                if (out == null || profile == null) {
                    throw new IOException("nothing to write");
                }
                out.write(ProfileFile.toText(appContext, profile).getBytes(StandardCharsets.UTF_8));
                ok = true;
            } catch (Exception e) {
                ok = false;
            }
            final boolean saved = ok;
            AppExecutors.getMainThread().post(() ->
                toast(appContext, saved ? R.string.profile_share_saved : R.string.profile_share_failed));
        });
    }

    /** Reads and checks the picked file, then imports it or asks first. */
    private void onOpened(@Nullable Uri uri) {
        if (uri == null) {
            return;
        }
        final Context appContext = mFragment.requireContext().getApplicationContext();
        AppExecutors.getDiskIO().execute(() -> {
            int error = 0;
            JSONObject profile = null;
            CalendarProfile existing = null;
            try (InputStream in = appContext.getContentResolver().openInputStream(uri)) {
                if (in == null) {
                    throw new IOException("no stream");
                }
                profile = ProfileFile.parse(TaskListImport.read(in, ProfileFile.MAX_BYTES));
                existing = ProfileFile.findByName(appContext.getContentResolver(), ProfileFile.nameOf(profile));
            } catch (ProfileFile.InvalidFileException e) {
                error = e.message;
            } catch (IOException | SecurityException | IllegalArgumentException e) {
                error = R.string.profile_import_unreadable;
            }
            final int message = error;
            final JSONObject parsed = profile;
            final CalendarProfile sameName = existing;
            AppExecutors.getMainThread().post(() -> {
                if (!mFragment.isAdded()) {
                    return;
                }
                if (message != 0) {
                    showError(message);
                } else if (sameName == null) {
                    importProfile(parsed, CalendarProfile.INVALID_ID, false);
                } else {
                    askOverwrite(parsed, sameName);
                }
            });
        });
    }

    @VisibleForTesting
    void showError(int message) {
        mDialog = new MaterialAlertDialogBuilder(mFragment.requireContext())
            .setTitle(R.string.profile_import)
            .setMessage(message)
            .setPositiveButton(android.R.string.ok, null)
            .show();
    }

    /** A profile of the same name exists: Overwrite, Keep both or Cancel. Nothing changes without a choice. */
    @VisibleForTesting
    void askOverwrite(JSONObject profile, CalendarProfile existing) {
        final Context context = mFragment.requireContext();
        mDialog = new MaterialAlertDialogBuilder(context)
            .setTitle(R.string.profile_import_exists_title)
            .setMessage(context.getString(R.string.profile_import_exists, existing.name))
            .setPositiveButton(R.string.profile_import_keep_both,
                (dialog, which) -> importProfile(profile, CalendarProfile.INVALID_ID, true))
            .setNegativeButton(R.string.profile_import_overwrite,
                (dialog, which) -> importProfile(profile, existing.id, false))
            .setNeutralButton(android.R.string.cancel, null)
            .show();
    }

    /**
     * @param overwriteId the profile to write over, or {@link CalendarProfile#INVALID_ID}
     * @param keepBoth    import under a free name, "Name (2)"
     */
    private void importProfile(JSONObject profile, long overwriteId, boolean keepBoth) {
        final Context appContext = mFragment.requireContext().getApplicationContext();
        CalendarAlarmSync.EXECUTOR.execute(() -> {
            final String fileName = ProfileFile.nameOf(profile);
            final String name = keepBoth ? ProfileFile.freeName(appContext.getContentResolver(), fileName) : fileName;
            long id;
            try {
                id = ProfileFile.importProfile(appContext, profile, name, overwriteId);
            } catch (RuntimeException e) {
                id = CalendarProfile.INVALID_ID;
            }
            CalendarAlarmWorker.ensureScheduled(appContext);
            final boolean ok = id != CalendarProfile.INVALID_ID;
            AppExecutors.getMainThread().post(() -> {
                if (ok) {
                    CustomToast.show(appContext, appContext.getString(R.string.profile_imported, name));
                } else {
                    toast(appContext, R.string.profile_import_failed);
                }
            });
        });
    }

    private void toast(int message) {
        if (mFragment.getContext() != null) {
            toast(mFragment.requireContext(), message);
        }
    }

    private static void toast(Context context, int message) {
        CustomToast.show(context, context.getString(message));
    }
}
