// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultCaller;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.content.FileProvider;
import androidx.fragment.app.Fragment;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.base.ForeignFileReader;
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
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Share profile (profile editor) and Import profile (Settings > Backup, Restore & Import): a profile as
 * a {@code <name>.json.mca} file ({@link ProfileFile}). An import never overwrites without asking:
 * a profile of the same name brings up Overwrite / Keep both / Cancel.
 */
public final class ProfileShareUi {

    /** Where the file to send is written; the folder is emptied before each send. */
    private static final String SEND_FOLDER = "shared_profiles";
    private static final String STATE_SAVE_PROFILE = "profile_share_save_profile";

    /** The screen's context while it is shown, else {@code null}. */
    private final Supplier<Context> mHost;
    private final Consumer<Intent> mStarter;
    private final ActivityResultLauncher<String> mSaveLauncher;
    private final ActivityResultLauncher<String[]> mOpenLauncher;
    /** The profile "Save as file" writes once the user picked where. */
    private long mSaveProfileId = CalendarProfile.INVALID_ID;
    /** Runs once an import from outside the app shows nothing more (#116). */
    @Nullable
    private Runnable mOnDone;

    /** Must be created while the fragment is created, as it registers for activity results. */
    public ProfileShareUi(Fragment fragment) {
        this(fragment, fragment::getContext, fragment::startActivity);
    }

    /** Must be created while the activity is created, as it registers for activity results. */
    public ProfileShareUi(ComponentActivity activity) {
        this(activity, () -> activity.isFinishing() || activity.isDestroyed() ? null : activity,
            activity::startActivity);
    }

