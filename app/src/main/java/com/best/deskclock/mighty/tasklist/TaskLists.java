// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;
import com.best.deskclock.mighty.calendar.CalendarAlarmSync;
import com.best.deskclock.mighty.tasker.CalendarTasker;
import com.best.deskclock.utils.LogUtils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * The task lists of Settings > Task lists: a name and its tasks, in the user's order. A profile
 * picks one by its id and shows it as a checklist when its alarm rings.
 * <p>
 * They are kept as one JSON setting, {@link #KEY_TASK_LISTS}, so the main backup has them like
 * every other setting and a restore brings back the same ids the profiles point to.
 */
public final class TaskLists {

    /** The lists as a JSON array of {"id", "name", "tasks": [..]}. In the backup. */
    public static final String KEY_TASK_LISTS = "key_task_lists";
    /**
     * The highest list id ever given out. A deleted list's id is never given again, so a profile
     * or an alarm that still points to it never gets another list by chance. In the backup like
     * every setting.
     */
    static final String KEY_TASK_LISTS_LAST_ID = "key_task_lists_last_id";

    /** Most tasks a list can have, in the editor and in an import. A fixed limit, no setting. */
    public static final int MAX_TASKS = 50;

    /** Most task lists: new, cloned and imported lists are refused beyond it. A fixed limit, no setting. */
    public static final int MAX_LISTS = 50;

    /**
     * A file on this phone linked to a task (picked with the file button), opened from the pop-up.
     * {@code uri} is a content link the app may keep reading; {@code name} is shown.
     */
    public record TaskFile(@NonNull String uri, @NonNull String name) {

        /** No file. */
        public static final TaskFile NONE = new TaskFile("", "");

        public TaskFile {
            uri = uri == null ? "" : uri.trim();
            name = name == null ? "" : name.trim();
        }

        public boolean isEmpty() {
            return uri.isEmpty();
        }
    }

    /**
     * Regex coupling of a list: switched on, it pops up at every upcoming alarm whose event title
     * the regex finds, in any profile, at the alarms chosen under "When". It has the lowest
     * priority: the alarm's own choice and the profile's list come first (see
     * {@link TaskListCoupling}). Off by default; "Off until" like every switch.
     *
     * @param regex    the title regex, case-insensitive like a profile's; never empty
     * @param when     the {@code CalendarTasker.WHEN_*} bits; never 0
     * @param offUntil while switched off: the time it turns on again by itself, else 0
     */
    public record Coupling(boolean enabled, @NonNull String regex, int when, long offUntil) {

        /** The regex a new coupling starts with: every alarm. */
        public static final String DEFAULT_REGEX = ".*";

        /** No coupling: switched off, with the starting values. */
        public static final Coupling OFF = new Coupling(false, DEFAULT_REGEX, CalendarTasker.WHEN_START, 0);

        public Coupling {
            regex = regex == null || regex.trim().isEmpty() ? DEFAULT_REGEX : regex;
            when &= CalendarTasker.WHEN_BEFORE_START | CalendarTasker.WHEN_START
                | CalendarTasker.WHEN_BEFORE_END | CalendarTasker.WHEN_END;
            if (when == 0) {
                when = CalendarTasker.WHEN_START;
            }
            offUntil = enabled ? 0 : Math.max(0, offUntil);
        }

        /** @return {@code true} if it couples now: switched on, or its "Off until" is over */
        public boolean isOn(long now) {
            return enabled || (offUntil > 0 && now >= offUntil);
        }

        /** @return the compiled regex, or {@code null} if it is not a valid regex */
        @Nullable
        public Pattern pattern() {
            // Like a profile's title regex: upper and lower case alike.
            try {
                return Pattern.compile(regex, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
            } catch (PatternSyntaxException e) {
                return null;
            }
        }
    }

    /**
     * When a list closed with X before it is done comes back to the front (#114): like the
     * settings (Settings > Task lists), with its own times, or never.
     *
     * @param mode          {@link #LIKE_SETTINGS}, {@link #OWN} or {@link #NEVER}
     * @param everyMinutes  with {@link #OWN}: how long after X it comes back
     * @param stopMinutes   with {@link #OWN}: how long after it popped up it stops coming back
     */
    public record BringBack(int mode, int everyMinutes, int stopMinutes) {

        public static final int LIKE_SETTINGS = 0;
        public static final int OWN = 1;
        public static final int NEVER = 2;

        /** Like the settings, with the settings' starting values for "own times". */
        public static final BringBack DEFAULT = new BringBack(LIKE_SETTINGS,
            TaskListBringBack.DEFAULT_EVERY_MINUTES, TaskListBringBack.DEFAULT_STOP_MINUTES);

        public BringBack {
            mode = mode == OWN || mode == NEVER ? mode : LIKE_SETTINGS;
            everyMinutes = TaskListBringBack.clampEvery(everyMinutes);
            stopMinutes = TaskListBringBack.clampStop(stopMinutes);
        }
    }

    /**
     * One list. {@code tasks} never contains empty texts; {@code files} has one entry per task,
     * {@link TaskFile#NONE} where no file is linked. {@code contacts}: the phone's contact of a
     * number picked with Add contact, by {@link #numberKey}, as a contact lookup link; the edit
     * button opens that contact.
     */
    public record TaskList(long id, @NonNull String name, @NonNull List<String> tasks, @NonNull List<TaskFile> files,
            @NonNull Map<String, String> contacts, @NonNull Coupling coupling, @NonNull BringBack bringBack) {

        public TaskList {
            tasks = Collections.unmodifiableList(new ArrayList<>(tasks));
            files = Collections.unmodifiableList(alignFiles(files, tasks.size()));
            contacts = contacts == null ? Map.of() : Collections.unmodifiableMap(new TreeMap<>(contacts));
            coupling = coupling == null ? Coupling.OFF : coupling;
            bringBack = bringBack == null ? BringBack.DEFAULT : bringBack;
        }

        /** A list that comes back like the settings. */
        public TaskList(long id, @NonNull String name, @NonNull List<String> tasks, @NonNull List<TaskFile> files,
                @NonNull Map<String, String> contacts, @NonNull Coupling coupling) {
            this(id, name, tasks, files, contacts, coupling, BringBack.DEFAULT);
        }

        /** A list without regex coupling. */
        public TaskList(long id, @NonNull String name, @NonNull List<String> tasks, @NonNull List<TaskFile> files,
                @NonNull Map<String, String> contacts) {
            this(id, name, tasks, files, contacts, Coupling.OFF);
        }

        /** A list without picked contacts. */
        public TaskList(long id, @NonNull String name, @NonNull List<String> tasks, @NonNull List<TaskFile> files) {
            this(id, name, tasks, files, Map.of());
        }

        /** A list without files. */
        public TaskList(long id, @NonNull String name, @NonNull List<String> tasks) {
            this(id, name, tasks, List.of());
        }

        /** @return the file of task {@code index}, or {@link TaskFile#NONE} */
        @NonNull
        public TaskFile file(int index) {
            return index >= 0 && index < files.size() ? files.get(index) : TaskFile.NONE;
        }
    }

    /**
     * @return the number with only its digits and a leading +, the same for "+41 44 777 77 77"
     * as typed and "+41447777777" as tapped
     */
    @NonNull
    public static String numberKey(@Nullable String number) {
        return number == null ? "" : number.replaceAll("[^+0-9]", "");
    }

    /** @return the contacts whose number is still in one of the tasks */
    @NonNull
    static Map<String, String> contactsInTasks(@Nullable Map<String, String> contacts, List<String> tasks) {
        final Map<String, String> kept = new TreeMap<>();
        if (contacts == null) {
            return kept;
        }
        for (Map.Entry<String, String> contact : contacts.entrySet()) {
            final String key = contact.getKey();
            if (key == null || key.isEmpty() || contact.getValue() == null || contact.getValue().isEmpty()) {
                continue;
            }
            for (String task : tasks) {
                if (numberKey(task).contains(key)) {
                    kept.put(key, contact.getValue());
                    break;
                }
            }
        }
        return kept;
    }

    /** @return {@code files} with exactly {@code size} entries, missing ones {@link TaskFile#NONE} */
    @NonNull
    static List<TaskFile> alignFiles(@Nullable List<TaskFile> files, int size) {
        final List<TaskFile> aligned = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            final TaskFile file = files != null && i < files.size() ? files.get(i) : null;
            aligned.add(file == null ? TaskFile.NONE : file);
        }
        return aligned;
    }

    private TaskLists() {
    }

    private static SharedPreferences prefs(Context context) {
        return DeskClockApplication.getDefaultSharedPreferences(context);
    }

    /** @return all lists, in the order they were made */
    @NonNull
    public static List<TaskList> getAll(Context context) {
        final SharedPreferences prefs = prefs(context);
        if (!prefs.contains(KEY_TASK_LISTS)) {
            // First use: the ready-made lists, editable, clonable and deletable like any other.
            // Once saved they are the user's: a deleted one never comes back.
            final List<TaskList> preset = presets(context);
            prefs.edit().putString(KEY_TASK_LISTS, toJson(preset))
                .putLong(KEY_TASK_LISTS_LAST_ID, Math.max(prefs.getLong(KEY_TASK_LISTS_LAST_ID, 0),
                    nextId(preset, 0) - 1))
                .apply();
            return preset;
        }
        return parse(prefs.getString(KEY_TASK_LISTS, ""));
    }

    /** @return the ready-made lists, in the phone's language: a pre-flight checklist and a grocery list */
    @NonNull
    static List<TaskList> presets(Context context) {
        return List.of(
            new TaskList(1, context.getString(R.string.task_list_preset_flight),
                Arrays.asList(context.getResources().getStringArray(
                    R.array.task_list_preset_flight_tasks))),
            new TaskList(2, context.getString(R.string.task_list_preset_grocery),
                Arrays.asList(context.getResources().getStringArray(
                    R.array.task_list_preset_grocery_tasks))));
    }

    /** @return the list with this id, or {@code null} if there is none (deleted, or 0) */
    @Nullable
    public static TaskList get(Context context, long id) {
        if (id <= 0) {
            return null;
        }
        for (TaskList list : getAll(context)) {
            if (list.id() == id) {
                return list;
            }
        }
        return null;
    }

    /**
     * Saves a list: a new one (id 0) gets the next free id and goes to the end, an existing one
     * keeps its place. Empty tasks are left out.
     *
     * @return the saved list, with its id, or {@code null} if it is new and there are already
     * {@link #MAX_LISTS} lists
     */
    @Nullable
    public static TaskList save(Context context, TaskList list) {
        final List<TaskList> all = new ArrayList<>(getAll(context));
        if (list.id() <= 0 && all.size() >= MAX_LISTS) {
            return null;
        }
        final long id = list.id() > 0 ? list.id() : nextId(all, prefs(context).getLong(KEY_TASK_LISTS_LAST_ID, 0));
        if (id > prefs(context).getLong(KEY_TASK_LISTS_LAST_ID, 0)) {
            prefs(context).edit().putLong(KEY_TASK_LISTS_LAST_ID, id).apply();
        }
        final TaskList clean = clean(id, list.name(), list.tasks(), list.files(), list.contacts(), list.coupling(),
            list.bringBack());
        boolean replaced = false;
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id() == clean.id()) {
                all.set(i, clean);
                replaced = true;
                break;
            }
        }
        if (!replaced) {
            all.add(clean);
        }
        write(context, all);
        return clean;
    }

    /**
     * Deletes the list; profiles that use it show nothing until another list is picked. Its id is
     * never given to a new list, so such a profile never shows another list by chance (#79).
     */
    public static void delete(Context context, long id) {
        final List<TaskList> all = new ArrayList<>(getAll(context));
        all.removeIf(list -> list.id() == id);
        if (id > prefs(context).getLong(KEY_TASK_LISTS_LAST_ID, 0)) {
            prefs(context).edit().putLong(KEY_TASK_LISTS_LAST_ID, id).apply();
        }
        write(context, all);
        // Alarms that had this list of their own follow their profile again.
        CalendarAlarmSync.clearEventTaskList(context, id);
    }

    /**
     * Puts the lists in this order (Settings > Task lists, by the drag handle). Lists missing from
     * {@code ids} keep their place after the others.
     */
    public static void reorder(Context context, List<Long> ids) {
        final List<TaskList> all = new ArrayList<>(getAll(context));
        final List<TaskList> sorted = new ArrayList<>();
        for (long id : ids) {
            for (TaskList list : all) {
                if (list.id() == id && !sorted.contains(list)) {
                    sorted.add(list);
                }
            }
        }
        for (TaskList list : all) {
            if (!sorted.contains(list)) {
                sorted.add(list);
            }
        }
        write(context, sorted);
    }

    /** @return {@code true} if there are {@link #MAX_LISTS} lists: no new one can be made */
    public static boolean isFull(Context context) {
        return getAll(context).size() >= MAX_LISTS;
    }

    /** @return a copy of the list under a new id, named "{@code name}", after the others, or {@code null} if full */
    @Nullable
    public static TaskList copy(Context context, TaskList list, String name) {
        return save(context, new TaskList(0, name, list.tasks(), list.files(), list.contacts(), list.coupling(),
            list.bringBack()));
    }

    /**
     * @return the list without empty tasks and spaces around texts, at most {@link #MAX_TASKS}
     * tasks; each file stays with its task, a picked contact as long as a task has its number
     */
    @NonNull
    static TaskList clean(long id, String name, List<String> tasks, List<TaskFile> files) {
        return clean(id, name, tasks, files, null);
    }

    /** @see #clean(long, String, List, List) */
    @NonNull
    static TaskList clean(long id, String name, List<String> tasks, List<TaskFile> files,
            @Nullable Map<String, String> contacts) {
        return clean(id, name, tasks, files, contacts, Coupling.OFF);
    }

    /** @see #clean(long, String, List, List) */
    @NonNull
    static TaskList clean(long id, String name, List<String> tasks, List<TaskFile> files,
            @Nullable Map<String, String> contacts, @Nullable Coupling coupling) {
        return clean(id, name, tasks, files, contacts, coupling, BringBack.DEFAULT);
    }

    /** @see #clean(long, String, List, List) */
    @NonNull
    static TaskList clean(long id, String name, List<String> tasks, List<TaskFile> files,
            @Nullable Map<String, String> contacts, @Nullable Coupling coupling, @Nullable BringBack bringBack) {
        final List<String> cleanTasks = new ArrayList<>();
        final List<TaskFile> cleanFiles = new ArrayList<>();
        for (int i = 0; i < tasks.size(); i++) {
            final String text = tasks.get(i) == null ? "" : tasks.get(i).trim();
            if (!text.isEmpty() && cleanTasks.size() < MAX_TASKS) {
                cleanTasks.add(text);
                cleanFiles.add(files != null && i < files.size() && files.get(i) != null ? files.get(i) : TaskFile.NONE);
            }
        }
        return new TaskList(id, name == null ? "" : name.trim(), cleanTasks, cleanFiles,
            contactsInTasks(contacts, cleanTasks), coupling, bringBack);
    }

    /** @return the tasks without empty ones and spaces around them, at most {@link #MAX_TASKS} */
    @NonNull
    static List<String> cleanTasks(List<String> tasks) {
        return clean(0, "", tasks, null).tasks();
    }

    @VisibleForTesting
    static long nextId(List<TaskList> all, long lastId) {
        long max = Math.max(0, lastId);
        for (TaskList list : all) {
            max = Math.max(max, list.id());
        }
        return max + 1;
    }

    private static void write(Context context, List<TaskList> all) {
        final Set<String> before = fileUris(parse(prefs(context).getString(KEY_TASK_LISTS, "")));
        prefs(context).edit().putString(KEY_TASK_LISTS, toJson(all)).apply();
        before.removeAll(fileUris(all));
        dropFiles(context, before);
    }

    /** @return the links of every file linked in these lists */
    @NonNull
    public static Set<String> fileUris(List<TaskList> lists) {
        final Set<String> uris = new HashSet<>();
        for (TaskList list : lists) {
            for (TaskFile file : list.files()) {
                if (!file.isEmpty()) {
                    uris.add(file.uri());
                }
            }
        }
        return uris;
    }

    /**
     * Files picked in the editor that was left without saving: deleted unless a list links them.
     */
    public static void dropUnlinked(Context context, Set<String> picked) {
        final Set<String> unused = new HashSet<>(picked);
        unused.removeAll(fileUris(getAll(context)));
        dropFiles(context, unused);
    }

    /**
     * Files no list links any more: copies are deleted; an older link to another app's file gives
     * its lasting read access back (Android keeps only a limited number per app).
     */
    private static void dropFiles(Context context, Set<String> uris) {
        TaskListFiles.delete(context, uris);
        for (String uri : uris) {
            if (uri.startsWith(TaskListFiles.SCHEME) || uri.startsWith(TaskListApps.SCHEME)
                || uri.startsWith(TaskListApps.SHORTCUT_SCHEME)) {
                continue;
            }
            try {
                context.getContentResolver().releasePersistableUriPermission(Uri.parse(uri),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (RuntimeException e) {
                // Never held, or already given back.
            }
        }
    }

    /** @return the lists of a stored value; an unreadable value gives no lists */
    @NonNull
    static List<TaskList> parse(@Nullable String json) {
        final List<TaskList> lists = new ArrayList<>();
        if (json == null || json.isEmpty()) {
            return lists;
        }
        try {
            final JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++) {
                final JSONObject item = array.getJSONObject(i);
                final JSONArray tasks = item.optJSONArray("tasks");
                final JSONArray fileArray = item.optJSONArray("files");
                final List<String> texts = new ArrayList<>();
                final List<TaskFile> files = new ArrayList<>();
                for (int t = 0; tasks != null && t < tasks.length(); t++) {
                    texts.add(tasks.optString(t, ""));
                    files.add(fileFromJson(fileArray == null ? null : fileArray.optJSONObject(t)));
                }
                final long id = item.optLong("id", 0);
                if (id > 0) {
                    lists.add(clean(id, item.optString("name", ""), texts, files,
                        contactsFromJson(item.optJSONObject("contacts")),
                        couplingFromJson(item.optJSONObject("coupling")),
                        bringBackFromJson(item.optJSONObject("bringBack"))));
                }
            }
        } catch (JSONException e) {
            LogUtils.e("TaskLists: unreadable lists", e);
        }
        return lists;
    }

    @NonNull
    static String toJson(List<TaskList> lists) {
        final JSONArray array = new JSONArray();
        try {
            for (TaskList list : lists) {
                // Texts stay a plain array, so older versions still read the lists of a backup.
                final JSONArray tasks = new JSONArray();
                final JSONArray files = new JSONArray();
                boolean anyFile = false;
                for (int i = 0; i < list.tasks().size(); i++) {
                    tasks.put(list.tasks().get(i));
                    files.put(fileToJson(list.file(i)));
                    anyFile |= !list.file(i).isEmpty();
                }
                final JSONObject item = new JSONObject().put("id", list.id()).put("name", list.name())
                    .put("tasks", tasks);
                if (anyFile) {
                    item.put("files", files);
                }
                if (!list.contacts().isEmpty()) {
                    item.put("contacts", contactsToJson(list.contacts()));
                }
                if (!Coupling.OFF.equals(list.coupling())) {
                    item.put("coupling", couplingToJson(list.coupling()));
                }
                if (!BringBack.DEFAULT.equals(list.bringBack())) {
                    item.put("bringBack", new JSONObject().put("mode", list.bringBack().mode())
                        .put("every", list.bringBack().everyMinutes()).put("stop", list.bringBack().stopMinutes()));
                }
                array.put(item);
            }
        } catch (JSONException e) {
            LogUtils.e("TaskLists: could not write the lists", e);
        }
        return array.toString();
    }

    /** @return the picked contacts of a stored entry; none without one */
    @NonNull
    static Map<String, String> contactsFromJson(@Nullable JSONObject json) {
        final Map<String, String> contacts = new TreeMap<>();
        if (json != null) {
            for (Iterator<String> keys = json.keys(); keys.hasNext(); ) {
                final String key = keys.next();
                contacts.put(key, json.optString(key, ""));
            }
        }
        return contacts;
    }

    @NonNull
    static JSONObject contactsToJson(Map<String, String> contacts) throws JSONException {
        final JSONObject json = new JSONObject();
        for (Map.Entry<String, String> contact : contacts.entrySet()) {
            json.put(contact.getKey(), contact.getValue());
        }
        return json;
    }

    /** @return the "comes back" choice of a stored entry; like the settings without one */
    @NonNull
    static BringBack bringBackFromJson(@Nullable JSONObject json) {
        return json == null ? BringBack.DEFAULT : new BringBack(json.optInt("mode", BringBack.LIKE_SETTINGS),
            json.optInt("every", TaskListBringBack.DEFAULT_EVERY_MINUTES),
            json.optInt("stop", TaskListBringBack.DEFAULT_STOP_MINUTES));
    }

    /** @return the regex coupling of a stored entry; {@link Coupling#OFF} without one */
    @NonNull
    static Coupling couplingFromJson(@Nullable JSONObject json) {
        return json == null ? Coupling.OFF : new Coupling(json.optBoolean("enabled", false),
            json.optString("regex", Coupling.DEFAULT_REGEX), json.optInt("when", CalendarTasker.WHEN_START),
            json.optLong("offUntil", 0));
    }

    @NonNull
    static JSONObject couplingToJson(Coupling coupling) throws JSONException {
        return new JSONObject().put("enabled", coupling.enabled()).put("regex", coupling.regex())
            .put("when", coupling.when()).put("offUntil", coupling.offUntil());
    }

    /** @return the file of a stored entry, {@link TaskFile#NONE} for none */
    @NonNull
    static TaskFile fileFromJson(@Nullable JSONObject json) {
        return json == null ? TaskFile.NONE : new TaskFile(json.optString("uri", ""), json.optString("name", ""));
    }

    /** @return the stored entry of a file, {@link JSONObject#NULL} for none */
    static Object fileToJson(TaskFile file) throws JSONException {
        return file.isEmpty() ? JSONObject.NULL : new JSONObject().put("uri", file.uri()).put("name", file.name());
    }
}
