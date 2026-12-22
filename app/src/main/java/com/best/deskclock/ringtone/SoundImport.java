// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.ringtone;

import static android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION;
import static android.provider.OpenableColumns.DISPLAY_NAME;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.MediaStore;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.documentfile.provider.DocumentFile;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.utils.LogUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Copies the sounds the user picks into the app. They can come from a slow or hanging app (a cloud
 * drive), so this has its own threads: on {@link AppExecutors#getDiskIO()} alarm actions would wait
 * for it. It outlives a rotation of the sound picker, which finds its import again by its id.
 */
final class SoundImport {

    /**
     * @param id    the import, as {@link #start} returned it
     * @param done  sounds handled so far
     * @param total all sounds, 0 while a folder is still being read
     * @param ended no more changes follow
     * @param added the sound of a single file once it has ended, otherwise {@code null}
     */
    record State(long id, int done, int total, boolean ended, @Nullable Uri added) {
    }

    /** One hanging import doesn't stop the next one. */
    private static final int MAX_THREADS = 4;

    private static final ThreadPoolExecutor EXECUTOR = new ThreadPoolExecutor(0, MAX_THREADS,
        5, TimeUnit.SECONDS, new SynchronousQueue<>(), task -> {
        final Thread thread = new Thread(task, "sound-import");
        thread.setDaemon(true);
        return thread;
    });

    private static final MutableLiveData<State> sState = new MutableLiveData<>();
    private static final AtomicInteger sRunning = new AtomicInteger();
    private static long sLastId;
    /** The import the picker waits for, 0 if none or cancelled. */
    private static volatile long sCurrentId;

    private SoundImport() {
    }

    /** @return the state of the latest import */
    static LiveData<State> state() {
        return sState;
    }

    /** @return whether this import still runs; not after the app's process was started again */
    static boolean isCurrent(long id) {
        return id != 0 && id == sCurrentId;
    }

    /**
     * Starts an import, on the main thread.
     *
     * @param folder whether the address is a folder, whose sounds are all added
     * @return its id
     */
    static long start(@NonNull Context context, @NonNull Uri uri, boolean folder) {
        final Context appContext = context.getApplicationContext();
        final long id = ++sLastId;
        sCurrentId = id;
        sState.setValue(new State(id, 0, folder ? 0 : 1, false, null));
        sRunning.incrementAndGet();
        try {
            EXECUTOR.execute(() -> {
                Uri added = null;
                try {
                    if (folder) {
                        addFolder(appContext, uri, id);
                    } else {
                        added = addFile(appContext, uri);
                    }
                } catch (RuntimeException e) {
                    LogUtils.e("SoundImport: could not add the sound", e);
                } finally {
                    publish(new State(id, 1, 1, true, added));
                    sRunning.decrementAndGet();
                }
            });
        } catch (RejectedExecutionException e) {
            sRunning.decrementAndGet();
            publish(new State(id, 1, 1, true, null));
        }
        return id;
    }

    /** The user doesn't wait any longer. A folder stops after its current sound. */
    static void cancel(long id) {
        if (isCurrent(id)) {
            sCurrentId = 0;
        }
    }

    private static void publish(State state) {
        AppExecutors.getMainThread().post(() -> {
            if (isCurrent(state.id())) {
                sState.setValue(state);
            }
        });
    }

    private static Uri addFile(Context context, Uri uri) {
        // Take the long-term permission to read (playback) the audio at the uri.
        context.getContentResolver().takePersistableUriPermission(uri, FLAG_GRANT_READ_URI_PERMISSION);
        final String title = titleOf(context.getContentResolver(), uri);
        return DataModel.getDataModel().customRingtoneToAdd(uri,
            title != null ? title : context.getString(R.string.unknown_ringtone_title));
    }

    @Nullable
    private static String titleOf(ContentResolver contentResolver, Uri uri) {
        try (Cursor cursor = contentResolver.query(uri, null, null, null, null)) {
            if (cursor == null || !cursor.moveToFirst()) {
                LogUtils.e("SoundImport: nothing is known about the picked sound");
                return null;
            }
            // If the file was a media file, return its title.
            final int titleIndex = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE);
            if (titleIndex != -1) {
                return cursor.getString(titleIndex);
            }
            // If the file was a simple openable, return its display name.
            final int nameIndex = cursor.getColumnIndex(DISPLAY_NAME);
            return nameIndex != -1 ? withoutExtension(cursor.getString(nameIndex)) : null;
        } catch (Exception e) {
            LogUtils.e("SoundImport: unable to read the title", e);
            return null;
        }
    }

    @Nullable
    private static String withoutExtension(@Nullable String name) {
        final int dot = name == null ? -1 : name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private static void addFolder(Context context, Uri treeUri, long id) {
        final DocumentFile directory = DocumentFile.fromTreeUri(context, treeUri);
        if (directory == null || !directory.isDirectory()) {
            LogUtils.e("SoundImport: not a folder");
            return;
        }
        final List<DocumentFile> audioFiles = new ArrayList<>();
        for (DocumentFile file : directory.listFiles()) {
            if (file.isFile() && file.getType() != null && file.getType().startsWith("audio/")) {
                audioFiles.add(file);
            }
        }
        int done = 0;
        publish(new State(id, 0, audioFiles.size(), false, null));
        for (DocumentFile file : audioFiles) {
            if (!isCurrent(id)) {
                return;
            }
            final String name = withoutExtension(file.getName());
            if (!DataModel.getDataModel().isCustomRingtoneAlreadyAdded(name, file.length())) {
                DataModel.getDataModel().customRingtoneToAdd(file.getUri(),
                    name != null ? name : context.getString(R.string.unknown_ringtone_title));
            }
            publish(new State(id, ++done, audioFiles.size(), false, null));
        }
    }

    /** @return how many imports have not ended yet */
    @VisibleForTesting
    static int runningForTest() {
        return sRunning.get();
    }
}
