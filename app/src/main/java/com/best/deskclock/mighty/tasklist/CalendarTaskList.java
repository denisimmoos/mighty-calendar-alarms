// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import android.Manifest;
import android.app.KeyguardManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.provider.Settings;
import android.text.format.DateFormat;

import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.mighty.calendar.CalendarAlarmInfo;
import com.best.deskclock.mighty.calendar.CalendarAlarmLog;
import com.best.deskclock.mighty.calendar.CalendarAlarmRules;
import com.best.deskclock.mighty.tasker.CalendarTasker;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.SdkUtils;

import java.util.ArrayList;
import java.util.Date;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Shows a profile's task list when one of its alarms rings: at the alarms chosen under "When",
 * like the Tasker task. The list stays until every task is ticked and OK is tapped; X closes it
 * at any time and a notification brings it back with its ticks. When the snoozed alarm rings
 * again, an unfinished list pops up again.
 * <p>
 * How it pops up: over the lock screen on top of the alarm screen; on an unlocked phone over
 * other apps if "Display over other apps" is allowed. Without that, Android lets no app open a
 * window from the background, so only the notification shows.
 */
public final class CalendarTaskList {

    private static final String CHANNEL_ID = "task_lists";
    /** A list that comes back while it can't open by itself: this one alerts (#114). */
    private static final String CHANNEL_BACK_ID = "task_lists_back_signal";
    /** Notification ids: this plus the alarm id, apart from the app's other notifications. */
    private static final int NOTIFICATION_BASE = 0x7A5C0000;

    /** The "alarm id" of a test from the list editor: no real alarm has it. */
    static final long TEST_ALARM_ID = -2;

    /** Alarm ids whose list shows right now, in this process. */
    private static final Set<Long> SHOWING = ConcurrentHashMap.newKeySet();

    private CalendarTaskList() {
    }

    /** The alarm rings now; {@code wasSnoozed} if it rings again after a snooze. */
    public static void onRang(Context context, AlarmInstance instance, boolean wasSnoozed) {
        if (instance.mAlarmId == null) {
            return;
        }
        final Context appContext = context.getApplicationContext();
        final long alarmId = instance.mAlarmId;
        final long now = System.currentTimeMillis();
        AppExecutors.getDiskIO().execute(() -> {
            try {
                rangNow(appContext, alarmId, wasSnoozed, now);
            } catch (RuntimeException e) {
                LogUtils.e("CalendarTaskList: could not show the list", e);
            }
        });
    }

    private static void rangNow(Context context, long alarmId, boolean wasSnoozed, long now) {
        final CalendarAlarmEvent event = CalendarAlarmEvent.getEventForAlarm(context.getContentResolver(), alarmId);
        if (wasSnoozed) {
            // Back after a snooze: an unfinished list comes back with its ticks.
            final TaskListRuns.Run run = TaskListRuns.get(context, alarmId);
            if (isOpen(run, event, now)) {
                show(context, run);
            }
            return;
        }
        // A new ring: a run kept under this alarm id belongs to an earlier alarm that had the
        // same id (ids are given again, #80). The list of this ring, if any, replaces it.
        TaskListRuns.remove(context, alarmId);
        if (event == null) {
            return;
        }
        final CalendarProfile profile = CalendarAlarmRules.getProfileForAlarm(context.getContentResolver(), alarmId);
        final int alarmBit = CalendarTasker.whenBit(CalendarAlarmLog.slotOf(event, alarmId), profile,
            CalendarAlarmInfo.isAllDay(event));
        final java.util.List<TaskLists.TaskList> lists = TaskLists.getAll(context);
        final TaskLists.TaskList list = listFor(profile, event, alarmBit, now,
            profile == null ? null : TaskListCoupling.find(lists, profile.taskListId),
            event.taskListId > 0 ? TaskListCoupling.find(lists, event.taskListId) : null,
            new TaskListCoupling.Matcher(lists, now));
        if (list == null) {
            return;
        }
        final TaskListRuns.Run run = newRun(alarmId, profile, event, list, now);
        TaskListRuns.put(context, run);
        show(context, run);
    }

    /**
     * @return {@code true} if the run is an unfinished list of this alarm's event, from the last
     * day: the run of an earlier alarm with the same id is not (#80)
     */
    @VisibleForTesting
    static boolean isOpen(@Nullable TaskListRuns.Run run, @Nullable CalendarAlarmEvent event, long now) {
        return run != null && !run.done && now - run.created < TaskListRuns.KEEP_MILLIS
            && event != null && event.eventKey != null && event.eventKey.equals(run.eventKey);
    }

