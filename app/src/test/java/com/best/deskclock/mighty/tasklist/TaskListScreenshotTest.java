// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import android.Manifest;
import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.widget.CheckBox;
import android.view.ViewGroup;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.mighty.calendar.CalendarAlarmSync;
import com.best.deskclock.mighty.calendar.CalendarProfileEditActivity;
import com.best.deskclock.mighty.calendar.ProfileEditTestUtil;
import com.best.deskclock.mighty.tasker.CalendarTasker;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.settings.SettingsActivity;

import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.io.FileOutputStream;
import java.util.List;

/** Pictures of the task lists for review and the README. Saved only with -DscreenshotDir, so CI skips them. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, qualifiers = "en-rUS-w360dp-h800dp-night-xhdpi")
public class TaskListScreenshotTest {

    private final Application mContext = ApplicationProvider.getApplicationContext();

    private static String dir() {
        final String d = System.getProperty("screenshotDir");
        Assume.assumeTrue(d != null);
        return d;
    }

    private static void drain() throws Exception {
        for (int i = 0; i < 4; i++) {
            CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
            com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
            ShadowLooper.idleMainLooper();
        }
    }

    private void blue() {
        com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences(mContext).edit()
            .putString("key_accent_color", "11").putString("key_night_accent_color", "11").commit();
    }

    private static void save(Activity activity, String name, int scrollToId, int above) throws Exception {
        final View root = activity.getWindow().getDecorView();
        layout(root);
        final com.google.android.material.appbar.AppBarLayout bar = root.findViewById(R.id.app_bar);
        if (bar != null && scrollToId != 0) {
            bar.setExpanded(false, false);
        }
        if (scrollToId != 0) {
            View scroll = root.findViewById(scrollToId);
            int top = 0;
            while (!(scroll instanceof androidx.core.widget.NestedScrollView)) {
                top += scroll.getTop();
                scroll = (View) scroll.getParent();
            }
            scroll.scrollTo(0, Math.max(0, top - above));
        }
        drain();
        layout(root);
        final Bitmap bmp = Bitmap.createBitmap(root.getWidth(), root.getHeight(), Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(bmp));
        try (FileOutputStream fos = new FileOutputStream(new File(dir(), name))) {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
        }
    }

    private static void layout(View root) {
        root.measure(View.MeasureSpec.makeMeasureSpec(root.getWidth(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(root.getHeight(), View.MeasureSpec.EXACTLY));
        root.layout(0, 0, root.getWidth(), root.getHeight());
    }

    private <T extends Activity> void shoot(Class<T> type, Intent intent, String name, int scrollToId, int above,
                                             java.util.function.Consumer<T> before) throws Exception {
        dir();
        blue();
        try (ActivityController<T> c = Robolectric.buildActivity(type, intent)) {
            c.get().setTheme(R.style.Theme_DeskClock);
            c.get().getTheme().applyStyle(R.style.BlueAccentColor, true);
            c.setup();
            if (c.get() instanceof CalendarProfileEditActivity) {
                ProfileEditTestUtil.awaitLoaded();
            }
            drain();
            if (before != null) {
                before.accept(c.get());
                drain();
            }
            save(c.get(), name, scrollToId, above);
        }
        drain();
    }

    private void lists() throws Exception {
        // The pre-flight list with a check-in link and the boarding pass as a linked file.
        final TaskLists.TaskList flight = TaskLists.getAll(mContext).get(0);
        final java.util.List<String> tasks = new java.util.ArrayList<>(flight.tasks());
        tasks.add(mContext.getString(R.string.task_lists_title).startsWith("Task")
            ? "Check in online: www.example.com/checkin" : "Online einchecken: www.example.com/checkin");
        final java.util.List<TaskLists.TaskFile> files = new java.util.ArrayList<>(flight.files());
        files.set(1, new TaskLists.TaskFile("content://demo/boarding-pass.pdf", "boarding-pass.pdf"));
        files.add(TaskLists.TaskFile.NONE);
        TaskLists.save(mContext, new TaskLists.TaskList(flight.id(), flight.name(), tasks, files));
        // The linked boarding pass is there, so the pop-up shows it as a working link.
        Robolectric.setupContentProvider(DemoFiles.class, "demo");
        final CalendarProfile profile = new CalendarProfile();
        profile.name = "Flights";
        profile.calendarId = 1;
        profile.calendarName = "Travel";
        profile.accountName = "Demo";
        profile.titleRegex = "\\b([A-Z]{2,3})\\s?(\\d{1,4})\\b";
        profile.offsetEnabled = true;
        profile.offsetMinutes = 120;
        profile.ringAtStart = true;
        profile.snoozeDuration = 5;
        profile.taskListEnabled = true;
        profile.taskListId = 1;
        profile.taskListWhen = CalendarTasker.WHEN_BEFORE_START;
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.READ_CALENDAR);
        profile.addProfile(mContext.getContentResolver());
    }

    private void all(String suffix) throws Exception {
        lists();
        shoot(SettingsActivity.class, new Intent(mContext, SettingsActivity.class)
            .putExtra(SettingsActivity.EXTRA_OPEN_TASK_LISTS, true), "1-task-lists" + suffix + ".png", 0, 0, null);
        shoot(TaskListEditActivity.class, TaskListEditActivity.createIntent(mContext, 1),
            "2-edit-list" + suffix + ".png", 0, 0, null);
        final long profileId = CalendarProfile.getProfiles(mContext.getContentResolver()).get(0).id;
        shoot(CalendarProfileEditActivity.class, CalendarProfileEditActivity.createIntent(mContext, profileId),
            "3-profile-section" + suffix + ".png", R.id.task_list_switch, 140, null);
        final TaskListRuns.Run run = CalendarTaskList.newRun(5, CalendarProfile.getProfile(
                mContext.getContentResolver(), profileId), new com.best.deskclock.provider.CalendarAlarmEvent(
                profileId, 9, System.currentTimeMillis(), "LX 1234 Zurich – Lisbon"),
            TaskLists.get(mContext, 1), System.currentTimeMillis());
        run.ticks[0] = run.ticks[1] = run.ticks[2] = true;
        TaskListRuns.put(mContext, run);
        shoot(TaskListActivity.class, TaskListActivity.createIntent(mContext, 5), "4-popup" + suffix + ".png", 0, 0, null);
        shoot(TaskListActivity.class, TaskListActivity.createIntent(mContext, 5), "5-popup-done" + suffix + ".png", 0, 0,
            a -> {
                final ViewGroup rows = a.findViewById(R.id.taskListRows);
                for (int i = 3; i < rows.getChildCount(); i++) {
                    ((CheckBox) ((ViewGroup) rows.getChildAt(i)).getChildAt(0)).setChecked(true);
                }
            });
    }

    private void contacts(String suffix, String name, String mail, String taxi) throws Exception {
        lists();
        final String tel = "tel:+41447777777";
        final android.content.pm.PackageManager pm = mContext.getPackageManager();
        int app = 0;
        for (android.content.Intent intent : new android.content.Intent[]{TaskListLinks.callIntent(tel),
                TaskListLinks.smsIntent(tel), TaskListLinks.editContactIntent(null, tel)}) {
            FakeApps.canOpen(mContext, intent, "app" + app++);
        }
        final android.content.pm.PackageInfo whatsApp = new android.content.pm.PackageInfo();
        whatsApp.packageName = "com.whatsapp";
        org.robolectric.Shadows.shadowOf(pm).installPackage(whatsApp);
        final TaskListRuns.Run run = new TaskListRuns.Run();
        run.alarmId = 7;
        run.listName = name;
        run.eventTitle = "LX 1234 Zurich – Lisbon";
        run.tasks.add(taxi + ": +41 44 777 77 77");
        run.tasks.add(mail + ": office@example.org");
        run.tasks.add(suffix.isEmpty() ? "Passport" : "Reisepass");
        run.ticks = new boolean[run.tasks.size()];
        run.created = System.currentTimeMillis();
        TaskListRuns.put(mContext, run);
        shoot(TaskListActivity.class, TaskListActivity.createIntent(mContext, 7), "10-contact-buttons" + suffix + ".png",
            0, 0, null);
    }

    /**
     * Apps and an app shortcut (Wi-Fi) linked to tasks: the editor shows their icon, the pop-up an
     * "Open …" button; Transit is not installed.
     */
    private void apps(String suffix, String name, String water, String bus) throws Exception {
        TaskListAppsTest.installLauncherApp(mContext, "org.example.weather", "Weather");
        TaskListAppsTest.installLauncherApp(mContext, "org.example.news", "News");
        TaskListAppsTest.installShortcutApp(mContext, "org.example.settings", "Settings");
        final TaskLists.TaskList list = TaskLists.save(mContext, new TaskLists.TaskList(0, name,
            List.of(water, "Weather", "News", "Wi-Fi", bus), java.util.Arrays.asList(TaskLists.TaskFile.NONE,
                TaskListApps.link("org.example.weather", "Weather"), TaskListApps.link("org.example.news", "News"),
                TaskListApps.shortcutLink(new Intent("android.settings.WIFI_SETTINGS")
                    .setPackage("org.example.settings"), "Wi-Fi"),
                TaskListApps.link("org.example.transit", "Transit"))));
        shoot(TaskListEditActivity.class, TaskListEditActivity.createIntent(mContext, list.id()),
            "11-apps-editor" + suffix + ".png", 0, 0, null);
        final TaskListRuns.Run run = new TaskListRuns.Run();
        run.alarmId = 8;
        run.listName = name;
        run.eventTitle = "Stand-up";
        run.tasks.addAll(list.tasks());
        run.files = new java.util.ArrayList<>(list.files());
        run.ticks = new boolean[run.tasks.size()];
        run.ticks[0] = true;
        run.created = System.currentTimeMillis();
        TaskListRuns.put(mContext, run);
        shoot(TaskListActivity.class, TaskListActivity.createIntent(mContext, 8), "12-apps-popup" + suffix + ".png",
            0, 0, null);
    }

    @Test
    public void appsEnglish() throws Exception {
        apps("", "Morning routine", "Drink a glass of water", "Check the bus: Transit");
    }

    @Test
    @Config(qualifiers = "de-rDE-w360dp-h800dp-night-xhdpi")
    public void appsGerman() throws Exception {
        apps("-de", "Morgenroutine", "Ein Glas Wasser trinken", "Bus prüfen: Transit");
    }

    @Test
    public void contactsEnglish() throws Exception {
        contacts("", "Before the trip", "Office", "Taxi Central");
    }

    @Test
    @Config(qualifiers = "de-w360dp-h800dp-night-xhdpi")
    public void contactsGerman() throws Exception {
        contacts("-de", "Vor der Reise", "Büro", "Taxi Zentrale");
    }

    @Test
    public void longList() throws Exception {
        lists();
        final TaskListRuns.Run run = new TaskListRuns.Run();
        run.alarmId = 6;
        run.listName = "Packing list";
        run.eventTitle = "Holiday";
        for (int i = 1; i <= TaskLists.MAX_TASKS; i++) {
            run.tasks.add("Task number " + i);
        }
        run.ticks = new boolean[run.tasks.size()];
        run.created = System.currentTimeMillis();
        TaskListRuns.put(mContext, run);
        shoot(TaskListActivity.class, TaskListActivity.createIntent(mContext, 6), "6-popup-long.png", 0, 0, null);
    }

    /** The welcome text (About > Main features) and Settings > Permissions management, tall to show all. */
    private void welcome(String suffix) throws Exception {
        lists();
        final CalendarProfile tasker = CalendarProfile.getProfiles(mContext.getContentResolver()).get(0);
        tasker.taskerEnabled = true;
        tasker.updateProfile(mContext.getContentResolver());
        com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences(mContext).edit()
            .putBoolean(com.best.deskclock.settings.PreferencesKeys.KEY_IS_FIRST_LAUNCH, false).commit();
        shoot(com.best.deskclock.setup.FirstLaunch.class,
            com.best.deskclock.setup.FirstLaunch.createViewIntent(mContext), "7-welcome" + suffix + ".png", 0, 0, null);
        // With calendar access the screen starts a sync, which needs WorkManager.
        Shadows.shadowOf(mContext).denyPermissions(Manifest.permission.READ_CALENDAR);
        shoot(com.best.deskclock.settings.PermissionsManagementActivity.class,
            new Intent(mContext, com.best.deskclock.settings.PermissionsManagementActivity.class),
            "8-permissions" + suffix + ".png", 0, 0, null);
    }

    /** Upcoming alarms with the hint, one alarm with its own list, one with none. */
    private void alarmLists(String suffix) throws Exception {
        lists();
        final CalendarProfile profile = CalendarProfile.getProfiles(mContext.getContentResolver()).get(0);
        // No calendar sync in a picture: the rows are written directly.
        Shadows.shadowOf(mContext).denyPermissions(Manifest.permission.READ_CALENDAR);
        final long hour = 3_600_000L;
        final long now = System.currentTimeMillis();
        final String[] titles = {"LX 1234 Zurich – Lisbon", "LX 1235 Lisbon – Zurich", "LH 2400 Munich – Rome"};
        for (int i = 0; i < titles.length; i++) {
            final com.best.deskclock.provider.CalendarAlarmEvent event = new com.best.deskclock.provider.CalendarAlarmEvent(
                profile.id, 50 + i, now + (i + 1) * 30 * hour, titles[i]);
            event.end = event.begin + 2 * hour;
            if (i == 1) {
                event.taskListId = 2;
                event.taskListWhen = CalendarTasker.WHEN_BEFORE_START;
            } else if (i == 2) {
                event.taskListId = com.best.deskclock.provider.CalendarAlarmEvent.TASK_LIST_NONE;
            }
            event.save(mContext.getContentResolver());
        }
        shoot(com.best.deskclock.mighty.calendar.CalendarProfileEventsActivity.class,
            com.best.deskclock.mighty.calendar.CalendarProfileEventsActivity.createIntent(mContext, profile.id),
            "9-alarm-lists" + suffix + ".png", 0, 0, null);
    }

    @Test
    public void alarmListsEnglish() throws Exception {
        alarmLists("");
    }

    @Test
    @Config(qualifiers = "de-w360dp-h800dp-night-xhdpi")
    public void alarmListsGerman() throws Exception {
        alarmLists("-de");
    }

    @Test
    @Config(qualifiers = "en-rUS-w360dp-h2400dp-night-xhdpi")
    public void welcomeEnglish() throws Exception {
        welcome("");
    }

    @Test
    @Config(qualifiers = "de-w360dp-h2400dp-night-xhdpi")
    public void welcomeGerman() throws Exception {
        welcome("-de");
    }

    /** Bring back (#114): Settings > Task lists, the list editor with own times, the pop-up line. */
    private void bringBack(String suffix) throws Exception {
        lists();
        shoot(SettingsActivity.class, new Intent(mContext, SettingsActivity.class)
            .putExtra(SettingsActivity.EXTRA_OPEN_TASK_LISTS, true), "10-bring-back-settings" + suffix + ".png", 0, 0,
            null);
        final TaskLists.TaskList flight = TaskLists.get(mContext, 1);
        TaskLists.save(mContext, new TaskLists.TaskList(flight.id(), flight.name(), flight.tasks(), flight.files(),
            flight.contacts(), flight.coupling(), new TaskLists.BringBack(TaskLists.BringBack.OWN, 5, 120)));
        shoot(TaskListEditActivity.class, TaskListEditActivity.createIntent(mContext, 1),
            "11-bring-back-editor" + suffix + ".png", R.id.task_list_back_mode, 160, null);
        final long profileId = CalendarProfile.getProfiles(mContext.getContentResolver()).get(0).id;
        final TaskListRuns.Run run = CalendarTaskList.newRun(5, CalendarProfile.getProfile(
                mContext.getContentResolver(), profileId), new com.best.deskclock.provider.CalendarAlarmEvent(
                profileId, 9, System.currentTimeMillis(), "LX 1234 Zurich – Lisbon"),
            TaskLists.get(mContext, 1), System.currentTimeMillis());
        run.ticks[0] = run.ticks[1] = true;
        TaskListRuns.put(mContext, run);
        shoot(TaskListActivity.class, TaskListActivity.createIntent(mContext, 5),
            "12-bring-back-popup" + suffix + ".png", 0, 0, null);
    }

    @Test
    public void bringBackEnglish() throws Exception {
        bringBack("");
    }

    @Test
    @Config(qualifiers = "de-w360dp-h800dp-night-xhdpi")
    public void bringBackGerman() throws Exception {
        bringBack("-de");
    }

    @Test
    public void english() throws Exception {
        all("");
    }

    @Test
    @Config(qualifiers = "de-w360dp-h800dp-night-xhdpi")
    public void german() throws Exception {
        all("-de");
    }

    /** A stand-in for the app that holds the linked demo file. */
    public static class DemoFiles extends android.content.ContentProvider {
        @Override public boolean onCreate() { return true; }
        @Override public android.database.Cursor query(android.net.Uri uri, String[] projection, String selection,
                                                       String[] args, String sort) {
            final android.database.MatrixCursor cursor =
                new android.database.MatrixCursor(new String[]{android.provider.OpenableColumns.DISPLAY_NAME});
            cursor.addRow(new Object[]{uri.getLastPathSegment()});
            return cursor;
        }
        @Override public String getType(android.net.Uri uri) { return "application/pdf"; }
        @Override public android.net.Uri insert(android.net.Uri uri, android.content.ContentValues values) { return null; }
        @Override public int delete(android.net.Uri uri, String selection, String[] args) { return 0; }
        @Override public int update(android.net.Uri uri, android.content.ContentValues values, String selection,
                                    String[] args) { return 0; }
    }
}
