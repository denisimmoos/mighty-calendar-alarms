// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import android.app.AlarmManager;
import android.app.KeyguardManager;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.provider.Settings;

import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;
import com.best.deskclock.alarms.AlarmService;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.mighty.calendar.CalendarSyncInterval;
import com.best.deskclock.mighty.mute.GlobalMuteController;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.timer.TimerDiskVibrations;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.PermissionUtils;

import java.util.List;

/**
 * A task list closed with X before it is done comes back to the front (#114): every few minutes,
 * until every task is ticked and OK is tapped, or until the stop time after it first popped up.
 * Then it waits in its notification, as before.
 * <p>
 * Settings > Task lists holds the switch (with "Off until") and the times for all lists; a list
 * can take its own times or never come back ({@link TaskLists.BringBack}). The switch turns it off
 * for every list.
 * <p>
 * Battery: one exact wake-up, only while a closed list waits to come back; none otherwise.
 * Unlocked with "Display over other apps", the list opens over other apps; otherwise its
 * notification alerts, and over the lock screen it opens the list as a full-screen notification.
 */
public final class TaskListBringBack extends BroadcastReceiver {

    public static final String KEY_ENABLED = "key_task_list_bring_back";
    public static final String KEY_OFF_UNTIL = "key_task_list_bring_back_off_until";
    public static final String KEY_EVERY = "key_task_list_bring_back_every";
    public static final String KEY_STOP = "key_task_list_bring_back_stop";
    public static final String KEY_SIGNAL = "key_task_list_bring_back_signal";

    /** The signal when a list comes back: a short beep and a short vibration (default), or one of them. */
    public static final int SIGNAL_BOTH = 0;
    public static final int SIGNAL_BEEP = 1;
    public static final int SIGNAL_VIBRATE = 2;

    public static final boolean DEFAULT_ENABLED = true;
    public static final int MIN_EVERY_MINUTES = 1;
    public static final int MAX_EVERY_MINUTES = 60;
    public static final int DEFAULT_EVERY_MINUTES = 3;
    public static final int MIN_STOP_MINUTES = 15;
    public static final int MAX_STOP_MINUTES = 24 * 60;
    public static final int STOP_STEP_MINUTES = 15;
    public static final int DEFAULT_STOP_MINUTES = 3 * 60;

    private static final String ACTION = "com.best.deskclock.action.TASK_LIST_BRING_BACK";
    private static final long MINUTE = 60_000L;
    /** While an alarm rings or a call runs, the list waits this long and looks again. */
    @VisibleForTesting
    static final long BUSY_RETRY_MILLIS = MINUTE;

    public static int clampEvery(int minutes) {
        return Math.max(MIN_EVERY_MINUTES, Math.min(MAX_EVERY_MINUTES, minutes));
    }

    public static int clampStop(int minutes) {
        final int stepped = Math.round(minutes / (float) STOP_STEP_MINUTES) * STOP_STEP_MINUTES;
        return Math.max(MIN_STOP_MINUTES, Math.min(MAX_STOP_MINUTES, stepped));
    }

    private static SharedPreferences prefs(Context context) {
        return DeskClockApplication.getDefaultSharedPreferences(context);
    }

    /** @return the switch: on, also while "Off until" lasts */
    public static boolean isEnabled(Context context) {
        return prefs(context).getBoolean(KEY_ENABLED, DEFAULT_ENABLED);
    }

    /** @return the end of "Off until", 0 if none */
    public static long getOffUntil(Context context) {
        return prefs(context).getLong(KEY_OFF_UNTIL, 0);
    }

    public static int getEveryMinutes(Context context) {
        return clampEvery(prefs(context).getInt(KEY_EVERY, DEFAULT_EVERY_MINUTES));
    }

    public static int getStopMinutes(Context context) {
        return clampStop(prefs(context).getInt(KEY_STOP, DEFAULT_STOP_MINUTES));
    }

    /** The switch: on or off for good, ending an "Off until". */
    public static int getSignal(Context context) {
        final int signal = prefs(context).getInt(KEY_SIGNAL, SIGNAL_BOTH);
        return signal == SIGNAL_BEEP || signal == SIGNAL_VIBRATE ? signal : SIGNAL_BOTH;
    }

    public static void setSignal(Context context, int signal) {
        prefs(context).edit().putInt(KEY_SIGNAL, signal).apply();
    }

    /** @return the signal's name, as Settings shows it */
    public static String describeSignal(Context context, int signal) {
        return context.getString(signal == SIGNAL_BEEP ? R.string.task_list_back_signal_beep
            : signal == SIGNAL_VIBRATE ? R.string.task_list_back_signal_vibrate : R.string.task_list_back_signal_both);
    }