    /**
     * @return the list that pops up for this ring, or {@code null} for none. A list the user gave
     * this one alarm (long press in the upcoming alarms) replaces the profile's, also when the
     * profile's own task list is switched off, at the alarms chosen for it; "No task list" shows
     * nothing. It counts only while the alarm rings with the profile it belongs to: an alarm that
     * another profile took over (Wi-Fi hand-over) follows that profile. A deleted list falls back
     * to the profile's. An alarm that is switched off, or of a profile that is off, never rings,
     * so it shows nothing either. Without both, a list whose regex finds the event title pops
     * up at the alarms chosen for its coupling (lowest priority, see {@link TaskListCoupling}).
     */
    @VisibleForTesting
    @Nullable
    static TaskLists.TaskList listFor(@Nullable CalendarProfile profile, CalendarAlarmEvent event, int alarmBit,
                                      long now, @Nullable TaskLists.TaskList profileList,
                                      @Nullable TaskLists.TaskList ownList) {
        return listFor(profile, event, alarmBit, now, profileList, ownList, TaskListCoupling.Matcher.none());
    }

    /** @see #listFor(CalendarProfile, CalendarAlarmEvent, int, long, TaskLists.TaskList, TaskLists.TaskList) */
    @VisibleForTesting
    @Nullable
    static TaskLists.TaskList listFor(@Nullable CalendarProfile profile, CalendarAlarmEvent event, int alarmBit,
                                      long now, @Nullable TaskLists.TaskList profileList,
                                      @Nullable TaskLists.TaskList ownList, TaskListCoupling.Matcher matcher) {
        final TaskListCoupling.Choice choice =
            TaskListCoupling.choose(profile, event, profileList, ownList, matcher, now);
        final TaskLists.TaskList list = choice.list();
        return switch (choice.source()) {
            case OWN -> !list.tasks().isEmpty() && (event.isTest() || (event.taskListWhen & alarmBit) != 0)
                ? list : null;
            case PROFILE -> shouldShow(profile, list, alarmBit, event.isTest(), now) ? list : null;
            case REGEX -> event.isTest() || (list.coupling().when() & alarmBit) != 0 ? list : null;
            default -> null;
        };
    }

    /**
     * @return {@code true} if the profile shows its list for this alarm: switched on (or its
     * "Off until" is over), a list with tasks picked and the alarm chosen under "When". A
     * profile test shows it at every alarm.
     */
    @VisibleForTesting
    static boolean shouldShow(@Nullable CalendarProfile profile, @Nullable TaskLists.TaskList list, int alarmBit,
                              boolean test, long now) {
        if (profile == null || !profile.isTaskListOn(now) || list == null || list.tasks().isEmpty()) {
            return false;
        }
        return test || (profile.taskListWhen & alarmBit) != 0;
    }

    @VisibleForTesting
    static TaskListRuns.Run newRun(long alarmId, CalendarProfile profile, CalendarAlarmEvent event,
                                   TaskLists.TaskList list, long now) {
        final TaskListRuns.Run run = new TaskListRuns.Run();
        run.alarmId = alarmId;
        run.profileId = profile.id;
        final String name = CalendarAlarmLog.displayName(profile);
        run.profileName = name == null ? "" : name;
        run.eventKey = event.eventKey == null ? "" : event.eventKey;
        run.eventTitle = event.title == null ? "" : event.title;
        run.listName = list.name();
        run.tasks = new ArrayList<>(list.tasks());
        run.files = new ArrayList<>(list.files());
        run.contacts = new TreeMap<>(list.contacts());
        run.ticks = new boolean[run.tasks.size()];
        run.created = now;
        run.listId = list.id();
        return run;
    }

    /** Pops the list up if the phone lets it, and keeps the notification that opens it. */
    private static void show(Context context, TaskListRuns.Run run) {
        if (run.nextBack > 0) {
            // Back by the alarm: it no longer waits to come back.
            run.nextBack = 0;
            TaskListRuns.put(context, run);
            TaskListBringBack.schedule(context);
        }
        notify(context, run, false);
        AppExecutors.getMainThread().post(() -> popUp(context, run.alarmId));
    }

    private static void popUp(Context context, long alarmId) {
        if (SHOWING.contains(alarmId)) {
            return;
        }
        final KeyguardManager keyguard = context.getSystemService(KeyguardManager.class);
        final boolean locked = keyguard != null && keyguard.isKeyguardLocked();
        if (!locked && Settings.canDrawOverlays(context)) {
            TaskListOverlay.show(context, alarmId);
            return;
        }
        // Locked: the alarm screen is up, so the list can open on top of it. Without it Android
        // may refuse silently; the notification and the alarm screen still open it.
        try {
            context.startActivity(TaskListActivity.createIntent(context, alarmId));
        } catch (RuntimeException e) {
            LogUtils.w("CalendarTaskList: could not open the list: " + e);
        }
    }

    /**
     * Test task list (list editor): shows the list as it is in the editor, unticked, as it would
     * pop up. Nothing goes to the alarm log and no notification shows.
     */
    public static void showTest(Context context, TaskLists.TaskList list) {
        final TaskListRuns.Run run = new TaskListRuns.Run();
        run.alarmId = TEST_ALARM_ID;
        run.test = true;
        run.listName = list.name();
        run.eventTitle = context.getString(R.string.task_list_test_subtitle);
        run.tasks = new ArrayList<>(list.tasks());
        run.files = new ArrayList<>(list.files());
        run.contacts = new TreeMap<>(list.contacts());
        run.ticks = new boolean[run.tasks.size()];
        run.created = System.currentTimeMillis();
        final Context appContext = context.getApplicationContext();
        AppExecutors.getDiskIO().execute(() -> {
            TaskListRuns.put(appContext, run);
            AppExecutors.getMainThread().post(() -> context.startActivity(
                TaskListActivity.createIntent(context, TEST_ALARM_ID)));
        });
    }

