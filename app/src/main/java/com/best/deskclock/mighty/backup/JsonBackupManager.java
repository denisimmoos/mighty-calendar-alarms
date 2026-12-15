// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.backup;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.UriPermission;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import androidx.annotation.Nullable;
import androidx.documentfile.provider.DocumentFile;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.utils.BackupAndRestoreUtils;
import com.best.deskclock.utils.LogUtils;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.OutputStream;
import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Writes full backups (the same ZIP as the manual backup in the settings: settings, timers,
 * calendar alarm profiles, fonts and images) into a user-selected folder (via
 * {@code ACTION_OPEN_DOCUMENT_TREE}), so they can be restored with the settings' restore.
 * <p>
 * Two kinds of files are written on every export:
 * <ul>
 *     <li>A dated file, e.g. {@code MightyCalendarAlarms-backup-Pixel-2026-07-22_16-30-00.zip},
 *     including the device name, rotated so that only the most recent
 *     {@value #MAX_DATED_BACKUPS} dated files are kept.</li>
 *     <li>{@code MightyCalendarAlarms-backup-latest.zip}, always overwritten with the most recent export.</li>
 * </ul>
 */
public final class JsonBackupManager {

    private static final String PREFS_NAME = "mighty_backup_prefs";
    public static final String KEY_TREE_URI = "backup_tree_uri";
    public static final String KEY_SCHEDULE_ENABLED = "backup_schedule_enabled";
    public static final String KEY_INTERVAL_HOURS = "backup_interval_hours";

    private static final int MAX_DATED_BACKUPS = 14;
    // Own prefix so other apps can share the folder without overwriting these files.
    private static final String FILE_PREFIX = "MightyCalendarAlarms-backup-";
    // Name used before the app was called "Mighty Calendar Alarms". Dated files with it still
    // count towards MAX_DATED_BACKUPS, so they are cleaned up over time.
    private static final String OLD_FILE_PREFIX = "MightyCalendarAlarm-backup-";
    private static final String FILE_SUFFIX = ".zip";
    /** Backups made before a reset; not rotated, since FILE_PREFIX does not match it. */
    static final String BEFORE_RESET_PREFIX = "MightyCalendarAlarms-before-reset-";
    private static final String LATEST_FILE_NAME = FILE_PREFIX + "latest" + FILE_SUFFIX;
    private static final String MIME_ZIP = "application/zip";

    private JsonBackupManager() {
    }

    private static SharedPreferences prefs(Context context) {
        return DeskClockApplication.getDeviceSharedPreferences(context, PREFS_NAME);
    }

    public static void setTreeUri(Context context, Uri treeUri) {
        prefs(context).edit().putString(KEY_TREE_URI, treeUri == null ? null : treeUri.toString()).apply();
    }

    public static Uri getTreeUri(Context context) {
        final String value = prefs(context).getString(KEY_TREE_URI, null);
        return value == null ? null : Uri.parse(value);
    }

    public static void setScheduleEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_SCHEDULE_ENABLED, enabled).apply();
    }

    public static boolean isScheduleEnabled(Context context) {
        return prefs(context).getBoolean(KEY_SCHEDULE_ENABLED, false);
    }

    public static void setIntervalHours(Context context, int hours) {
        prefs(context).edit().putInt(KEY_INTERVAL_HOURS, hours).apply();
    }

    public static int getIntervalHours(Context context) {
        return prefs(context).getInt(KEY_INTERVAL_HOURS, 24);
    }

    /**
     * @return the automatic backup settings for the full backup.
     */
    public static JSONObject exportSettings(Context context) throws JSONException {
        final JSONObject json = new JSONObject();
        json.put(KEY_SCHEDULE_ENABLED, isScheduleEnabled(context));
        json.put(KEY_INTERVAL_HOURS, getIntervalHours(context));
        final Uri treeUri = getTreeUri(context);
        if (treeUri != null) {
            json.put(KEY_TREE_URI, treeUri.toString());
        }
        return json;
    }

    /**
     * Restores the automatic backup settings and schedules the backup again. The backup folder
     * is only taken over if this phone still has access to it, which is the case on the phone
     * the backup was made on.
     */
    public static void restoreSettings(Context context, @Nullable JSONObject json) {
        if (json == null) {
            return;
        }
        setIntervalHours(context, json.optInt(KEY_INTERVAL_HOURS, getIntervalHours(context)));
        setScheduleEnabled(context, json.optBoolean(KEY_SCHEDULE_ENABLED, isScheduleEnabled(context)));
        final String tree = json.optString(KEY_TREE_URI, "");
        if (!tree.isEmpty() && hasFolderAccess(context, Uri.parse(tree))) {
            setTreeUri(context, Uri.parse(tree));
        }
        try {
            if (isScheduleEnabled(context)) {
                BackupWorker.schedulePeriodic(context, getIntervalHours(context));
            } else {
                BackupWorker.cancel(context);
            }
        } catch (IllegalStateException e) {
            // WorkManager is not ready: the next start schedules it again (#103).
            DeskClockApplication.forgetAppStart(context);
            LogUtils.e("JsonBackupManager: could not schedule the backup", e);
        }
    }

    /**
     * @return {@code true} if the app may still write to the folder.
     */
    public static boolean hasFolderAccess(Context context, Uri treeUri) {
        for (UriPermission permission : context.getContentResolver().getPersistedUriPermissions()) {
            if (permission.getUri().equals(treeUri) && permission.isWritePermission()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Performs an export right now. Safe to call from a background thread.
     *
     * @return {@code true} if the export succeeded.
     */
    public static boolean exportNow(Context context) {
        final boolean ok = export(context);
        recordResult(context, ok, System.currentTimeMillis());
        return ok;
    }

    // When the last automatic or manual backup ran and whether it worked (issue #56). State of
    // this phone, not a setting: not in the backup (exportSettings names its keys).
    private static final String KEY_LAST_TIME = "backup_last_time";
    private static final String KEY_LAST_OK = "backup_last_ok";
    private static final String KEY_FAILURES = "backup_failures";
    /** After this many failed backups in a row, a notice tells the user. */
    public static final int NOTIFY_AFTER_FAILURES = 3;

    static void recordResult(Context context, boolean ok, long now) {
        final SharedPreferences prefs = prefs(context);
        prefs.edit()
            .putLong(KEY_LAST_TIME, now)
            .putBoolean(KEY_LAST_OK, ok)
            .putInt(KEY_FAILURES, ok ? 0 : prefs.getInt(KEY_FAILURES, 0) + 1)
            .apply();
    }

    /** @return when the last backup ran, 0 if none ran on this phone yet */
    public static long getLastBackupTime(Context context) {
        return prefs(context).getLong(KEY_LAST_TIME, 0);
    }

    /** @return {@code true} if the last backup worked */
    public static boolean wasLastBackupOk(Context context) {
        return prefs(context).getBoolean(KEY_LAST_OK, true);
    }

    /** @return how many backups failed in a row */
    public static int getFailures(Context context) {
        return prefs(context).getInt(KEY_FAILURES, 0);
    }

    /**
     * Forgets a backup folder this phone can't write to, for example one that came from the old
     * phone with Android's own restore (issue #56). The user picks it again in the settings.
     */
    public static void dropFolderWithoutAccess(Context context) {
        final Uri treeUri = getTreeUri(context);
        if (treeUri != null && !hasFolderAccess(context, treeUri)) {
            LogUtils.i("JsonBackupManager: no access to the backup folder, it is no longer used");
            setTreeUri(context, null);
        }
    }

    private static boolean export(Context context) {
        final Uri treeUri = getTreeUri(context);
        if (treeUri == null) {
            LogUtils.i("JsonBackupManager: no backup folder configured, skipping export");
            return false;
        }

        try {
            final DocumentFile dir = DocumentFile.fromTreeUri(context, treeUri);
            if (dir == null || !dir.canWrite()) {
                LogUtils.e("JsonBackupManager: backup folder is not writable");
                return false;
            }

            final String dateStamp = new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(new Date());
            final String devicePart = deviceNameForFile(context);
            writeBackupFile(context, dir, FILE_PREFIX + devicePart + "-" + dateStamp + FILE_SUFFIX);
            writeLatestBackupFile(context, dir);

            rotateOldBackups(dir);

            LogUtils.i("JsonBackupManager: export completed successfully");
            return true;
        } catch (Exception e) {
            LogUtils.e("JsonBackupManager: export failed", e);
            return false;
        }
    }

    /**
     * Writes a full backup into the automatic backup folder before a reset. Its own name
     * ({@code MightyCalendarAlarms-before-reset-…}) keeps it out of the rotation of dated backups,
     * so it is never deleted by later automatic backups. Safe to call from a background thread.
     *
     * @return the file name, or {@code null} if no folder is set or the export failed
     */
    @Nullable
    public static String exportBeforeReset(Context context) {
        final Uri treeUri = getTreeUri(context);
        if (treeUri == null) {
            return null;
        }

        try {
            final DocumentFile dir = DocumentFile.fromTreeUri(context, treeUri);
            if (dir == null || !dir.canWrite()) {
                LogUtils.e("JsonBackupManager: backup folder is not writable");
                return null;
            }

            final String dateStamp = new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(new Date());
            final String name = BEFORE_RESET_PREFIX + deviceNameForFile(context) + "-" + dateStamp + FILE_SUFFIX;
            writeBackupFile(context, dir, name);
            LogUtils.i("JsonBackupManager: backup before reset written");
            return name;
        } catch (Exception e) {
            LogUtils.e("JsonBackupManager: backup before reset failed", e);
            return null;
        }
    }

    /**
     * @return the device name (or model) made safe for a file name.
     */
    private static String deviceNameForFile(Context context) {
        String name = null;
        try {
            name = Settings.Global.getString(context.getContentResolver(),
                Settings.Global.DEVICE_NAME);
        } catch (Exception ignored) {
            // Fall back to the model below.
        }
        if (name == null || name.trim().isEmpty()) {
            name = Build.MODEL;
        }
        if (name == null) {
            return "Device";
        }
        final String sanitized = name.trim()
            .replaceAll("[\\\\/:*?\"<>|\\x00-\\x1F]", "_")
            .replaceAll("\\s+", " ")
            .trim();
        if (sanitized.isEmpty() || sanitized.equals(".") || sanitized.equals("..")) {
            return "Device";
        }
        return sanitized.length() > 80 ? sanitized.substring(0, 80).trim() : sanitized;
    }

    private static void writeBackupFile(Context context, DocumentFile dir, String name)
        throws IOException, JSONException {
        final DocumentFile existing = dir.findFile(name);
        if (existing != null) {
            existing.delete();
        }

        final DocumentFile file = dir.createFile(MIME_ZIP, name);
        if (file == null) {
            throw new IOException("Could not create backup file: " + name);
        }

        final ContentResolver cr = context.getContentResolver();
        try (OutputStream out = cr.openOutputStream(file.getUri())) {
            if (out == null) {
                throw new IOException("Could not open output stream for: " + name);
            }
            BackupAndRestoreUtils.writeFullBackup(context,
                DeskClockApplication.getDefaultSharedPreferences(context), out);
        }
    }

    /**
     * Replaces the latest backup only once the new one is complete, so a failed write never
     * leaves the folder without it: the old one is renamed away first and only deleted after the
     * new one is in place, or renamed back if that fails (issue #25).
     */
    private static void writeLatestBackupFile(Context context, DocumentFile dir) throws IOException, JSONException {
        final String partName = LATEST_FILE_NAME + ".part";
        final String previousName = LATEST_FILE_NAME + ".previous";
        final DocumentFile stalePart = dir.findFile(partName);
        if (stalePart != null) {
            stalePart.delete();
        }
        final DocumentFile stalePrevious = dir.findFile(previousName);
        if (stalePrevious != null) {
            // Left over from a write that stopped half-way: it is the latest backup if there is no other.
            if (dir.findFile(LATEST_FILE_NAME) == null) {
                stalePrevious.renameTo(LATEST_FILE_NAME);
            } else {
                stalePrevious.delete();
            }
        }
        // A type without a file extension, so the folder keeps the name exactly as given.
        final DocumentFile part = dir.createFile("application/octet-stream", partName);
        if (part == null) {
            writeBackupFile(context, dir, LATEST_FILE_NAME);
            return;
        }
        try (OutputStream out = context.getContentResolver().openOutputStream(part.getUri())) {
            if (out == null) {
                throw new IOException("Could not open output stream for: " + partName);
            }
            BackupAndRestoreUtils.writeFullBackup(context,
                DeskClockApplication.getDefaultSharedPreferences(context), out);
        } catch (IOException | JSONException | RuntimeException e) {
            part.delete();
            throw e;
        }

        // Keep the old latest backup until the new one is in place.
        DocumentFile previous = dir.findFile(LATEST_FILE_NAME);
        if (previous != null && !previous.renameTo(previousName)) {
            // The folder can't rename files: the old one has to go before the new one takes its name.
            previous.delete();
            previous = null;
        }
        if (part.renameTo(LATEST_FILE_NAME)) {
            if (previous != null) {
                previous.delete();
            }
            return;
        }
        // Some folders can't rename files; write the latest backup directly instead.
        part.delete();
        try {
            writeBackupFile(context, dir, LATEST_FILE_NAME);
        } catch (IOException | JSONException | RuntimeException e) {
            if (previous != null) {
                final DocumentFile broken = dir.findFile(LATEST_FILE_NAME);
                if (broken != null) {
                    broken.delete();
                }
                previous.renameTo(LATEST_FILE_NAME);
            }
            throw e;
        }
        if (previous != null) {
            previous.delete();
        }
    }

    /**
     * @return {@code true} for the dated automatic backups that rotation may delete; never the
     *     latest backup or a backup made before a reset
     */
    static boolean isRotated(String name) {
        return name != null && (name.startsWith(FILE_PREFIX) || name.startsWith(OLD_FILE_PREFIX))
            && name.endsWith(FILE_SUFFIX) && !name.equals(LATEST_FILE_NAME)
            && !name.equals(OLD_FILE_PREFIX + "latest" + FILE_SUFFIX);
    }

    private static void rotateOldBackups(DocumentFile dir) {
        final List<DocumentFile> dated = new ArrayList<>();
        for (DocumentFile file : dir.listFiles()) {
            final String name = file.getName();
            if (isRotated(file.getName())) {
                dated.add(file);
            }
        }

        // A folder may report no file date (0); then the time stamp in the name counts (issue #25).
        dated.sort((a, b) -> Long.compare(backupTime(a.getName(), a.lastModified()),
            backupTime(b.getName(), b.lastModified())));

        while (dated.size() > MAX_DATED_BACKUPS) {
            final DocumentFile oldest = dated.remove(0);
            oldest.delete();
        }
    }

    /**
     * When a backup was written: the file date, or, when the folder reports none, the time stamp
     * at the end of its name ({@code …-yyyy-MM-dd_HH-mm-ss.zip}). Read from the end, because the
     * device name and the old prefix come before it.
     *
     * @return the time in milliseconds, or 0 if neither is known
     */
    static long backupTime(String name, long lastModified) {
        if (lastModified > 0) {
            return lastModified;
        }
        final String stampFormat = "yyyy-MM-dd_HH-mm-ss";
        if (name == null || !name.endsWith(FILE_SUFFIX)
                || name.length() < stampFormat.length() + FILE_SUFFIX.length()) {
            return 0;
        }
        final int end = name.length() - FILE_SUFFIX.length();
        final String stamp = name.substring(end - stampFormat.length(), end);
        final SimpleDateFormat format = new SimpleDateFormat(stampFormat, Locale.US);
        format.setLenient(false);
        final ParsePosition position = new ParsePosition(0);
        final Date date = format.parse(stamp, position);
        return date == null || position.getIndex() != stamp.length() ? 0 : date.getTime();
    }
}
