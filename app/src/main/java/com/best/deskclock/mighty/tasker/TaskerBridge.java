// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasker;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Process;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.best.deskclock.utils.LogUtils;

import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;

/**
 * Talks to the Tasker app (#77) through the broadcast and activity that Tasker offers to other
 * apps, as described on tasker.joaoapps.com/invoketasks.html. No Tasker code or library is
 * included: this class only sends the documented intents.
 * <ul>
 *     <li>{@link #status}: is Tasker installed, may this app run tasks, is it switched on and does
 *     it allow access from other apps.</li>
 *     <li>{@link #createPickIntent}: Tasker's own list of tasks to pick one from.</li>
 *     <li>{@link #run}: starts a task by name with local variables; Tasker runs it on its own, the
 *     caller does not wait.</li>
 * </ul>
 */
public final class TaskerBridge {

    /** Tasker from the Play Store. */
    static final String PACKAGE_MARKET = "net.dinglisch.android.taskerm";
    /** Tasker bought directly from its website. */
    static final String PACKAGE_DIRECT = "net.dinglisch.android.tasker";

    /** Tasker's permission that lets other apps run tasks. */
    public static final String PERMISSION_RUN_TASKS = PACKAGE_DIRECT + ".PERMISSION_RUN_TASKS";

    static final String ACTION_TASK = PACKAGE_DIRECT + ".ACTION_TASK";
    static final String ACTION_TASK_SELECT = PACKAGE_DIRECT + ".ACTION_TASK_SELECT";
    static final String ACTION_OPEN_PREFS = PACKAGE_DIRECT + ".ACTION_OPEN_PREFS";

    static final String EXTRA_TASK_NAME = "task_name";
    static final String EXTRA_VERSION_NUMBER = "version_number";
    static final String VERSION_NUMBER = "1.1";
    static final String EXTRA_VAR_NAMES = "varNames";
    static final String EXTRA_VAR_VALUES = "varValues";
    /** Tasker's preferences screen: which tab to open. */
    static final String EXTRA_PREFS_TAB = "tno";
    /** The "Misc" tab, which has "Allow External Access". */
    static final int PREFS_TAB_MISC = 3;

    /** Tasker's settings, readable by apps that may run tasks. */
    static final Uri PREFS_URI = Uri.parse("content://" + PACKAGE_DIRECT + "/prefs");
    static final String PREF_ENABLED = "enabled";
    static final String PREF_EXTERNAL_ACCESS = "ext_access";

    /** Tasker's website: linked when Tasker is missing. */
    public static final String WEBSITE = "https://tasker.joaoapps.com";

    /** Prefix of every variable this app hands to a task. Tasker wants local variables in lower case. */
    public static final String VARIABLE_PREFIX = "%mca_";

    /** Whether a task can be started now, in the order they are checked. */
    public enum Status {
        /** Tasker is not installed. */
        NOT_INSTALLED,
        /** This app may not run tasks: the permission was not granted. */
        NO_PERMISSION,
        /** Tasker is switched off in its own settings. */
        TASKER_OFF,
        /** "Allow External Access" is off in Tasker's settings. */
        ACCESS_BLOCKED,
        /** Ready. */
        OK
    }

    private TaskerBridge() {
    }

    /** @return the text that says why a task can't start (not meant for {@link Status#OK}) */
    public static int describe(Status status) {
        return switch (status) {
            case NO_PERMISSION -> com.best.deskclock.R.string.tasker_status_no_permission;
            case TASKER_OFF -> com.best.deskclock.R.string.tasker_status_off;
            case ACCESS_BLOCKED -> com.best.deskclock.R.string.tasker_status_access_blocked;
            default -> com.best.deskclock.R.string.tasker_status_not_installed;
        };
    }

    /** @return the package of the installed Tasker, or {@code null} if it isn't installed */
    @Nullable
    public static String installedPackage(Context context) {
        final PackageManager pm = context.getPackageManager();
        for (String pkg : new String[]{PACKAGE_MARKET, PACKAGE_DIRECT}) {
            try {
                pm.getPackageInfo(pkg, 0);
                return pkg;
            } catch (PackageManager.NameNotFoundException ignored) {
                // Try the other one.
            }
        }
        return null;
    }

    public static boolean isInstalled(Context context) {
        return installedPackage(context) != null;
    }

