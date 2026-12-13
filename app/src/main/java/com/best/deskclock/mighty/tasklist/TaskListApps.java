// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.text.Collator;
import java.util.ArrayList;
import java.util.List;

/**
 * An app linked to a task ("Add app" in the editor): kept in the task's file slot as
 * {@code app:<package>} with the app's name, so it moves, saves and backs up with its task like
 * a linked file. A task has a file or an app, never both. The app opens only when its button in
 * the pop-up is tapped, never by itself. On a phone without the app the link stays and says so.
 * Only apps with a launcher icon are seen (manifest {@code <queries>}), no extra permission.
 */
public final class TaskListApps {

    /** How a linked app is kept in {@link TaskLists.TaskFile#uri()}. */
    static final String SCHEME = "app:";

    /** An app that can be picked. */
    public record App(@NonNull String packageName, @NonNull String label, @Nullable Drawable icon) {
    }

    private TaskListApps() {
    }

    /** @return the link of a task to this app */
    @NonNull
    static TaskLists.TaskFile link(String packageName, String label) {
        return new TaskLists.TaskFile(SCHEME + packageName, label);
    }

    /** @return {@code true} if the task's link is an app, not a file */
    public static boolean isApp(@Nullable TaskLists.TaskFile file) {
        return file != null && file.uri().startsWith(SCHEME) && file.uri().length() > SCHEME.length();
    }

    /** @return the package of a linked app */
    @NonNull
    static String packageOf(TaskLists.TaskFile file) {
        return isApp(file) ? file.uri().substring(SCHEME.length()) : "";
    }

    /** @return the intent that starts the linked app, or {@code null} if it is not installed */
    @Nullable
    static Intent launchIntent(Context context, TaskLists.TaskFile file) {
        if (!isApp(file)) {
            return null;
        }
        try {
            return context.getPackageManager().getLaunchIntentForPackage(packageOf(file));
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** @return the linked app's icon, or {@code null} if it is not installed */
    @Nullable
    static Drawable icon(Context context, TaskLists.TaskFile file) {
        if (!isApp(file)) {
            return null;
        }
        try {
            return context.getPackageManager().getApplicationIcon(packageOf(file));
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return null;
        }
    }

    /** @return the apps with a launcher icon, A to Z, each once */
    @NonNull
    static List<App> launcherApps(Context context) {
        final PackageManager pm = context.getPackageManager();
        final List<ResolveInfo> found = pm.queryIntentActivities(
            new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
        final List<App> apps = new ArrayList<>();
        final java.util.Set<String> seen = new java.util.HashSet<>();
        for (ResolveInfo info : found) {
            if (info.activityInfo == null || !seen.add(info.activityInfo.packageName)) {
                continue;
            }
            final CharSequence label = info.loadLabel(pm);
            apps.add(new App(info.activityInfo.packageName,
                label == null ? info.activityInfo.packageName : label.toString(), info.loadIcon(pm)));
        }
        final Collator collator = Collator.getInstance();
        apps.sort((a, b) -> collator.compare(a.label(), b.label()));
        return apps;
    }

    /** @return the apps whose name contains {@code query}, any case; all for an empty query */
    @NonNull
    static List<App> filter(List<App> apps, @Nullable String query) {
        final String q = query == null ? "" : query.trim().toLowerCase(java.util.Locale.ROOT);
        if (q.isEmpty()) {
            return apps;
        }
        final List<App> kept = new ArrayList<>();
        for (App app : apps) {
            if (app.label().toLowerCase(java.util.Locale.ROOT).contains(q)) {
                kept.add(app);
            }
        }
        return kept;
    }
}
