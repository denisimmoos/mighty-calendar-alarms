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

import com.best.deskclock.utils.LogUtils;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Files linked to tasks. A picked file is copied into the app, so it opens every time, also
 * after a restart and when the app it came from only lent it for a moment (a gallery, a cloud
 * app, "Recent"). The copy is shared with the app that opens it through this app's file
 * provider, read only. A copy no list links any more is deleted.
 */
public final class TaskListFiles {

    /** How a copied file is stored in {@link TaskLists.TaskFile#uri()}: this and "folder/name". */
    static final String SCHEME = "taskfile:";
    /** Largest file that can be linked. */
    public static final long MAX_BYTES = 25L * 1024 * 1024;

    private static final String DIR = "task_list_files";

    /** Why a file could not be linked. */
    public enum Problem { TOO_LARGE, UNREADABLE }

    /** A linked file, or why there is none. */
    public record Result(@Nullable TaskLists.TaskFile file, @Nullable Problem problem) {
    }

    private TaskListFiles() {
    }

    private static String authority(Context context) {
        return context.getPackageName() + ".taskfiles";
    }

    static boolean isCopy(TaskLists.TaskFile file) {
        return file.uri().startsWith(SCHEME);
    }

    /**
     * @return the copies the task lists of these settings link that are on this phone, by their
     * place in a backup ZIP: the same path inside the app's folder, where a restore puts them
     * back, so every link works again after a restore, also on another phone
     */
    public static Map<String, File> filesForBackup(Context context, SharedPreferences prefs) {
        final Map<String, File> files = new TreeMap<>();
        for (String uri : TaskLists.fileUris(TaskLists.parse(prefs.getString(TaskLists.KEY_TASK_LISTS, "")))) {
            final File copy = fileOf(context, new TaskLists.TaskFile(uri, ""));
            if (copy != null && copy.isFile()) {
                files.put(DIR + "/" + uri.substring(SCHEME.length()), copy);
            }
        }
        return files;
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
        final File target = new File(dir, name);
        try (InputStream in = context.getContentResolver().openInputStream(source)) {
            if (in == null || !dir.mkdirs() && !dir.isDirectory()) {
                return new Result(null, Problem.UNREADABLE);
            }
            long total = 0;
            try (OutputStream out = new FileOutputStream(target)) {
                final byte[] buffer = new byte[64 * 1024];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    total += read;
                    if (total > MAX_BYTES) {
                        out.close();
                        deleteDir(dir);
                        return new Result(null, Problem.TOO_LARGE);
                    }
                    out.write(buffer, 0, read);
                }
            }
        } catch (IOException | RuntimeException e) {
            LogUtils.w("TaskListFiles: could not copy the file: " + e);
            deleteDir(dir);
            return new Result(null, Problem.UNREADABLE);
        }
        return new Result(new TaskLists.TaskFile(SCHEME + folder + "/" + name, name), null);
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
            LogUtils.w("TaskListFiles: no file name: " + e);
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
                    LogUtils.w("TaskListFiles: could not delete " + f.getName());
                }
            }
        }
        if (!dir.delete() && dir.exists()) {
            LogUtils.w("TaskListFiles: could not delete a folder");
        }
    }
}
