// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.ComponentName;
import android.content.Intent;
import android.content.IntentFilter;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowPackageManager;

import java.util.List;

/** Apps linked to tasks: kept in the file slot, opened only on a tap, "not installed" when missing. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class TaskListAppsTest {

    private final Application mContext = ApplicationProvider.getApplicationContext();

    /** Installs an app with a launcher icon. */
    static void installLauncherApp(Application context, String pkg, String label) {
        final ComponentName main = new ComponentName(pkg, pkg + ".Main");
        final ShadowPackageManager pm = Shadows.shadowOf(context.getPackageManager());
        final android.content.pm.PackageInfo installed = new android.content.pm.PackageInfo();
        installed.packageName = pkg;
        installed.applicationInfo = new android.content.pm.ApplicationInfo();
        installed.applicationInfo.packageName = pkg;
        installed.applicationInfo.nonLocalizedLabel = label;
        pm.installPackage(installed);
        pm.addActivityIfNotPresent(main);
        final IntentFilter filter = new IntentFilter(Intent.ACTION_MAIN);
        filter.addCategory(Intent.CATEGORY_LAUNCHER);
        pm.addIntentFilterForActivity(main, filter);
    }

    @Test
    public void anAppLinkIsKeptLikeAFile() {
        final TaskLists.TaskFile app = TaskListApps.link("org.example.news", "News");
        assertTrue(TaskListApps.isApp(app));
        assertFalse(TaskListApps.isApp(TaskLists.TaskFile.NONE));
        assertFalse(TaskListApps.isApp(new TaskLists.TaskFile("taskfile:a/b.pdf", "b.pdf")));
        assertEquals("org.example.news", TaskListApps.packageOf(app));
        final TaskLists.TaskList list = new TaskLists.TaskList(1, "Morning", List.of("News"), List.of(app));
        assertEquals(app, TaskLists.parse(TaskLists.toJson(List.of(list))).get(0).file(0));
    }

    @Test
    public void onlyAnInstalledAppOpens() {
        final TaskLists.TaskFile app = TaskListApps.link("org.example.news", "News");
        assertNull(TaskListApps.launchIntent(mContext, app));
        installLauncherApp(mContext, "org.example.news", "News");
        final Intent launch = TaskListApps.launchIntent(mContext, app);
        assertNotNull(launch);
        assertEquals("org.example.news", launch.getComponent().getPackageName());
    }

    @Test
    public void thePickerListsLauncherAppsAndFilters() {
        installLauncherApp(mContext, "org.example.weather", "Weather");
        installLauncherApp(mContext, "org.example.news", "News");
        final List<TaskListApps.App> apps = TaskListApps.launcherApps(mContext);
        assertTrue(apps.stream().anyMatch(a -> a.packageName().equals("org.example.news")));
        assertEquals(1, TaskListApps.filter(List.of(new TaskListApps.App("a", "News", null),
            new TaskListApps.App("b", "Weather", null)), "wEA").size());
        assertEquals(2, TaskListApps.filter(List.of(new TaskListApps.App("a", "News", null),
            new TaskListApps.App("b", "Weather", null)), " ").size());
    }
}
