// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.content.FileProvider;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.utils.LogUtils;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Iterator;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Files linked to tasks. A picked file is copied into the app, so it opens every time, also
 * after a restart and when the app it came from only lent it for a moment (a gallery, a cloud
 * app, "Recent"). The copy is shared with the app that opens it through this app's file
 * provider, read only. A copy no list links any more is deleted.
 * <p>
 * The copies stay on the phone and are not in backups. Each link remembers where its file was
 * picked (a setting, so it is in the backup) and keeps the right to read it there: when the copy
 * is gone, for example after a restore, the app copies the file again from there by itself. If
 * that place can't be read any more (after a reinstall Android takes the right back), one tap
 * on the link opens the file picker where the file was, and the pick goes into the same link.
 */
public final class TaskListFiles {

    /** How a copied file is stored in {@link TaskLists.TaskFile#uri()}: this and "folder/name". */
    static final String SCHEME = "taskfile:";
    /** Largest file that can be linked. */
    public static final long MAX_BYTES = 25L * 1024 * 1024;

    private static final String DIR = "task_list_files";
    /** Where each copy was picked: JSON object, link to the picked file's address. In the backup. */
    static final String KEY_SOURCES = "key_task_list_file_sources";

    /** Why a file could not be linked. */
    public enum Problem { TOO_LARGE, UNREADABLE }

    /** A linked file, or why there is none. */
    public record Result(@Nullable TaskLists.TaskFile file, @Nullable Problem problem) {
    }

    private TaskListFiles() {
    }

    /** @return the app's file provider: linked task files and shared profile files */
    public static String authority(Context context) {
        return context.getPackageName() + ".taskfiles";
    }

    static boolean isCopy(TaskLists.TaskFile file) {
        return file.uri().startsWith(SCHEME);
    }

    /** @return the copy of a linked file, or {@code null} for an older link to another app's file */
    @Nullable
    static File fileOf(Context context, TaskLists.TaskFile file) {
        if (!isCopy(file)) {
            return null;
        }
        final String path = file.uri().substring(SCHEME.length());
        // Only "folder/name" inside the app's folder, nothing like "../".
        if (path.isEmpty() || path.contains("..") || path.startsWith("/")) {
            return null;
        }
        return new File(new File(context.getFilesDir(), DIR), path);
    }

    /**
     * Copies a picked file into the app. Runs off the main thread.
     *
     * @return the linked file, or why it can't be linked
     */
    @NonNull
    public static Result copy(Context context, Uri source) {
        final String name = safeName(displayName(context, source));
        final String folder = UUID.randomUUID().toString();
        final File dir = new File(new File(context.getFilesDir(), DIR), folder);
        final Problem problem = write(context, source, new File(dir, name));
        if (problem != null) {
            deleteDir(dir);
            return new Result(null, problem);
        }
        final TaskLists.TaskFile file = new TaskLists.TaskFile(SCHEME + folder + "/" + name, name);
        rememberSource(context, file, source);
        return new Result(file, null);
    }

    /**
     * Puts a picked file into an existing link whose copy is gone, so every list and every open
     * pop-up with that link has it again. Runs off the main thread.
     *
     * @return {@code null} when done, or why it could not be done
     */
    @Nullable
    public static Problem refill(Context context, TaskLists.TaskFile file, Uri source) {
        final File copy = fileOf(context, file);
        if (copy == null) {
            return Problem.UNREADABLE;
        }
        final File part = new File(copy.getParentFile(), copy.getName() + ".part");
        final Problem problem = write(context, source, part);
        if (problem != null) {
            deleteFile(part);
            return problem;
        }
        deleteFile(copy);
        if (!part.renameTo(copy)) {
            deleteFile(part);
            return Problem.UNREADABLE;
        }
        rememberSource(context, file, source);
        return null;
    }

    /**
     * Copies the files of links whose copy is gone again from where they were picked, as far as
     * that place can still be read (after a restore, or when the copy was deleted). Runs off the
     * main thread.
     *
     * @return how many links have their file again
     */
    public static int restoreMissing(Context context) {
        final JSONObject sources = sources(context);
        if (sources.length() == 0) {
            return 0;
        }
        int restored = 0;
        for (String uri : TaskLists.fileUris(TaskLists.getAll(context))) {
            final TaskLists.TaskFile file = new TaskLists.TaskFile(uri, "");
            final File copy = fileOf(context, file);
            final String source = sources.optString(uri, "");
            if (copy == null || copy.isFile() || source.isEmpty()) {
                continue;
            }
            if (refill(context, file, Uri.parse(source)) == null) {
                restored++;
            } else {
                // Only the folder, if nothing could be written: "file missing" as before.
                final File folder = copy.getParentFile();
                final File[] left = folder == null ? null : folder.listFiles();
                if (left != null && left.length == 0) {
                    deleteDir(folder);
                }
            }
        }
        if (restored > 0) {
            LogUtils.i("TaskListFiles: " + restored + " linked file(s) copied again from where they were picked");
        }
        return restored;
    }

