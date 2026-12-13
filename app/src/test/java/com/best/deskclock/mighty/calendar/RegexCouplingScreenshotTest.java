// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.Manifest;
import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.provider.CalendarContract;
import android.view.View;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.mighty.tasker.CalendarTasker;
import com.best.deskclock.mighty.tasklist.TaskListEditActivity;
import com.best.deskclock.mighty.tasklist.TaskLists;
import com.best.deskclock.provider.CalendarAlarmEvent;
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
import java.util.Map;

/** Pictures of the task lists' regex coupling, for review and the README. Runs only with -DscreenshotDir=... */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, qualifiers = "en-rUS-w360dp-h800dp-night-xhdpi")
public class RegexCouplingScreenshotTest {

    private static final long HOUR = 3_600_000L;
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

    private long setUp(boolean german) {
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.READ_CALENDAR);
        com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences(mContext).edit()
            .putString("key_accent_color", "11").putString("key_night_accent_color", "11").commit();
        Robolectric.setupContentProvider(CalendarAlarmSyncTest.FakeCalendarProvider.class, CalendarContract.AUTHORITY);
        CalendarAlarmSyncTest.clearEvents();
        CalendarAlarmSyncTest.CALENDARS.put(3L, "Demo");
        CalendarAlarmSyncTest.CALENDARS.put(4L, "Demo");
        CalendarAlarmSyncTest.CALENDAR_NAMES.put(3L, german ? "Privat" : "Personal");
        CalendarAlarmSyncTest.CALENDAR_NAMES.put(4L, german ? "Arbeit" : "Work");
        long privateId = 0;
        for (Object[] p : new Object[][]{{german ? "Privat" : "Private", 3L}, {german ? "Arbeit" : "Work", 4L}}) {
            final CalendarProfile profile = new CalendarProfile();
            profile.name = (String) p[0];
            profile.calendarId = (Long) p[1];
            profile.calendarName = CalendarAlarmSyncTest.CALENDAR_NAMES.get((Long) p[1]);
            profile.accountName = "Demo";
            profile.titleRegex = ".*";
            profile.ringAtStart = true;
            profile.addProfile(mContext.getContentResolver());
            if (privateId == 0) {
                privateId = profile.id;
            }
        }
        final long now = System.currentTimeMillis() / HOUR * HOUR;
        final String[][] events = german
            ? new String[][]{{"4", "3", "Flug nach Berlin"}, {"4", "2", "Stand-up"}, {"3", "27", "Reise nach Rom"},
                {"3", "50", "Flug nach Rom"}, {"3", "30", "Lebensmittel für die Woche"}, {"3", "6", "Zahnarzt"},
                {"3", "75", "Einkauf Samstag"}, {"3", "100", "Reise nach Wien"}, {"4", "120", "Flug nach Paris"},
                {"3", "140", "Reise nach Genf"}}
            : new String[][]{{"4", "3", "Flight to Berlin"}, {"4", "2", "Stand-up"}, {"3", "27", "Trip to Rome"},
                {"3", "50", "Flight to Rome"}, {"3", "30", "Weekly groceries"}, {"3", "6", "Alarm: Dentist"},
                {"3", "75", "Shopping Saturday"}, {"3", "100", "Trip to Vienna"}, {"4", "120", "Flight to Paris"},
                {"3", "140", "Trip to Geneva"}};
        long id = 1;
        for (String[] e : events) {
            CalendarAlarmSyncTest.addEvent(id++, Long.parseLong(e[0]), now + Long.parseLong(e[1]) * HOUR, e[2]);
        }
        // The lists: the presets, a travel list with Flight|Trip and the grocery list with its own regex.
        final List<TaskLists.TaskList> presets = TaskLists.getAll(mContext);
        final TaskLists.TaskList grocery = presets.get(1);
        TaskLists.save(mContext, new TaskLists.TaskList(grocery.id(), grocery.name(), grocery.tasks(), List.of(),
            Map.of(), new TaskLists.Coupling(true, german ? "Einkauf|Lebensmittel" : "Shopping|Groceries",
                CalendarTasker.WHEN_START, 0)));
        TaskLists.save(mContext, new TaskLists.TaskList(0, german ? "Reise-Checkliste" : "Travel checklist",
            german ? List.of("Reisepass oder ID", "Tickets", "Ladegerät") : List.of("Passport or ID", "Tickets",
                "Phone charger"), List.of(), Map.of(),
            new TaskLists.Coupling(true, german ? "Flug|Reise" : "Flight|Trip", CalendarTasker.WHEN_START, 0)));
        CalendarAlarmSync.syncAll(mContext);
        // "No task list for this alarm" on the first trip: the regex is overruled there.
        for (CalendarAlarmEvent event : CalendarAlarmEvent.getEventsForProfile(mContext.getContentResolver(), privateId)) {
            if (event.title.startsWith(german ? "Reise nach Rom" : "Trip to Rome")) {
                CalendarAlarmSync.setEventTaskList(mContext, event.id, CalendarAlarmEvent.TASK_LIST_NONE, 0);
            }
        }
        return privateId;
    }

    private <T extends Activity> void shoot(Class<T> type, Intent intent, String name, int scrollToId)
            throws Exception {
        try (ActivityController<T> c = Robolectric.buildActivity(type, intent)) {
            c.get().setTheme(R.style.Theme_DeskClock);
            c.get().getTheme().applyStyle(R.style.BlueAccentColor, true);
            c.setup();
            drain();
            ShadowLooper.idleMainLooper(400, java.util.concurrent.TimeUnit.MILLISECONDS);
            drain();
            final View root = c.get().getWindow().getDecorView();
            layout(root);
            drain();
            layout(root);
            if (scrollToId != 0) {
                final com.google.android.material.appbar.AppBarLayout bar = root.findViewById(R.id.app_bar);
                if (bar != null) {
                    bar.setExpanded(false, false);
                }
                View scroll = root.findViewById(scrollToId);
                int top = 0;
                while (!(scroll instanceof androidx.core.widget.NestedScrollView)) {
                    top += scroll.getTop();
                    scroll = (View) scroll.getParent();
                }
                scroll.scrollTo(0, Math.max(0, top - 24));
                layout(root);
            }
            final Bitmap bmp = Bitmap.createBitmap(root.getWidth(), root.getHeight(), Bitmap.Config.ARGB_8888);
            root.draw(new Canvas(bmp));
            try (FileOutputStream fos = new FileOutputStream(new File(dir(), name))) {
                bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
            }
        }
        drain();
    }

    private static void layout(View root) {
        root.measure(View.MeasureSpec.makeMeasureSpec(root.getWidth(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(root.getHeight(), View.MeasureSpec.EXACTLY));
        root.layout(0, 0, root.getWidth(), root.getHeight());
    }

    private void all(boolean german) throws Exception {
        dir();
        final long privateId = setUp(german);
        final String suffix = german ? "-de" : "";
        final long travel = TaskLists.getAll(mContext).get(2).id();
        shoot(TaskListEditActivity.class, TaskListEditActivity.createIntent(mContext, travel),
            "regex-1-editor" + suffix + ".png", R.id.task_list_coupling_switch);
        shoot(CalendarProfileEventsActivity.class, CalendarProfileEventsActivity.createIntent(mContext, privateId),
            "regex-2-profile" + suffix + ".png", 0);
        shoot(SettingsActivity.class, new Intent(mContext, SettingsActivity.class)
            .putExtra(SettingsActivity.EXTRA_OPEN_TASK_LISTS, true), "regex-3-lists" + suffix + ".png", 0);
    }

    @Test
    public void english() throws Exception {
        all(false);
    }

    @Test
    @Config(qualifiers = "de-rDE-w360dp-h800dp-night-xhdpi")
    public void german() throws Exception {
        all(true);
    }
}
