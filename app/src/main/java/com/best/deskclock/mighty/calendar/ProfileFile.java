// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.annotation.VisibleForTesting;

import com.best.deskclock.BuildConfig;
import com.best.deskclock.R;
import com.best.deskclock.mighty.tasklist.TaskLists;
import com.best.deskclock.provider.CalendarProfile;

import org.json.JSONException;
import org.json.JSONObject;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;

/**
 * One calendar alarm profile as a file, to share it and import it again: {@code <name>.json.mca}.
 *
 * <p>The file is JSON: a format marker, its version, the app version that wrote it and the profile
 * with the field names of the backup ({@link CalendarProfileRestore#toJson}). Left out: the id, the
 * place in the list, the deleted mark, the times of the profile, and every "Off until" and timed
 * "Silence until" (a paused option is written as on). The task list goes by name, since ids differ
 * between phones.</p>
 */
public final class ProfileFile {

    /** What the file is; a file without it is refused. */
    @VisibleForTesting
    static final String FORMAT = "mighty-calendar-alarms-profile";

    /** The file format this version writes and the newest it reads. */
    @VisibleForTesting
    static final int VERSION = 1;

    /** The end of every profile file's name. */
    public static final String EXTENSION = ".json.mca";

    /** The type a profile file is shared and saved with: no app tries to show it or adds an extension. */
    public static final String MIME_TYPE = "application/octet-stream";

    /** Larger files are refused before they are read: a profile is a few kilobytes. */
    public static final int MAX_BYTES = 256 * 1024;

    /** Objects in objects a file may have; this version writes two. */
    private static final int MAX_DEPTH = 20;

    /** The longest file name, without the extension. */
    @VisibleForTesting
    static final int MAX_FILE_NAME = 60;

    private static final String KEY_FORMAT = "format";
    private static final String KEY_VERSION = "format_version";
    private static final String KEY_APP_VERSION = "app_version";
    private static final String KEY_PROFILE = "profile";
    /** The name of the profile's own task list, linked on import if a list of that name exists. */
    private static final String KEY_TASK_LIST_NAME = "task_list_name";

    /** Never in the file: they belong to this phone's list or are times of this phone. */
    private static final String[] NOT_SHARED = {
        "id",
        CalendarProfile.SORT_ORDER,
        CalendarProfile.DELETED_AT,
        CalendarProfile.CREATED_AT,
        CalendarProfile.UPDATED_AT,
        CalendarProfile.TASK_LIST_ID,
    };

    /** Each option that can be switched off until a set time, with its end time. */
    private static final String[][] PAUSES = {
        {CalendarProfile.ENABLED, CalendarProfile.OFF_UNTIL},
        {CalendarProfile.TASKER_ENABLED, CalendarProfile.TASKER_OFF_UNTIL},
        {CalendarProfile.TASK_LIST_ENABLED, CalendarProfile.TASK_LIST_OFF_UNTIL},
        {CalendarProfile.FOCUS_ENABLED, CalendarProfile.FOCUS_OFF_UNTIL},
    };

    private ProfileFile() {
    }

    /** A file that can't be imported, with the message for the user. */
    public static final class InvalidFileException extends Exception {

        @StringRes
        public final int message;

        InvalidFileException(@StringRes int message) {
            super();
            this.message = message;
        }
    }

    /**
     * @return a safe file name for a profile: {@code <name>.json.mca}. Only ASCII letters, digits,
     * {@code _}, {@code -} and {@code .} stay; umlauts become ae, oe, ue, ss, accents are dropped,
     * everything else (spaces, emoji, {@code / \ : * ? " < > |}) becomes one {@code _}.
     */
    @NonNull
    public static String fileName(@Nullable String profileName) {
        String name = profileName == null ? "" : profileName;
        name = name.replace("ä", "ae").replace("ö", "oe").replace("ü", "ue")
            .replace("Ä", "Ae").replace("Ö", "Oe").replace("Ü", "Ue").replace("ß", "ss");
        // é -> e: the accent becomes its own character, which the next step removes.
        name = Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        name = name.replaceAll("[^A-Za-z0-9._-]+", "_");
        // No dots or separators at the ends: a leading dot hides the file, a trailing one is
        // dropped by some systems.
        name = name.replaceAll("^[._-]+", "").replaceAll("[._-]+$", "");
        if (name.length() > MAX_FILE_NAME) {
            name = name.substring(0, MAX_FILE_NAME).replaceAll("[._-]+$", "");
        }
        return (name.isEmpty() ? "profile" : name) + EXTENSION;
    }