    /** @return where the file of this link was picked, for the picker to open there; {@code null} if unknown */
    @Nullable
    public static Uri sourceOf(Context context, TaskLists.TaskFile file) {
        final String source = sources(context).optString(file.uri(), "");
        return source.isEmpty() ? null : Uri.parse(source);
    }

    /** Remembers where the file of a link was picked and keeps the right to read it there. */
    private static void rememberSource(Context context, TaskLists.TaskFile file, Uri source) {
        if (source.getScheme() == null) {
            return;
        }
        if (ContentResolver.SCHEME_CONTENT.equals(source.getScheme())) {
            try {
                // Only files from the system file picker can be kept; others are read once, which is fine.
                context.getContentResolver().takePersistableUriPermission(source, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (RuntimeException e) {
                LogUtils.i("TaskListFiles: the picked file can't be read again later: " + e.getClass().getSimpleName());
            }
        }
        synchronized (TaskListFiles.class) {
            final JSONObject sources = sources(context);
            try {
                sources.put(file.uri(), source.toString());
            } catch (JSONException e) {
                return;
            }
            prefs(context).edit().putString(KEY_SOURCES, sources.toString()).apply();
            try {
                if (ContentResolver.SCHEME_CONTENT.equals(source.getScheme())) {
                    trimRights(context, sources, source.toString());
                }
            } catch (RuntimeException e) {
                LogUtils.w("TaskListFiles: could not check the kept read rights: " + e.getClass().getSimpleName());
            }
        }
    }

    /**
     * Forgets where the files of links no list has any more were picked. The right to read them
     * there is kept, so restoring an older backup that still links them brings them back; only
     * when Android's limit comes near are rights no link uses given back.
     */
    private static void forgetSources(Context context, Set<String> keep, @Nullable Set<String> drop) {
        synchronized (TaskListFiles.class) {
            final JSONObject sources = sources(context);
            boolean changed = false;
            for (Iterator<String> it = sources.keys(); it.hasNext(); ) {
                final String link = it.next();
                if (drop != null ? drop.contains(link) : !keep.contains(link)) {
                    it.remove();
                    changed = true;
                }
            }
            if (changed) {
                prefs(context).edit().putString(KEY_SOURCES, sources.toString()).apply();
            }
        }
    }

    /**
     * Android keeps at most 512 (Android 8 to 10: 128) lasting read rights per app and drops the
     * oldest beyond that, which could be the backup folder's. Rights taken for task-list files
     * that no link uses any more are given back once there are more than this.
     */
    private static final int KEEP_RIGHTS = 100;
    /** Rights this class took, in the phone's own settings (not in the backup). */
    private static final String KEY_RIGHTS = "rights";

    /** Notes a read right taken for a task-list file and gives back old unused ones when there are many. */
    private static void trimRights(Context context, JSONObject sources, String taken) {
        final SharedPreferences device = DeskClockApplication.getDeviceSharedPreferences(context, "task_list_files");
        final Set<String> rights = new java.util.HashSet<>(device.getStringSet(KEY_RIGHTS, Set.of()));
        rights.add(taken);
        final ContentResolver resolver = context.getContentResolver();
        if (resolver.getPersistedUriPermissions().size() > KEEP_RIGHTS) {
            final Set<String> used = new java.util.HashSet<>();
            for (Iterator<String> it = sources.keys(); it.hasNext(); ) {
                used.add(sources.optString(it.next()));
            }
            used.addAll(TaskLists.fileUris(TaskLists.getAll(context)));
            for (Iterator<String> it = rights.iterator(); it.hasNext(); ) {
                final String right = it.next();
                if (!used.contains(right)) {
                    try {
                        resolver.releasePersistableUriPermission(Uri.parse(right), Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    } catch (RuntimeException ignored) {
                        // Already given back.
                    }
                    it.remove();
                }
            }
        }
        device.edit().putStringSet(KEY_RIGHTS, rights).apply();
    }

    @NonNull
    private static JSONObject sources(Context context) {
        try {
            return new JSONObject(prefs(context).getString(KEY_SOURCES, "{}"));
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    private static SharedPreferences prefs(Context context) {
        return DeskClockApplication.getDefaultSharedPreferences(context);
    }

    /** Copies a picked file to this place, at most {@link #MAX_BYTES}. */
    @Nullable
    private static Problem write(Context context, Uri source, File target) {
        final File dir = target.getParentFile();
        try (InputStream in = context.getContentResolver().openInputStream(source)) {
            if (in == null || dir == null || !dir.mkdirs() && !dir.isDirectory()) {
                return Problem.UNREADABLE;
            }
            long total = 0;
            try (OutputStream out = new FileOutputStream(target)) {
                final byte[] buffer = new byte[64 * 1024];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    total += read;
                    if (total > MAX_BYTES) {
                        out.close();
                        deleteFile(target);
                        return Problem.TOO_LARGE;
                    }
                    out.write(buffer, 0, read);
                }
            }
        } catch (IOException | RuntimeException e) {
            LogUtils.w("TaskListFiles: could not copy the file: " + e.getClass().getSimpleName());
            deleteFile(target);
            return Problem.UNREADABLE;
        }
        return null;
    }

    private static void deleteFile(File file) {
        if (file.exists() && !file.delete()) {
            LogUtils.w("TaskListFiles: could not delete a file");
        }
    }

    /** @return {@code true} if the linked file can be opened */
    static boolean canOpen(Context context, TaskLists.TaskFile file) {
        if (file.isEmpty()) {
            return false;
        }
        final File copy = fileOf(context, file);
        if (copy != null) {
            return copy.isFile();
        }
        // An older link straight to another app's file.
        final Uri uri = Uri.parse(file.uri());
        if (!ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())) {
            return false;
        }
        try (Cursor cursor = context.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME},
                null, null, null)) {
            return cursor != null && cursor.moveToFirst();
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** @return the intent that opens a linked file, read only, in the app Android picks for its type */
    @NonNull
    static Intent openIntent(Context context, TaskLists.TaskFile file) {
        final File copy = fileOf(context, file);
        final Uri uri = copy != null
            ? FileProvider.getUriForFile(context, authority(context), copy)
            : Uri.parse(file.uri());
        return new Intent(Intent.ACTION_VIEW).setDataAndType(uri, mimeType(copy != null ? copy.getName() : file.name()))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    }

    /** @return the type of a file by its name, for the app that opens it */
    @NonNull
    @VisibleForTesting
    static String mimeType(String name) {
        final int dot = name.lastIndexOf('.');
        final String extension = dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
        final String type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension);
        return type == null ? "*/*" : type;
    }

    /** Deletes the copies of these links (no list links them any more). Older links are left alone. */
    static void delete(Context context, Set<String> uris) {
        forgetSources(context, Set.of(), uris);
        for (String uri : uris) {
            final File copy = fileOf(context, new TaskLists.TaskFile(uri, ""));
            if (copy != null) {
                deleteDir(copy.getParentFile());
            }
        }
    }

    /**
     * Deletes copies no list links, for example after a restore brought other lists. Call it
     * only while no list editor is open.
     */
    public static void deleteUnlinked(Context context, Set<String> linked) {
        forgetSources(context, linked, null);
        final File[] folders = new File(context.getFilesDir(), DIR).listFiles();
        if (folders == null) {
            return;
        }
        for (File folder : folders) {
            final File[] files = folder.listFiles();
            boolean used = false;
            for (int i = 0; files != null && i < files.length && !used; i++) {
                used = linked.contains(SCHEME + folder.getName() + "/" + files[i].getName());
            }
            if (!used) {
                deleteDir(folder);
            }
        }
    }

    /** @return the name a picked file shows, or the last part of its link */
    @NonNull
    public static String displayName(Context context, Uri uri) {
        try (Cursor cursor = context.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME},
                null, null, null)) {
            if (cursor != null && cursor.moveToFirst() && !cursor.isNull(0)) {
                return cursor.getString(0);
            }
        } catch (RuntimeException e) {
            LogUtils.w("TaskListFiles: no file name: " + e.getClass().getSimpleName());
        }
        final String last = uri.getLastPathSegment();
        return last == null ? "" : last;
    }

    /** @return the name without folders and characters a file name can't have; "file" if nothing is left */
    @NonNull
    @VisibleForTesting
    static String safeName(@Nullable String name) {
        String clean = name == null ? "" : name.replaceAll("[/\\\\:*?\"<>|\\x00-\\x1F]", "_").trim();
        while (clean.startsWith(".")) {
            clean = clean.substring(1);
        }
        if (clean.length() > 100) {
            final int dot = clean.lastIndexOf('.');
            final String extension = dot > 0 && clean.length() - dot <= 10 ? clean.substring(dot) : "";
            clean = clean.substring(0, 100 - extension.length()) + extension;
        }
        return clean.isEmpty() ? "file" : clean;
    }

    private static void deleteDir(@Nullable File dir) {
        if (dir == null) {
            return;
        }
        final File[] files = dir.listFiles();
        if (files != null) {
            for (File f : files) {
                if (!f.delete()) {
                    LogUtils.w("TaskListFiles: could not delete a file");
                }
            }
        }
        if (!dir.delete() && dir.exists()) {
            LogUtils.w("TaskListFiles: could not delete a folder");
        }
    }
}
