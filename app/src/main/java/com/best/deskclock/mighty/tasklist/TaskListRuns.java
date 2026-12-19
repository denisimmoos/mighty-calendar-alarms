// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.utils.LogUtils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The task lists that popped up for an alarm, with their ticks: a list closed with X keeps its
 * ticks, also when the snoozed alarm rings again, until OK. Kept by alarm id for a day, with
 * the event it belongs to: alarm ids are given again to new alarms (#80).
 * <p>
 * This is the state of this phone, not a setting: it is in its own file, outside the backup.
 */
public final class TaskListRuns {

    private static final String PREFS_NAME = "task_list_runs";
    private static final String KEY_RUNS = "runs";

    /** How long a run is kept after it popped up. */
    static final long KEEP_MILLIS = 24L * 60 * 60 * 1000;

    /** One task list shown for one alarm. The tasks are copied, so a later edit of the list changes nothing here. */
    public static final class Run {
        public long alarmId;
        public long profileId;
        public String profileName = "";
        public String eventKey = "";
        public String eventTitle = "";
        public String listName = "";
        public List<String> tasks = new ArrayList<>();
        /** One per task, {@link TaskLists.TaskFile#NONE} where the task has no file. */
        public List<TaskLists.TaskFile> files = new ArrayList<>();
        /** The list's picked contacts, see {@link TaskLists.TaskList#contacts()}. */
        public Map<String, String> contacts = new TreeMap<>();
        public boolean[] ticks = new boolean[0];
        public boolean done;
        /** A test from the list editor: no notification, nothing in the alarm log. */
        public boolean test;
        public long created;
        /** The list it was made from, to find its "comes back" choice (#114); 0 if unknown. */
        public long listId;
        /** When the list comes back to the front after X (#114); 0 if it doesn't. */
        public long nextBack;
        /** When it last came back by itself (#114); 0 if never. */
        public long lastBack;

        public int tickedCount() {
            int n = 0;
            for (boolean tick : ticks) {
                if (tick) {
                    n++;
                }
            }
            return n;
        }

        /** @return the file of task {@code index}, or {@link TaskLists.TaskFile#NONE} */
        public TaskLists.TaskFile file(int index) {
            return files != null && index >= 0 && index < files.size() && files.get(index) != null
                ? files.get(index) : TaskLists.TaskFile.NONE;
        }

        /** @return the contact lookup link of a number picked with Add contact, or {@code null} */
        @Nullable
        public String contact(String number) {
            final String key = TaskLists.numberKey(number);
            return contacts == null || key.isEmpty() ? null : contacts.get(key);
        }

        public boolean allTicked() {
            return tickedCount() == tasks.size();
        }

        JSONObject toJson() throws JSONException {
            final JSONArray taskArray = new JSONArray();
            final JSONArray tickArray = new JSONArray();
            final JSONArray fileArray = new JSONArray();
            for (int i = 0; i < tasks.size(); i++) {
                taskArray.put(tasks.get(i));
                tickArray.put(i < ticks.length && ticks[i]);
                fileArray.put(TaskLists.fileToJson(file(i)));
            }
            final JSONObject json = new JSONObject().put("alarmId", alarmId).put("profileId", profileId)
                .put("profileName", profileName).put("eventKey", eventKey).put("eventTitle", eventTitle)
                .put("listName", listName).put("tasks", taskArray).put("ticks", tickArray).put("files", fileArray)
                .put("done", done).put("test", test).put("created", created);
            if (listId > 0) {
                json.put("listId", listId);
            }
            if (nextBack > 0) {
                json.put("nextBack", nextBack);
            }
            if (lastBack > 0) {
                json.put("lastBack", lastBack);
            }
            if (contacts != null && !contacts.isEmpty()) {
                json.put("contacts", TaskLists.contactsToJson(contacts));
            }
            return json;
        }

        static Run fromJson(JSONObject json) {
            final Run run = new Run();
            run.alarmId = json.optLong("alarmId");
            run.profileId = json.optLong("profileId");
            run.profileName = json.optString("profileName", "");
            run.eventKey = json.optString("eventKey", "");
            run.eventTitle = json.optString("eventTitle", "");
            run.listName = json.optString("listName", "");
            final JSONArray taskArray = json.optJSONArray("tasks");
            final JSONArray tickArray = json.optJSONArray("ticks");
            final JSONArray fileArray = json.optJSONArray("files");
            final int count = taskArray == null ? 0 : taskArray.length();
            run.ticks = new boolean[count];
            for (int i = 0; i < count; i++) {
                run.tasks.add(taskArray.optString(i, ""));
                run.ticks[i] = tickArray != null && tickArray.optBoolean(i, false);
                run.files.add(TaskLists.fileFromJson(fileArray == null ? null : fileArray.optJSONObject(i)));
            }
            run.contacts = TaskLists.contactsFromJson(json.optJSONObject("contacts"));
            run.done = json.optBoolean("done");
            run.test = json.optBoolean("test");
            run.created = json.optLong("created");
            run.listId = json.optLong("listId");
            run.nextBack = json.optLong("nextBack");
            run.lastBack = json.optLong("lastBack");
            return run;
        }
    }

    private TaskListRuns() {
    }

    private static SharedPreferences prefs(Context context) {
        return DeskClockApplication.getDeviceSharedPreferences(context, PREFS_NAME);
    }

    /** @return the run of this alarm, or {@code null} */
    @Nullable
    public static synchronized Run get(Context context, long alarmId) {
        for (Run run : load(context)) {
            if (run.alarmId == alarmId) {
                return run;
            }
        }
        return null;
    }

    /** @return all runs of the last day */
    @NonNull
    public static synchronized List<Run> getAll(Context context) {
        final List<Run> runs = load(context);
        final long now = System.currentTimeMillis();
        runs.removeIf(run -> now - run.created >= KEEP_MILLIS);
        return runs;
    }

    /** Saves the run, replacing the one of the same alarm; runs older than a day go. */
    public static synchronized void put(Context context, Run run) {
        final List<Run> runs = load(context);
        runs.removeIf(old -> old.alarmId == run.alarmId);
        runs.add(run);
        store(context, runs, System.currentTimeMillis());
    }

    /** Forgets the run of this alarm, if there is one. */
    public static synchronized void remove(Context context, long alarmId) {
        final List<Run> runs = load(context);
        if (runs.removeIf(old -> old.alarmId == alarmId)) {
            store(context, runs, System.currentTimeMillis());
        }
    }

    @NonNull
    private static List<Run> load(Context context) {
        final List<Run> runs = new ArrayList<>();
        try {
            final JSONArray array = new JSONArray(prefs(context).getString(KEY_RUNS, "[]"));
            for (int i = 0; i < array.length(); i++) {
                runs.add(Run.fromJson(array.getJSONObject(i)));
            }
        } catch (JSONException e) {
            LogUtils.e("TaskListRuns: unreadable", e);
        }
        return runs;
    }

    private static void store(Context context, List<Run> runs, long now) {
        final JSONArray array = new JSONArray();
        try {
            for (Iterator<Run> it = runs.iterator(); it.hasNext(); ) {
                final Run run = it.next();
                if (now - run.created >= KEEP_MILLIS) {
                    it.remove();
                } else {
                    array.put(run.toJson());
                }
            }
        } catch (JSONException e) {
            LogUtils.e("TaskListRuns: could not write", e);
        }
        prefs(context).edit().putString(KEY_RUNS, array.toString()).apply();
    }
}