    /** Called by the alarm screen: opens an unfinished list of its alarm that is not showing. */
    public static void onAlarmScreenShown(Context context, long alarmId) {
        final Context appContext = context.getApplicationContext();
        AppExecutors.getDiskIO().execute(() -> {
            final TaskListRuns.Run run = TaskListRuns.get(appContext, alarmId);
            if (!SHOWING.contains(alarmId) && isOpen(run,
                CalendarAlarmEvent.getEventForAlarm(appContext.getContentResolver(), alarmId),
                System.currentTimeMillis())) {
                AppExecutors.getMainThread().post(() -> {
                    if (!SHOWING.contains(alarmId)) {
                        try {
                            appContext.startActivity(TaskListActivity.createIntent(appContext, alarmId));
                        } catch (RuntimeException e) {
                            LogUtils.w("CalendarTaskList: could not open the list: " + e);
                        }
                    }
                });
            }
        });
    }

    static void setShowing(long alarmId, boolean showing) {
        if (showing) {
            SHOWING.add(alarmId);
        } else {
            SHOWING.remove(alarmId);
        }
    }

    static boolean isShowing(long alarmId) {
        return SHOWING.contains(alarmId);
    }

    /** A tick changed: saved at once, and the notification counts it. */
    static void onTicked(Context context, TaskListRuns.Run run) {
        AppExecutors.getDiskIO().execute(() -> {
            TaskListRuns.put(context, run);
            if (!run.test) {
                notify(context, run, false);
            }
        });
    }

    /** OK with every task ticked: the list is done, its notification goes, the log has it. */
    static void onDone(Context context, TaskListRuns.Run run) {
        run.done = true;
        run.nextBack = 0;
        NotificationManagerCompat.from(context).cancel(notificationId(run.alarmId));
        AppExecutors.getDiskIO().execute(() -> {
            TaskListRuns.put(context, run);
            if (run.test) {
                return;
            }
            TaskListBringBack.schedule(context);
            CalendarAlarmLog.recordTaskListDone(context, run.profileId, run.profileName, run.eventKey,
                run.eventTitle, run.listName);
        });
    }

    static int notificationId(long alarmId) {
        return NOTIFICATION_BASE + (int) (alarmId & 0xFFFF);
    }

    /**
     * Shows or updates the list's notification, which opens it. With {@code alert}, the list
     * comes back but can't open by itself (#114): the notification alerts and, over the lock
     * screen, opens the list.
     */
    static void notify(Context context, TaskListRuns.Run run, boolean alert) {
        if (SdkUtils.isAtLeastAndroid13() && ContextCompat.checkSelfPermission(context,
            Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        final NotificationManager manager = context.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(
            CHANNEL_ID, context.getString(R.string.task_list_channel), NotificationManager.IMPORTANCE_DEFAULT));
        if (alert) {
            // Heads-up without its own sound: the list plays the beep or vibration chosen in
            // Settings > Task lists (TaskListBringBack.signal).
            final NotificationChannel back = new NotificationChannel(CHANNEL_BACK_ID,
                context.getString(R.string.task_list_back_channel), NotificationManager.IMPORTANCE_HIGH);
            back.setSound(null, null);
            back.enableVibration(false);
            manager.createNotificationChannel(back);
            // The first test build's channel played Android's sound on top of the signal.
            manager.deleteNotificationChannel("task_lists_back");
        }
        final PendingIntent open = PendingIntent.getActivity(context, notificationId(run.alarmId),
            TaskListActivity.createIntent(context, run.alarmId),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        final long left = Math.max(60_000L, TaskListRuns.KEEP_MILLIS - (System.currentTimeMillis() - run.created));
        final String text = run.nextBack > 0
            ? context.getString(R.string.task_list_notification_back, run.tickedCount(), run.tasks.size(),
                DateFormat.getTimeFormat(context).format(new Date(run.nextBack)))
            : context.getString(R.string.task_list_notification_text, run.tickedCount(), run.tasks.size());
        final NotificationCompat.Builder b = new NotificationCompat.Builder(context,
                alert ? CHANNEL_BACK_ID : CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_task_list)
            .setContentTitle(run.listName)
            .setContentText(text)
            .setSubText(run.eventTitle)
            .setSilent(!alert)
            .setOnlyAlertOnce(!alert)
            .setAutoCancel(false)
            .setTimeoutAfter(left)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(open);
        if (alert) {
            b.setPriority(NotificationCompat.PRIORITY_HIGH).setFullScreenIntent(open, true);
        }
        NotificationManagerCompat.from(context).notify(notificationId(run.alarmId), b.build());
    }

    /** @return an intent to Android's "Display over other apps" page of this app */
    public static Intent createOverlaySettingsIntent(Context context) {
        return new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:" + context.getPackageName()))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }
}