    /** @return the content of a profile's file */
    @NonNull
    public static String toText(Context context, CalendarProfile profile) throws JSONException {
        final JSONObject json = CalendarProfileRestore.toJson(profile);
        for (String[] pause : PAUSES) {
            // A paused option is on in the file: its pause ends at a time of this phone.
            if (json.optLong(pause[1]) > 0) {
                json.put(pause[0], 1);
            }
            json.remove(pause[1]);
        }
        // "Silence until" a set time ends at a time of this phone; silenced for good stays.
        if (json.optLong(CalendarProfile.SILENT_UNTIL) != CalendarProfile.SILENT_FOREVER) {
            json.remove(CalendarProfile.SILENT_UNTIL);
        }
        if (profile.taskListId > 0) {
            final TaskLists.TaskList list = TaskLists.get(context, profile.taskListId);
            if (list != null) {
                json.put(KEY_TASK_LIST_NAME, list.name());
            }
        }
        for (String key : NOT_SHARED) {
            json.remove(key);
        }
        return new JSONObject()
            .put(KEY_FORMAT, FORMAT)
            .put(KEY_VERSION, VERSION)
            .put(KEY_APP_VERSION, BuildConfig.VERSION_NAME)
            .put(KEY_PROFILE, json)
            .toString(2);
    }

    /**
     * @return the profile in a file's content, checked as a whole
     * @throws InvalidFileException if it is not a profile file or one of a newer format
     */
    @NonNull
    public static JSONObject parse(@Nullable String text) throws InvalidFileException {
        if (text == null || text.length() > MAX_BYTES) {
            throw new InvalidFileException(R.string.profile_import_not_a_profile);
        }
        if (isNestedTooDeep(text)) {
            throw new InvalidFileException(R.string.profile_import_not_a_profile);
        }
        final JSONObject file;
        try {
            file = new JSONObject(text);
        } catch (JSONException | StackOverflowError e) {
            throw new InvalidFileException(R.string.profile_import_not_a_profile);
        }
        if (!FORMAT.equals(file.optString(KEY_FORMAT))) {
            throw new InvalidFileException(R.string.profile_import_not_a_profile);
        }
        if (file.optInt(KEY_VERSION, 0) > VERSION) {
            throw new InvalidFileException(R.string.profile_import_newer);
        }
        final JSONObject profile = file.optJSONObject(KEY_PROFILE);
        if (profile == null || profile.optString(CalendarProfile.NAME).trim().isEmpty()) {
            throw new InvalidFileException(R.string.profile_import_not_a_profile);
        }
        return profile;
    }

    /**
     * The JSON parser calls itself for every level, so a file of only brackets would end the app
     * (#128). Brackets inside texts don't count.
     */
    private static boolean isNestedTooDeep(String text) {
        int depth = 0;
        boolean inText = false;
        for (int i = 0; i < text.length(); i++) {
            final char c = text.charAt(i);
            if (inText) {
                if (c == '\\') {
                    i++;
                } else if (c == '"') {
                    inText = false;
                }
            } else if (c == '"') {
                inText = true;
            } else if (c == '{' || c == '[') {
                if (++depth > MAX_DEPTH) {
                    return true;
                }
            } else if (c == '}' || c == ']') {
                depth--;
            }
        }
        return false;
    }

    /** @return the profile's name in a parsed file */
    @NonNull
    public static String nameOf(JSONObject profile) {
        return profile.optString(CalendarProfile.NAME).trim();
    }

    /**
     * @return the profile in the Calendar tab with this name (case ignored), or {@code null};
     * profiles in Settings > Deleted profiles don't count
     */
    @Nullable
    public static CalendarProfile findByName(ContentResolver cr, String name) {
        for (CalendarProfile profile : CalendarProfile.getProfiles(cr)) {
            if (profile.name != null && profile.name.trim().equalsIgnoreCase(name.trim())) {
                return profile;
            }
        }
        return null;
    }

