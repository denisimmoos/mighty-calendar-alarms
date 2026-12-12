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
import java.util.Collections;
import java.util.List;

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

    /** Most tasks a list can have: the pop-up stays easy to tick. */
    public static final int MAX_TASKS = 30;

    /** One list. {@code tasks} never contains empty texts. */
    public record TaskList(long id, @NonNull String name, @NonNull List<String> tasks) {

        public TaskList {
            tasks = Collections.unmodifiableList(new ArrayList<>(tasks));
        }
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
            prefs.edit().putString(KEY_TASK_LISTS, toJson(preset)).apply();
            return preset;
        }
        return parse(prefs.getString(KEY_TASK_LISTS, ""));
    }

    /** @return the ready-made lists, in the phone's language: a pre-flight checklist and a grocery list */
    @NonNull
    static List<TaskList> presets(Context context) {
        return List.of(
            new TaskList(1, context.getString(com.best.deskclock.R.string.task_list_preset_flight),
                java.util.Arrays.asList(context.getResources().getStringArray(
                    com.best.deskclock.R.array.task_list_preset_flight_tasks))),
            new TaskList(2, context.getString(com.best.deskclock.R.string.task_list_preset_grocery),
                java.util.Arrays.asList(context.getResources().getStringArray(
                    com.best.deskclock.R.array.task_list_preset_grocery_tasks))));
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
     * @return the saved list, with its id
     */
    @NonNull
    public static TaskList save(Context context, TaskList list) {
        final List<TaskList> all = new ArrayList<>(getAll(context));
        final TaskList clean = new TaskList(list.id() > 0 ? list.id() : nextId(all),
            list.name().trim(), cleanTasks(list.tasks()));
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

    /** Deletes the list; profiles that use it show nothing until another list is picked. */
    public static void delete(Context context, long id) {
        final List<TaskList> all = new ArrayList<>(getAll(context));
        all.removeIf(list -> list.id() == id);
        write(context, all);
    }

    /** @return a copy of the list under a new id, named "{@code name}", after the others */
    @NonNull
    public static TaskList copy(Context context, TaskList list, String name) {
        return save(context, new TaskList(0, name, list.tasks()));
    }

    /** @return the tasks without empty ones and spaces around them, at most {@link #MAX_TASKS} */
    @NonNull
    static List<String> cleanTasks(List<String> tasks) {
        final List<String> clean = new ArrayList<>();
        for (String task : tasks) {
            final String text = task == null ? "" : task.trim();
            if (!text.isEmpty() && clean.size() < MAX_TASKS) {
                clean.add(text);
            }
        }
        return clean;
    }

    private static long nextId(List<TaskList> all) {
        long max = 0;
        for (TaskList list : all) {
            max = Math.max(max, list.id());
        }
        return max + 1;
    }

    private static void write(Context context, List<TaskList> all) {
        prefs(context).edit().putString(KEY_TASK_LISTS, toJson(all)).apply();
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
                final List<String> texts = new ArrayList<>();
                for (int t = 0; tasks != null && t < tasks.length(); t++) {
                    texts.add(tasks.optString(t, ""));
                }
                final long id = item.optLong("id", 0);
                if (id > 0) {
                    lists.add(new TaskList(id, item.optString("name", ""), cleanTasks(texts)));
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
                final JSONArray tasks = new JSONArray();
                for (String task : list.tasks()) {
                    tasks.put(task);
                }
                array.put(new JSONObject().put("id", list.id()).put("name", list.name()).put("tasks", tasks));
            }
        } catch (JSONException e) {
            LogUtils.e("TaskLists: could not write the lists", e);
        }
        return array.toString();
    }
}