    /**
     * The list comes back: a short beep on the alarm stream (it follows the alarm volume) and/or
     * a short vibration, as chosen in Settings > Task lists.
     */
    static void signal(Context context, @Nullable TaskListRuns.Run run) {
        final int signal = getSignal(context);
        if (signal != SIGNAL_VIBRATE && !isQuiet(context, run)) {
            try {
                final ToneGenerator tone = new ToneGenerator(AudioManager.STREAM_ALARM, 100);
                tone.startTone(ToneGenerator.TONE_PROP_BEEP, 300);
                AppExecutors.getMainThread().postDelayed(tone::release, 600);
            } catch (RuntimeException e) {
                // No tone generator on this device: no beep.
            }
        }
        if (signal != SIGNAL_BEEP) {
            TimerDiskVibrations.vibrate(context, new long[]{0, 250}, new int[]{0, 255});
        }
    }

    /**
     * @return {@code true} if the beep must stay quiet: Global mute, the profile's bell silenced,
     * or Do Not Disturb on (for example Focus during an event). The vibration still comes.
     */
    @VisibleForTesting
    static boolean isQuiet(Context context, @Nullable TaskListRuns.Run run) {
        if (GlobalMuteController.isActive(context)) {
            return true;
        }
        final NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm != null && nm.getCurrentInterruptionFilter() != NotificationManager.INTERRUPTION_FILTER_ALL
            && nm.getCurrentInterruptionFilter() != NotificationManager.INTERRUPTION_FILTER_UNKNOWN) {
            return true;
        }
        if (run != null && run.profileId > 0) {
            final CalendarProfile profile = CalendarProfile.getProfile(context.getContentResolver(), run.profileId);
            return profile != null && profile.isSilent(System.currentTimeMillis());
        }
        return false;
    }

    /**
     * @return {@code true} while the list must not pop up: an alarm rings (the list would cover
     * its Dismiss and Snooze) or a phone or video call runs.
     */
    @VisibleForTesting
    static boolean isBusy(Context context) {
        if (AlarmService.getRingingInstanceId() != -1) {
            return true;
        }
        final AudioManager audio = context.getSystemService(AudioManager.class);
        if (audio == null) {
            return false;
        }
        final int mode = audio.getMode();
        return mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION
            || mode == AudioManager.MODE_RINGTONE;
    }

    public static void setEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).remove(KEY_OFF_UNTIL).apply();
    }

    /** "Off until": the switch stays on, nothing comes back before {@code end}. */
    public static void offUntil(Context context, long end) {
        prefs(context).edit().putBoolean(KEY_ENABLED, true).putLong(KEY_OFF_UNTIL, end).apply();
    }

    public static void setEveryMinutes(Context context, int minutes) {
        prefs(context).edit().putInt(KEY_EVERY, clampEvery(minutes)).apply();
    }

    public static void setStopMinutes(Context context, int minutes) {
        prefs(context).edit().putInt(KEY_STOP, clampStop(minutes)).apply();
    }

    /** What a list does: its own choice, with the settings' times where it follows them. */
    @VisibleForTesting
    record Rule(boolean on, int everyMinutes, int stopMinutes, long offUntil) {

        static final Rule NEVER = new Rule(false, DEFAULT_EVERY_MINUTES, DEFAULT_STOP_MINUTES, 0);

        static Rule of(boolean enabled, long offUntil, int every, int stop, @Nullable TaskLists.BringBack own) {
            if (!enabled || own != null && own.mode() == TaskLists.BringBack.NEVER) {
                return NEVER;
            }
            if (own != null && own.mode() == TaskLists.BringBack.OWN) {
                return new Rule(true, own.everyMinutes(), own.stopMinutes(), offUntil);
            }
            return new Rule(true, every, stop, offUntil);
        }
    }

    /** @return the rule of the run's list; a deleted list follows the settings */
    static Rule ruleFor(Context context, @Nullable TaskListRuns.Run run) {
        if (run == null || run.test) {
            return Rule.NEVER;
        }
        TaskLists.BringBack own = null;
        if (run.listId > 0) {
            for (TaskLists.TaskList list : TaskLists.getAll(context)) {
                if (list.id() == run.listId) {
                    own = list.bringBack();
                    break;
                }
            }
        }
        return Rule.of(isEnabled(context), getOffUntil(context), getEveryMinutes(context),
            getStopMinutes(context), own);
    }

    /**
     * @return when a list closed at {@code now} comes back: {@code every} minutes later, not
     * before "Off until" ends; 0 if it doesn't (done, off, never, or past the stop time)
     */
    @VisibleForTesting
    static long nextTime(Rule rule, TaskListRuns.Run run, long now) {
        if (!rule.on() || run.done || run.test) {
            return 0;
        }
        final long next = Math.max(now + rule.everyMinutes() * MINUTE, rule.offUntil());
        return next < run.created + rule.stopMinutes() * MINUTE ? next : 0;
    }

    /** @return the line in the pop-up, for example "Comes back every 3 min until done", or {@code null} */
    @Nullable
    static String describe(Context context, TaskListRuns.Run run) {
        final Rule rule = ruleFor(context, run);
        if (!rule.on() || System.currentTimeMillis() >= run.created + rule.stopMinutes() * MINUTE) {
            return null;
        }
        return context.getString(R.string.task_list_back_line,
            CalendarSyncInterval.describeLength(context, rule.everyMinutes()));
    }

    /**
     * X closed the list while it is not done: plans when it comes back. Only X does; Back, a
     * link opened from the list or a list left open never bring it back. Runs on a background
     * thread.
     */
    static void onClosedWithX(Context context, long alarmId) {
        final Context appContext = context.getApplicationContext();
        AppExecutors.getDiskIO().execute(() -> {
            try {
                final TaskListRuns.Run run = TaskListRuns.get(appContext, alarmId);
                if (run == null || run.done || run.test) {
                    return;
                }
                run.nextBack = nextTime(ruleFor(appContext, run), run, System.currentTimeMillis());
                TaskListRuns.put(appContext, run);
                CalendarTaskList.notify(appContext, run, false);
                schedule(appContext);
            } catch (RuntimeException e) {
                LogUtils.e("TaskListBringBack: could not plan", e);
            }
        });
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        final Context appContext = context.getApplicationContext();
        final PendingResult result = goAsync();
        AppExecutors.getDiskIO().execute(() -> {
            try {
                bringBackDue(appContext, System.currentTimeMillis());
            } catch (RuntimeException e) {
                LogUtils.e("TaskListBringBack: failed", e);
            } finally {
                schedule(appContext);
                result.finish();
            }
        });
    }

    /** Brings back every list that is due; one that can't open alerts and comes back again later. */
    @VisibleForTesting
    static void bringBackDue(Context context, long now) {
        for (TaskListRuns.Run run : TaskListRuns.getAll(context)) {
            if (run.nextBack <= 0 || run.nextBack > now + 1000) {
                continue;
            }
            run.nextBack = 0;
            final Rule rule = ruleFor(context, run);
            if (run.done || !rule.on() || CalendarTaskList.isShowing(run.alarmId)) {
                // Done, switched off, or on screen: closing it plans the next time.
                TaskListRuns.put(context, run);
                continue;
            }
            if (run.lastBack > 0 && now - run.lastBack < rule.everyMinutes() * MINUTE - 30_000L) {
                // It came back less than one interval ago (a second wake-up): once per interval only.
                run.nextBack = run.lastBack + rule.everyMinutes() * MINUTE;
                TaskListRuns.put(context, run);
                continue;
            }
            if (isBusy(context)) {
                // An alarm rings or a call runs: try again in a minute, without using up an interval.
                run.nextBack = now + BUSY_RETRY_MILLIS;
                TaskListRuns.put(context, run);
                continue;
            }
            run.lastBack = now;
            signal(context, run);
            if (canOpenOverOtherApps(context)) {
                // On screen from now on, so no other wake-up opens it a second time.
                CalendarTaskList.setShowing(run.alarmId, true);
                TaskListRuns.put(context, run);
                CalendarTaskList.notify(context, run, false);
                final long alarmId = run.alarmId;
                AppExecutors.getMainThread().post(() -> TaskListOverlay.show(context, alarmId));
            } else {
                // Locked, or no "Display over other apps": the notification alerts, and over the
                // lock screen it opens the list. It comes back again only after the next X.
                TaskListRuns.put(context, run);
                CalendarTaskList.notify(context, run, true);
            }
        }
    }

    private static boolean canOpenOverOtherApps(Context context) {
        final KeyguardManager keyguard = context.getSystemService(KeyguardManager.class);
        final boolean locked = keyguard != null && keyguard.isKeyguardLocked();
        return !locked && Settings.canDrawOverlays(context);
    }

    /**
     * Plans the wake-up for the next list that comes back, or none. Safe to call often: on every
     * process start, after X and after each wake-up.
     */
    public static void schedule(Context context) {
        try {
            final AlarmManager am = context.getSystemService(AlarmManager.class);
            final PendingIntent operation = pendingIntent(context);
            final long next = earliest(TaskListRuns.getAll(context));
            if (next > 0) {
                PermissionUtils.setWakeUp(context, am, next, operation);
            } else {
                am.cancel(operation);
            }
        } catch (RuntimeException e) {
            LogUtils.e("TaskListBringBack: could not schedule", e);
        }
    }

    /** @return the earliest time a list comes back, 0 if none does */
    @VisibleForTesting
    static long earliest(List<TaskListRuns.Run> runs) {
        long next = 0;
        for (TaskListRuns.Run run : runs) {
            if (!run.done && run.nextBack > 0 && (next == 0 || run.nextBack < next)) {
                next = run.nextBack;
            }
        }
        return next;
    }

    private static PendingIntent pendingIntent(Context context) {
        final Intent intent = new Intent(context, TaskListBringBack.class).setAction(ACTION);
        return PendingIntent.getBroadcast(context, ACTION.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