    /** @return {@code name (2)}, {@code name (3)}, …: the first that no profile in the Calendar tab has */
    @NonNull
    public static String freeName(ContentResolver cr, String name) {
        final List<CalendarProfile> profiles = CalendarProfile.getProfiles(cr);
        for (int n = 2; ; n++) {
            final String candidate = String.format(Locale.ROOT, "%s (%d)", name, n);
            boolean taken = false;
            for (CalendarProfile profile : profiles) {
                if (profile.name != null && profile.name.trim().equalsIgnoreCase(candidate)) {
                    taken = true;
                    break;
                }
            }
            if (!taken) {
                return candidate;
            }
        }
    }

    /**
     * Adds the profile of a file as a new profile at the end of the list, or writes it over an
     * existing one, which keeps its place in the list, its history and its upcoming alarms' choices.
     * Then brings its alarms up to date. Must not run on the main thread.
     *
     * @param name        the name the profile gets
     * @param overwriteId the profile to write over, or {@link CalendarProfile#INVALID_ID} for a new one
     * @return the profile's id, or {@link CalendarProfile#INVALID_ID} if it could not be saved
     */
    public static long importProfile(Context context, JSONObject profile, String name, long overwriteId) {
        final ContentResolver cr = context.getContentResolver();
        final List<DeviceCalendars.CalendarInfo> calendars = DeviceCalendars.hasPermission(context)
            ? DeviceCalendars.getCalendars(context) : null;
        final ContentValues values = CalendarProfileRestore.toValues(context, profile, calendars);
        values.put(CalendarProfile.NAME, name);
        if (calendars == null) {
            // Calendars can't be read here: the file's calendar number could belong to another
            // calendar on this phone (#122). The profile asks for its calendar instead.
            values.put(CalendarProfile.CALENDAR_ID, -1L);
        }
        final long taskListId = taskListIdFor(context, profile.optString(KEY_TASK_LIST_NAME));
        values.put(CalendarProfile.TASK_LIST_ID, taskListId);
        if (taskListId == 0) {
            // No list of that name here: nothing to show when it rings.
            values.put(CalendarProfile.TASK_LIST_ENABLED, 0);
        }
        final long now = System.currentTimeMillis();
        values.put(CalendarProfile.UPDATED_AT, now);
        values.remove(CalendarProfile.SORT_ORDER);
        values.remove(CalendarProfile.DELETED_AT);

        final long id;
        if (overwriteId != CalendarProfile.INVALID_ID && CalendarProfile.getProfile(cr, overwriteId) != null) {
            values.remove(CalendarProfile.CREATED_AT);
            if (cr.update(CalendarProfile.getContentUri(overwriteId), values, null, null) == 0) {
                return CalendarProfile.INVALID_ID;
            }
            id = overwriteId;
        } else {
            values.put(CalendarProfile.CREATED_AT, now);
            values.put(CalendarProfile.SORT_ORDER, nextSortOrder(cr));
            values.put(CalendarProfile.DELETED_AT, 0);
            final Uri uri = cr.insert(CalendarProfile.CONTENT_URI, values);
            if (uri == null) {
                return CalendarProfile.INVALID_ID;
            }
            id = ContentUris.parseId(uri);
        }
        // Read back and save once more so out-of-range numbers are brought into range.
        final CalendarProfile saved = CalendarProfile.getProfile(cr, id);
        if (saved != null) {
            saved.updateProfile(cr);
        }
        CalendarAlarmSync.syncProfile(context, id);
        return id;
    }

    /** @return the place after the last profile, as {@link CalendarProfile#addProfile} gives it */
    private static int nextSortOrder(ContentResolver cr) {
        int last = 0;
        for (CalendarProfile other : CalendarProfile.getProfiles(cr)) {
            last = Math.max(last, other.sortOrder);
        }
        return last == 0 ? 0 : last + 1;
    }

    /** @return the id of the task list with this name, or 0 (none picked) if there is none */
    private static long taskListIdFor(Context context, String listName) {
        if (listName == null || listName.isEmpty()) {
            return 0;
        }
        for (TaskLists.TaskList list : TaskLists.getAll(context)) {
            if (list.name().equals(listName)) {
                return list.id();
            }
        }
        return 0;
    }
}