    private ProfileShareUi(ActivityResultCaller caller, Supplier<Context> host, Consumer<Intent> starter) {
        mHost = host;
        mStarter = starter;
        mSaveLauncher = caller.registerForActivityResult(
            new ActivityResultContracts.CreateDocument(ProfileFile.MIME_TYPE), this::onSaveTo);
        mOpenLauncher = caller.registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), this::onOpened);
    }

    public void saveState(Bundle out) {
        out.putLong(STATE_SAVE_PROFILE, mSaveProfileId);
    }

    public void restoreState(@Nullable Bundle in) {
        if (in != null) {
            mSaveProfileId = in.getLong(STATE_SAVE_PROFILE, CalendarProfile.INVALID_ID);
        }
    }

    /** Share profile: asks Send or Save as file. The saved profile is shared, not unsaved edits. */
    public void share(CalendarProfile profile) {
        final Context context = mHost.get();
        if (context == null) {
            return;
        }
        final CharSequence[] items = {
            context.getString(R.string.profile_share_send),
            context.getString(R.string.profile_share_save),
        };
        new MaterialAlertDialogBuilder(context)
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
    public void startImport() {
        try {
            mOpenLauncher.launch(new String[]{"*/*"});
        } catch (ActivityNotFoundException e) {
            toast(R.string.profile_import_unreadable);
        }
    }

    /**
     * A .mca file another app opened with MCA (#116): asks "Import profile …?" first, as any app
     * can open MCA with a file, then goes on as Import profile.
     *
     * @param onDone runs when nothing more is shown: imported, cancelled or refused
     */
    public void importFromOutside(Uri uri, Runnable onDone) {
        mOnDone = onDone;
        read(uri, true);
    }

    /** Ends an import from outside the app, if one runs. */
    private void done() {
        final Runnable onDone = mOnDone;
        mOnDone = null;
        if (onDone != null) {
            onDone.run();
        }
    }

    /** Writes the file into the app's cache and hands it to Android's share sheet. */
    private void send(long profileId) {
        final Context context = mHost.get();
        if (context == null) {
            return;
        }
        final Context appContext = context.getApplicationContext();
        AppExecutors.getDiskIO().execute(() -> {
            Uri uri = null;
            String name = null;
            try {
                final File folder = new File(appContext.getCacheDir(), SEND_FOLDER);
                final File[] old = folder.listFiles();
                if (old != null) {
                    // Only the file of this send stays: earlier ones were already handed over.
                    for (File file : old) {
                        //noinspection ResultOfMethodCallIgnored
                        file.delete();
                    }
                }
                final CalendarProfile profile = CalendarProfile.getProfile(appContext.getContentResolver(), profileId);
                if (profile != null && (folder.isDirectory() || folder.mkdirs())) {
                    final File file = new File(folder, ProfileFile.fileName(profile.name));
                    try (OutputStream out = new FileOutputStream(file)) {
                        write(appContext, profile, out);
                    }
                    uri = FileProvider.getUriForFile(appContext, TaskListFiles.authority(appContext), file);
                    name = profile.name;
                }
            } catch (Exception e) {
                // A full disk or an unwritable cache: the toast below says so.
                uri = null;
            }
            final Uri sent = uri;
            final String subject = name;
            AppExecutors.getMainThread().post(() -> {
                if (sent == null) {
                    toast(appContext, R.string.profile_share_failed);
                } else if (mHost.get() != null) {
                    final Intent send = new Intent(Intent.ACTION_SEND)
                        .setType(ProfileFile.MIME_TYPE)
                        .putExtra(Intent.EXTRA_STREAM, sent)
                        .putExtra(Intent.EXTRA_SUBJECT, subject)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    // The share sheet's preview and the receiving app get read access this way.
                    send.setClipData(ClipData.newRawUri(subject, sent));
                    mStarter.accept(Intent.createChooser(send,
                        appContext.getString(R.string.profile_share_title, subject)));
                }
            });
        });
    }

    /** "Save as file": writes the file where the user picked. */
    private void onSaveTo(@Nullable Uri uri) {
        final long profileId = mSaveProfileId;
        mSaveProfileId = CalendarProfile.INVALID_ID;
        final Context context = mHost.get();
        if (uri == null || profileId == CalendarProfile.INVALID_ID || context == null) {
            return;
        }
        final Context appContext = context.getApplicationContext();
        AppExecutors.getDiskIO().execute(() -> {
            boolean ok;
            try (OutputStream out = appContext.getContentResolver().openOutputStream(uri, "wt")) {
                final CalendarProfile profile = CalendarProfile.getProfile(appContext.getContentResolver(), profileId);
                if (out == null || profile == null) {
                    throw new IOException("nothing to write");
                }
                write(appContext, profile, out);
                ok = true;
            } catch (Exception e) {
                ok = false;
            }
            final boolean saved = ok;
            AppExecutors.getMainThread().post(() ->
                toast(appContext, saved ? R.string.profile_share_saved : R.string.profile_share_failed));
        });
    }

    private static void write(Context context, CalendarProfile profile, OutputStream out) throws Exception {
        out.write(ProfileFile.toText(context, profile).getBytes(StandardCharsets.UTF_8));
    }

    /** The file picked with Import profile. */
    private void onOpened(@Nullable Uri uri) {
        if (uri != null) {
            read(uri, false);
        }
    }

    /**
     * Reads and checks a file, then imports it or asks first.
     *
     * @param confirm ask "Import profile …?" also when no profile has its name
     */
    private void read(Uri uri, boolean confirm) {
        final Context context = mHost.get();
        if (context == null) {
            done();
            return;
        }
        final Context appContext = context.getApplicationContext();
        // Any app can hand over a file: one that never answers must not block the app (#128).
        ForeignFileReader.read(() -> readFile(appContext, uri), file -> {
            if (mHost.get() == null) {
                done();
            } else if (file == null) {
                showError(R.string.profile_import_unreadable);
            } else if (file.error() != 0) {
                showError(file.error());
            } else if (file.sameName() == null && confirm) {
                askImport(file.profile());
            } else if (file.sameName() == null) {
                importProfile(file.profile(), CalendarProfile.INVALID_ID, false);
            } else {
                askOverwrite(file.profile(), file.sameName());
            }
        });
    }

    /**
     * What a file holds.
     *
     * @param error    the message why it can't be imported, or 0
     * @param sameName the profile that already has its name, or {@code null}
     */
    private record ReadFile(int error, @Nullable JSONObject profile, @Nullable CalendarProfile sameName) {
    }

    private static ReadFile readFile(Context context, Uri uri) throws IOException {
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            if (in == null) {
                throw new IOException("no stream");
            }
            final JSONObject profile = ProfileFile.parse(TaskListImport.read(in, ProfileFile.MAX_BYTES));
            return new ReadFile(0, profile,
                ProfileFile.findByName(context.getContentResolver(), ProfileFile.nameOf(profile)));
        } catch (ProfileFile.InvalidFileException e) {
            return new ReadFile(e.message, null, null);
        }
    }

    private void showError(int message) {
        new MaterialAlertDialogBuilder(mHost.get())
            .setTitle(R.string.profile_import)
            .setMessage(message)
            .setPositiveButton(android.R.string.ok, null)
            .setOnDismissListener(dialog -> done())
            .show();
    }

    /** An import from outside the app: nothing is imported without a tap. */
    private void askImport(JSONObject profile) {
        final Context context = mHost.get();
        new MaterialAlertDialogBuilder(context)
            .setTitle(R.string.profile_import)
            .setMessage(context.getString(R.string.profile_import_confirm, ProfileFile.nameOf(profile)))
            .setPositiveButton(R.string.profile_import_button,
                (dialog, which) -> importProfile(profile, CalendarProfile.INVALID_ID, false))
            .setNegativeButton(android.R.string.cancel, (dialog, which) -> done())
            .setOnCancelListener(dialog -> done())
            .show();
    }

    /** A profile of the same name exists: Overwrite, Keep both or Cancel. Nothing changes without a choice. */
    @VisibleForTesting
    public void askOverwrite(JSONObject profile, CalendarProfile existing) {
        final Context context = mHost.get();
        new MaterialAlertDialogBuilder(context)
            .setTitle(R.string.profile_import_exists_title)
            .setMessage(context.getString(R.string.profile_import_exists, existing.name))
            .setPositiveButton(R.string.profile_import_keep_both,
                (dialog, which) -> importProfile(profile, CalendarProfile.INVALID_ID, true))
            .setNegativeButton(R.string.profile_import_overwrite,
                (dialog, which) -> importProfile(profile, existing.id, false))
            .setNeutralButton(android.R.string.cancel, (dialog, which) -> done())
            .setOnCancelListener(dialog -> done())
            .show();
    }

    /**
     * @param overwriteId the profile to write over, or {@link CalendarProfile#INVALID_ID}
     * @param keepBoth    import under a free name, "Name (2)"
     */
    private void importProfile(JSONObject profile, long overwriteId, boolean keepBoth) {
        final Context appContext = mHost.get() == null ? null : mHost.get().getApplicationContext();
        if (appContext == null) {
            done();
            return;
        }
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
            final long importedId = id;
            final CalendarProfile imported = id == CalendarProfile.INVALID_ID ? null
                : CalendarProfile.getProfile(appContext.getContentResolver(), id);
            // Not on this phone (or not readable): the profile stays silent until one is picked.
            final boolean noCalendar = imported != null && imported.calendarId < 0;
            AppExecutors.getMainThread().post(() -> {
                if (imported == null) {
                    toast(appContext, R.string.profile_import_failed);
                } else if (noCalendar) {
                    CustomToast.showLong(appContext, appContext.getString(R.string.profile_import_pick_calendar, name));
                    if (mHost.get() != null) {
                        mStarter.accept(CalendarProfileEditActivity.createIntent(appContext, importedId));
                    }
                } else {
                    CustomToast.show(appContext, appContext.getString(R.string.profile_imported, name));
                }
                done();
            });
        });
    }

    private void toast(int message) {
        final Context context = mHost.get();
        if (context != null) {
            toast(context, message);
        }
    }

    private static void toast(Context context, int message) {
        CustomToast.show(context, context.getString(message));
    }
}
