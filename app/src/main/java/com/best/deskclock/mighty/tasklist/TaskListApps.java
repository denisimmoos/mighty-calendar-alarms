// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.best.deskclock.R;

import java.net.URISyntaxException;
import java.text.Collator;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * An app linked to a task ("Add app" in the editor): kept in the task's file slot as
 * {@code app:<package>} with the app's name, so it moves, saves and backs up with its task like
 * a linked file. A task has a file or an app, never both. The app opens only when its button in
 * the pop-up is tapped, never by itself. On a phone without the app the link stays and says so.
 * Only apps with a launcher icon are seen (manifest {@code <queries>}), no extra permission.
 * <p>
 * An app shortcut opens an app at one spot (the Wi-Fi page, directions, a chat): kept as
 * {@code shortcut:<intent uri>}. Only shortcuts that apps offer to other apps
 * ({@link Intent#ACTION_CREATE_SHORTCUT}) can be had; the long-press menu of a launcher icon is
 * readable by the home screen app alone. Everything else works like a linked app.
 */
public final class TaskListApps {

    /** How a linked app is kept in {@link TaskLists.TaskFile#uri()}. */
    static final String SCHEME = "app:";

    /** How a linked app shortcut is kept in {@link TaskLists.TaskFile#uri()}. */
    static final String SHORTCUT_SCHEME = "shortcut:";

    /** The intent flags a stored shortcut may not carry: no URI grants from MCA to the app. */
    private static final int GRANT_FLAGS = Intent.FLAG_GRANT_READ_URI_PERMISSION
        | Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
        | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION;

    /**
     * An app that can be picked; for the Shortcuts tab one of its shortcut makers.
     *
     * @param shortcut the activity that makes the shortcut, {@code null} for the app itself
     * @param detail   what the shortcut maker offers ("Direct dial"), empty for an app
     */
    public record App(@NonNull String packageName, @NonNull String label, @Nullable Drawable icon,
                      @Nullable ComponentName shortcut, @NonNull String detail) {

        public App(@NonNull String packageName, @NonNull String label, @Nullable Drawable icon) {
            this(packageName, label, icon, null, "");
        }
    }

    private TaskListApps() {
    }

    /** @return the link of a task to this app */
    @NonNull
    static TaskLists.TaskFile link(String packageName, String label) {
        return new TaskLists.TaskFile(SCHEME + packageName, label);
    }

    /**
     * @return the link of a task to an app shortcut, or {@code null} for a shortcut no other app
     * can start (no intent, or one that only grants access to MCA's own files)
     */
    @Nullable
    static TaskLists.TaskFile shortcutLink(@Nullable Intent shortcut, String label) {
        final Intent clean = clean(shortcut);
        return clean == null ? null
            : new TaskLists.TaskFile(SHORTCUT_SCHEME + clean.toUri(Intent.URI_INTENT_SCHEME), label);
    }

    /** @return {@code true} if the task's link is an app or an app shortcut, not a file */
    public static boolean isApp(@Nullable TaskLists.TaskFile file) {
        return isPlainApp(file) || isShortcut(file);
    }

    /** @return {@code true} if the task's link is an app shortcut */
    static boolean isShortcut(@Nullable TaskLists.TaskFile file) {
        return file != null && file.uri().startsWith(SHORTCUT_SCHEME) && file.uri().length() > SHORTCUT_SCHEME.length();
    }

    private static boolean isPlainApp(@Nullable TaskLists.TaskFile file) {
        return file != null && file.uri().startsWith(SCHEME) && file.uri().length() > SCHEME.length();
    }

    /** @return the package of a linked app or of the app a shortcut opens, empty if unknown */
    @NonNull
    static String packageOf(TaskLists.TaskFile file) {
        if (isPlainApp(file)) {
            return file.uri().substring(SCHEME.length());
        }
        final Intent shortcut = shortcutIntent(file);
        if (shortcut == null) {
            return "";
        }
        if (shortcut.getPackage() != null) {
            return shortcut.getPackage();
        }
        return shortcut.getComponent() != null ? shortcut.getComponent().getPackageName() : "";
    }

    /**
     * @return the intent that starts the linked app or opens the shortcut, or {@code null} if no
     * app on this phone opens it (app not installed, shortcut gone)
     */
    @Nullable
    static Intent launchIntent(Context context, TaskLists.TaskFile file) {
        try {
            if (isPlainApp(file)) {
                return context.getPackageManager().getLaunchIntentForPackage(packageOf(file));
            }
            final Intent shortcut = shortcutIntent(file);
            final ComponentName target = shortcut == null ? null : shortcut.resolveActivity(context.getPackageManager());
            // Never one of MCA's own screens: a shortcut only opens another app.
            if (target == null || context.getPackageName().equals(target.getPackageName())) {
                return null;
            }
            // A direct dial shortcut needs CALL_PHONE, which MCA does not have: open the dialer
            // with the number instead, one tap from calling.
            if (Intent.ACTION_CALL.equals(shortcut.getAction())) {
                shortcut.setAction(Intent.ACTION_DIAL).setComponent(null).setPackage(null);
            }
            return shortcut.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** @return the linked app's icon (for a shortcut: the icon of the app it opens), or {@code null} */
    @Nullable
    static Drawable icon(Context context, TaskLists.TaskFile file) {
        final String packageName = packageOf(file);
        if (packageName.isEmpty()) {
            if (isShortcut(file)) {
                final Intent launch = launchIntent(context, file);
                if (launch != null) {
                    try {
                        return context.getPackageManager().getActivityIcon(launch);
                    } catch (PackageManager.NameNotFoundException | RuntimeException e) {
                        return null;
                    }
                }
            }
            return null;
        }
        try {
            return context.getPackageManager().getApplicationIcon(packageName);
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return null;
        }
    }

    /** @return "News · app not installed", or "Wi-Fi · shortcut not available" for a shortcut */
    @NonNull
    static String missingText(Context context, TaskLists.TaskFile file, String name) {
        return context.getString(isShortcut(file) ? R.string.task_list_shortcut_missing
            : R.string.task_list_app_missing, name);
    }

    @Nullable
    private static Intent shortcutIntent(@Nullable TaskLists.TaskFile file) {
        if (!isShortcut(file)) {
            return null;
        }
        try {
            return clean(Intent.parseUri(file.uri().substring(SHORTCUT_SCHEME.length()), Intent.URI_INTENT_SCHEME));
        } catch (URISyntaxException | RuntimeException e) {
            return null;
        }
    }

    /**
     * @return a copy of the shortcut's intent that MCA may start for the user: no URI grants, no
     * selector, no extras that point into MCA; {@code null} if there is nothing to start
     */
    @Nullable
    static Intent clean(@Nullable Intent shortcut) {
        if (shortcut == null || (shortcut.getAction() == null && shortcut.getComponent() == null
            && shortcut.getData() == null)) {
            return null;
        }
        final Intent clean = new Intent(shortcut);
        clean.setSelector(null);
        clean.setClipData(null);
        clean.setFlags(clean.getFlags() & ~GRANT_FLAGS & ~Intent.FLAG_ACTIVITY_NEW_TASK);
        return clean;
    }

    /** @return the activities that make shortcuts for other apps, by app name A to Z */
    @NonNull
    static List<App> shortcutMakers(Context context) {
        final PackageManager pm = context.getPackageManager();
        final List<ResolveInfo> found = pm.queryIntentActivities(new Intent(Intent.ACTION_CREATE_SHORTCUT), 0);
        final List<App> makers = new ArrayList<>();
        for (ResolveInfo info : found) {
            if (info.activityInfo == null || !info.activityInfo.exported
                || context.getPackageName().equals(info.activityInfo.packageName)) {
                continue;
            }
            final CharSequence appLabel = info.activityInfo.applicationInfo == null ? null
                : info.activityInfo.applicationInfo.loadLabel(pm);
            final CharSequence detail = info.loadLabel(pm);
            final String label = appLabel == null ? info.activityInfo.packageName : appLabel.toString();
            makers.add(new App(info.activityInfo.packageName, label, info.loadIcon(pm),
                new ComponentName(info.activityInfo.packageName, info.activityInfo.name),
                detail == null || detail.toString().equals(label) ? "" : detail.toString()));
        }
        final Collator collator = Collator.getInstance();
        makers.sort((a, b) -> {
            final int byApp = collator.compare(a.label(), b.label());
            return byApp != 0 ? byApp : collator.compare(a.detail(), b.detail());
        });
        return makers;
    }

    /** @return the apps with a launcher icon, A to Z, each once */
    @NonNull
    static List<App> launcherApps(Context context) {
        final PackageManager pm = context.getPackageManager();
        final List<ResolveInfo> found = pm.queryIntentActivities(
            new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
        final List<App> apps = new ArrayList<>();
        final Set<String> seen = new HashSet<>();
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

    /** @return the apps whose name or offer contains {@code query}, any case; all for an empty query */
    @NonNull
    static List<App> filter(List<App> apps, @Nullable String query) {
        final String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) {
            return apps;
        }
        final List<App> kept = new ArrayList<>();
        for (App app : apps) {
            if (app.label().toLowerCase(Locale.ROOT).contains(q) || app.detail().toLowerCase(Locale.ROOT).contains(q)) {
                kept.add(app);
            }
        }
        return kept;
    }
}
