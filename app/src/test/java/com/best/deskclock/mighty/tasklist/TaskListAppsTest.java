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
import android.net.Uri;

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
    /** Installs an app that offers a shortcut maker ("Settings shortcut") and opens Wi-Fi settings. */
    static void installShortcutApp(Application context, String pkg, String label) {
        final ShadowPackageManager pm = Shadows.shadowOf(context.getPackageManager());
        final android.content.pm.PackageInfo installed = new android.content.pm.PackageInfo();
        installed.packageName = pkg;
        installed.applicationInfo = new android.content.pm.ApplicationInfo();
        installed.applicationInfo.packageName = pkg;
        installed.applicationInfo.nonLocalizedLabel = label;
        final android.content.pm.ActivityInfo maker = new android.content.pm.ActivityInfo();
        maker.packageName = pkg;
        maker.name = pkg + ".CreateShortcut";
        maker.exported = true;
        maker.nonLocalizedLabel = "Settings shortcut";
        maker.applicationInfo = installed.applicationInfo;
        final android.content.pm.ActivityInfo wifi = new android.content.pm.ActivityInfo();
        wifi.packageName = pkg;
        wifi.name = pkg + ".Wifi";
        wifi.exported = true;
        wifi.applicationInfo = installed.applicationInfo;
        pm.installPackage(installed);
        pm.addOrUpdateActivity(maker);
        pm.addOrUpdateActivity(wifi);
        pm.addIntentFilterForActivity(new ComponentName(pkg, maker.name), new IntentFilter(Intent.ACTION_CREATE_SHORTCUT));
        final IntentFilter wifiFilter = new IntentFilter("android.settings.WIFI_SETTINGS");
        wifiFilter.addCategory(Intent.CATEGORY_DEFAULT);
        pm.addIntentFilterForActivity(new ComponentName(pkg, wifi.name), wifiFilter);
    }

    @Test
    public void aShortcutIsKeptLikeAnAppAndOpensOnlyWhenSomethingOpensIt() {
        final TaskLists.TaskFile wifi = TaskListApps.shortcutLink(
            new Intent("android.settings.WIFI_SETTINGS").setPackage("org.example.settings"), "Wi-Fi");
        assertNotNull(wifi);
        assertTrue(TaskListApps.isApp(wifi));
        assertTrue(TaskListApps.isShortcut(wifi));
        assertFalse(TaskListApps.isShortcut(TaskListApps.link("org.example.news", "News")));
        assertEquals("org.example.settings", TaskListApps.packageOf(wifi));
        final TaskLists.TaskList list = new TaskLists.TaskList(1, "Flight", List.of("Wi-Fi"), List.of(wifi));
        assertEquals(wifi, TaskLists.parse(TaskLists.toJson(List.of(list))).get(0).file(0));
        assertEquals("Wi-Fi · shortcut not available", TaskListApps.missingText(mContext, wifi, "Wi-Fi"));

        assertNull(TaskListApps.launchIntent(mContext, wifi));
        installShortcutApp(mContext, "org.example.settings", "Settings");
        final Intent launch = TaskListApps.launchIntent(mContext, wifi);
        assertNotNull(launch);
        assertEquals("android.settings.WIFI_SETTINGS", launch.getAction());
        assertTrue((launch.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);
    }

    @Test
    public void aShortcutGrantsNothingAndNeverOpensMcaItself() {
        assertNull(TaskListApps.shortcutLink(null, "x"));
        assertNull(TaskListApps.shortcutLink(new Intent(), "x"));
        final Intent sneaky = new Intent(Intent.ACTION_VIEW, Uri.parse("content://x/y"))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        sneaky.setClipData(android.content.ClipData.newRawUri("", Uri.parse("content://x/z")));
        sneaky.setSelector(new Intent(Intent.ACTION_MAIN));
        final Intent clean = TaskListApps.clean(sneaky);
        assertEquals(0, clean.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION));
        assertNull(clean.getSelector());
        assertNull(clean.getClipData());

        final TaskLists.TaskFile own = TaskListApps.shortcutLink(new Intent().setComponent(
            new ComponentName(mContext, TaskListEditActivity.class)), "Editor");
        assertNull(TaskListApps.launchIntent(mContext, own));
    }

    @Test
    public void aDirectDialShortcutOpensTheDialer() {
        FakeApps.canOpen(mContext, new Intent(Intent.ACTION_CALL, Uri.parse("tel:123")), "org.example.phone");
        FakeApps.canOpen(mContext, new Intent(Intent.ACTION_DIAL, Uri.parse("tel:123")), "org.example.dialer");
        final TaskLists.TaskFile call = TaskListApps.shortcutLink(
            new Intent(Intent.ACTION_CALL, Uri.parse("tel:123")), "Mum");
        final Intent launch = TaskListApps.launchIntent(mContext, call);
        assertEquals(Intent.ACTION_DIAL, launch.getAction());
        assertEquals("tel:123", launch.getDataString());
    }

    @Test
    public void theShortcutsTabListsTheAppsShortcutMakers() {
        installShortcutApp(mContext, "org.example.settings", "Settings");
        final List<TaskListApps.App> makers = TaskListApps.shortcutMakers(mContext);
        assertEquals(1, makers.size());
        assertEquals("Settings", makers.get(0).label());
        assertEquals("Settings shortcut", makers.get(0).detail());
        assertEquals(new ComponentName("org.example.settings", "org.example.settings.CreateShortcut"),
            makers.get(0).shortcut());
        assertEquals(1, TaskListApps.filter(makers, "SHORTCUT").size());
        assertEquals(0, TaskListApps.filter(makers, "music").size());
    }
}