    public static boolean hasPermission(Context context) {
        return context.checkPermission(PERMISSION_RUN_TASKS, Process.myPid(), Process.myUid())
            == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * @return whether a task can be started now. Reads Tasker's settings, so call it off the main
     * thread where possible.
     */
    @NonNull
    public static Status status(Context context) {
        return status(context, installedPackage(context));
    }

    @NonNull
    private static Status status(Context context, @Nullable String pkg) {
        if (pkg == null) {
            return Status.NOT_INSTALLED;
        }
        if (!hasPermission(context)) {
            return Status.NO_PERMISSION;
        }
        final Boolean enabled = readPref(context.getContentResolver(), PREF_ENABLED);
        if (Boolean.FALSE.equals(enabled)) {
            return Status.TASKER_OFF;
        }
        final Boolean access = readPref(context.getContentResolver(), PREF_EXTERNAL_ACCESS);
        if (Boolean.FALSE.equals(access)) {
            return Status.ACCESS_BLOCKED;
        }
        // A setting that can't be read (older Tasker) doesn't block: Tasker itself decides.
        return Status.OK;
    }

    /**
     * @return {@code true} or {@code false} for a Tasker setting, {@code null} if it can't be read
     */
    @Nullable
    static Boolean readPref(ContentResolver cr, String column) {
        try (Cursor c = cr.query(PREFS_URI, new String[]{column}, null, null, null)) {
            if (c == null || !c.moveToFirst()) {
                return null;
            }
            return Boolean.parseBoolean(c.getString(0));
        } catch (RuntimeException e) {
            LogUtils.w("TaskerBridge: could not read Tasker's setting " + column + ": " + e);
            return null;
        }
    }

    /** @return Tasker's list of tasks; the picked name comes back as the result's data string */
    public static Intent createPickIntent(Context context) {
        final Intent intent = new Intent(ACTION_TASK_SELECT)
            .addFlags(Intent.FLAG_ACTIVITY_NO_USER_ACTION | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
                | Intent.FLAG_ACTIVITY_NO_HISTORY);
        final String pkg = installedPackage(context);
        if (pkg != null) {
            intent.setPackage(pkg);
        }
        return intent;
    }

    /** @return the task name from the picker's result, or {@code null} if none was picked */
    @Nullable
    public static String pickedTask(@Nullable Intent result) {
        if (result == null) {
            return null;
        }
        final String name = result.getDataString();
        return name == null || name.trim().isEmpty() ? null : name;
    }

    /** @return Tasker's settings on the tab with "Allow External Access" */
    public static Intent createAccessSettingsIntent(Context context) {
        final Intent intent = new Intent(ACTION_OPEN_PREFS).putExtra(EXTRA_PREFS_TAB, PREFS_TAB_MISC);
        final String pkg = installedPackage(context);
        if (pkg != null) {
            intent.setPackage(pkg);
        }
        return intent;
    }

    /** @return Tasker's website in the browser */
    public static Intent createWebsiteIntent() {
        return new Intent(Intent.ACTION_VIEW, Uri.parse(WEBSITE));
    }

    /**
     * @param pkg       the installed Tasker's package, so the broadcast reaches only Tasker
     * @param variables names without the leading "%", for example "mca_title"
     * @return the broadcast that makes Tasker run the task
     */
    @VisibleForTesting
    static Intent createRunIntent(@Nullable String pkg, String task, Map<String, String> variables) {
        final Intent intent = new Intent(ACTION_TASK)
            // A unique data part keeps two runs of the same task apart.
            .setData(Uri.parse("id:" + UUID.randomUUID()))
            .putExtra(EXTRA_VERSION_NUMBER, VERSION_NUMBER)
            .putExtra(EXTRA_TASK_NAME, task);
        if (pkg != null) {
            intent.setPackage(pkg);
        }
        final ArrayList<String> names = new ArrayList<>();
        final ArrayList<String> values = new ArrayList<>();
        for (Map.Entry<String, String> variable : variables.entrySet()) {
            names.add("%" + variable.getKey().toLowerCase(java.util.Locale.ROOT));
            values.add(variable.getValue() == null ? "" : variable.getValue());
        }
        intent.putStringArrayListExtra(EXTRA_VAR_NAMES, names);
        intent.putStringArrayListExtra(EXTRA_VAR_VALUES, values);
        return intent;
    }

    /**
     * Starts the task, if Tasker is ready. Tasker runs it on its own; this doesn't wait.
     *
     * @return the status: {@link Status#OK} if the task was handed to Tasker
     */
    @NonNull
    public static Status run(Context context, String task, Map<String, String> variables) {
        final String pkg = installedPackage(context);
        final Status status = status(context, pkg);
        if (status != Status.OK) {
            LogUtils.i("TaskerBridge: task not started, " + status);
            return status;
        }
        context.sendBroadcast(createRunIntent(pkg, task, variables));
        LogUtils.i("TaskerBridge: task started");
        return Status.OK;
    }
}
