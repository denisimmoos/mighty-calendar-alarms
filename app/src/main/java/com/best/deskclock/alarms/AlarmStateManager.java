/*
 * Copyright (C) 2013 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.alarms;

import static com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences;
import static com.best.deskclock.settings.PreferencesDefaultValues.ALARM_SNOOZE_DURATION_DISABLED;
import static com.best.deskclock.settings.PreferencesDefaultValues.DEFAULT_MISSED_ALARM_REPEAT_LIMIT;
import static com.best.deskclock.settings.PreferencesDefaultValues.TIMEOUT_NEVER;
import static com.best.deskclock.utils.AlarmUtils.ACTION_NEXT_ALARM_CHANGED_BY_CLOCK;

import android.annotation.SuppressLint;
import android.app.AlarmManager;
import android.app.AlarmManager.AlarmClockInfo;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.PowerManager;
import android.text.format.DateFormat;
import android.widget.Toast;

import com.best.deskclock.R;
import com.best.deskclock.base.AlarmAlertWakeLock;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.events.Events;
import com.best.deskclock.mighty.calendar.CalendarAlarmHooks;
import com.best.deskclock.mighty.calendar.CalendarAlarmLog;
import com.best.deskclock.mighty.calendar.CalendarAlarmRules;
import com.best.deskclock.mighty.calendar.CalendarAlarmTimes;
import com.best.deskclock.mighty.calendar.CalendarEventExtender;
import com.best.deskclock.mighty.calendar.CalendarWifiGate;
import com.best.deskclock.mighty.calendar.CalendarWifiPrescan;
import com.best.deskclock.mighty.mute.GlobalMuteController;
import com.best.deskclock.mighty.stats.DeviceStats;
import com.best.deskclock.mighty.tasker.CalendarTasker;
import com.best.deskclock.provider.Alarm;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.uicomponents.toast.CustomToast;
import com.best.deskclock.utils.AlarmUtils;
import com.best.deskclock.utils.DeviceUtils;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.PermissionUtils;
import com.best.deskclock.utils.RingtoneUtils;
import com.best.deskclock.utils.Utils;
import com.best.deskclock.utils.WidgetUtils;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * This class handles all the state changes for alarm instances. You need to
 * register all alarm instances with the state manager if you want them to
 * be activated. If a major time change has occurred (i.e. TIMEZONE_CHANGE, TIMESET_CHANGE),
 * then you must also re-register instances to fix their states.
 * <p>
 * Please see {@link #registerInstance} for special transitions when major time changes occur.
 * <p>
 * Following states:
 * <p>
 * SILENT_STATE:
 * This state is used when the alarm is activated, but doesn't need to display anything. It
 * is in charge of changing the alarm instance state to a NOTIFICATION_STATE.
 * <p>
 * NOTIFICATION_STATE:
 * This state is used to notify the user that the alarm will go off
 * It is in charge of triggering a FIRED_STATE or DISMISS_STATE
 * <p>
 * SNOOZED_STATE:
 * The SNOOZED_STATE behaves like a NOTIFICATION_STATE, but with a different message. It
 * also increments the alarm time in the instance to reflect the new snooze time.
 * <p>
 * FIRED_STATE:
 * The FIRED_STATE is used when the alarm is firing. It will start the AlarmService, and wait
 * until the user interacts with the alarm via SNOOZED_STATE or DISMISS_STATE change. If the user
 * doesn't then it might be changed to MISSED_STATE if auto-silenced was enabled.
 * <p>
 * MISSED_STATE:
 * The MISSED_STATE is used when the alarm already fired, but the user could not interact with
 * it. At this point the alarm instance is dead, and we check the parent alarm to see if we need
 * to disable or schedule a new alarm_instance. There is also a notification shown to the user
 * that he/she missed the alarm and that stays for
 * {@link AlarmInstance#MISSED_TIME_TO_LIVE_HOUR_OFFSET} or until the user acknowledges it.
 * <p>
 * DISMISS_STATE:
 * This is really a transient state that will properly delete the alarm instance. Use this state,
 * whenever you want to get rid of the alarm instance. This state will also check the alarm
 * parent to see if it should disable or schedule a new alarm instance.
 */
public final class AlarmStateManager extends BroadcastReceiver {

    /** Upper limit for the wake lock held while an alarm change is handled. */
    private static final long HANDLE_INTENT_WAKE_LOCK_TIMEOUT_MS = 60_000L;

    // Intent action to trigger an instance state change.
    public static final String CHANGE_STATE_ACTION = "change_state";

    // Extra key to set the desired state change.
    public static final String ALARM_STATE_EXTRA = "intent.extra.alarm.state";

    // Extra key to indicate the state change was launched from a notification.
    public static final String FROM_NOTIFICATION_EXTRA = "intent.extra.from.notification";

    /** How the user snoozed or dismissed (flip or shake), for the alarm log: a CalendarAlarmLog source. */
    public static final String SOURCE_EXTRA = "intent.extra.source";
    /** An alarm that rings this much after its time is logged as late. */
    private static final long LATE_AFTER_MS = 2 * 60 * 1000L;

    /** Snooze length in minutes picked in the notification of a calendar alarm. */
    public static final String SNOOZE_MINUTES_EXTRA = "intent.extra.snooze.minutes";

    // Intent category tags used to dismiss, disable or snooze an alarm
    public static final String ALARM_DISMISS_TAG = "DISMISS_TAG";
    public static final String ALARM_DISABLE_TAG = "DISABLE_TAG";
    public static final String ALARM_SNOOZE_TAG = "SNOOZE_TAG";

    public static final String ACTION_DISMISS_MISSED_ALARM = "dismiss_missed_alarm";

    // Buffer time in seconds to fire alarm instead of marking it missed.
    public static final int ALARM_FIRE_BUFFER = 15;

    // Intent action for an AlarmManager alarm serving only to set the next alarm indicators
    private static final String INDICATOR_ACTION = "indicator";

    // Extra key to set the global broadcast id.
    private static final String ALARM_GLOBAL_ID_EXTRA = "intent.extra.alarm.global.id";

    // Intent category tag used when schedule state change intents in alarm manager.
    private static final String ALARM_MANAGER_TAG = "ALARM_MANAGER";
    private static final String ACTION_SET_POWEROFF_ALARM = "org.codeaurora.poweroffalarm.action.SET_ALARM";
    private static final String ACTION_CANCEL_POWEROFF_ALARM = "org.codeaurora.poweroffalarm.action.CANCEL_ALARM";
    private static final String POWER_OFF_ALARM_PACKAGE = "com.qualcomm.qti.poweroffalarm";
    private static final String TIME = "time";

    // Schedules alarm state transitions; can be mocked for testing purposes.
    private static final StateChangeScheduler sStateChangeScheduler = new AlarmManagerStateChangeScheduler();

    private static Calendar getCurrentTime() {
        return DataModel.getDataModel().getCalendar();
    }

    /**
     * Update the next alarm stored in framework.
     * This value is displayed:
     * <ul>
     *     <li>in the Clock tab of this app</li>
     *     <li>in the app's digital widgets (if accessible)</li>
     * </ul>
     * <p>
     * Note: This method performs operations that require access to credential-protected storage.
     * Therefore, if the user is currently locked (i.e., the device is in Direct Boot mode),
     * the update will be skipped to avoid runtime exceptions when accessing system services
     * like {@code AppWidgetManager}.</p>
     */
    public static void updateNextAlarm(Context context) {
        // Inside a batch (a calendar check) the update runs once, when the batch ends (#86).
        final int[] batch = sBatch.get();
        if (batch[0] > 0) {
            batch[1] = 1;
            return;
        }
        Context storageContext = Utils.getSafeStorageContext(context);

        // Important: Do not proceed if the user is locked (direct boot mode).
        // Updating widgets may fail because credential-protected storage
        // is not yet accessible, and AppWidgetManager.getAppWidgetIds() will throw an exception.
        // Fix https://github.com/BlackyHawky/Clock/issues/369#issuecomment-3344303993
        if (!DeviceUtils.isUserUnlocked(storageContext)) {
            return;
        }

        final AlarmInstance nextAlarm = getNextFiringAlarm(context);

        if (nextAlarm != null) {
            setPowerOffAlarm(context, nextAlarm);
        }

        updateNextAlarmInAlarmManager(context, nextAlarm);

        // Profiles with a Wi-Fi condition need a fresh Wi-Fi scan shortly before they ring.
        CalendarWifiPrescan.schedule(context);

        // Adding a Handler ensures better fluidity when activating/deactivating the alarm.
        // Several changes in a row (deleting the alarms of an event, then setting new ones) share
        // one refresh of the widgets and the Clock tab: a new request replaces the waiting one (#86).
        final Context appContext = context.getApplicationContext();
        synchronized (AlarmStateManager.class) {
            if (sWidgetRefresh != null) {
                AppExecutors.getMainThread().removeCallbacks(sWidgetRefresh);
            }
            sWidgetRefresh = () -> {
                synchronized (AlarmStateManager.class) {
                    sWidgetRefresh = null;
                }
                Intent nextAlarmChangedIntent = new Intent(ACTION_NEXT_ALARM_CHANGED_BY_CLOCK);
                nextAlarmChangedIntent.setPackage(appContext.getPackageName());
                appContext.sendBroadcast(nextAlarmChangedIntent);

                WidgetUtils.updateAllDigitalWidgets(appContext);
            };
            AppExecutors.getMainThread().postDelayed(sWidgetRefresh, WIDGET_REFRESH_DELAY_MS);
        }
    }

    /** How long the widget refresh waits for further changes. */
    static final long WIDGET_REFRESH_DELAY_MS = 600;

    /** The waiting widget refresh of {@link #updateNextAlarm}, or {@code null}. */
    private static Runnable sWidgetRefresh;

    /** Per thread: depth of {@link #beginBatch} calls, and 1 if an update waits for the end. */
    private static final ThreadLocal<int[]> sBatch = ThreadLocal.withInitial(() -> new int[2]);

    /**
     * Starts a batch of alarm changes on this thread, for example a calendar check that sets or
     * removes many alarms: {@link #updateNextAlarm} then runs once, at {@link #endBatch}, instead
     * of once per alarm (#86). Always pair with {@link #endBatch} in a {@code finally}.
     */
    public static void beginBatch() {
        sBatch.get()[0]++;
    }

    /** Ends a batch started with {@link #beginBatch}, and updates the next alarm if it changed. */
    public static void endBatch(Context context) {
        final int[] batch = sBatch.get();
        if (batch[0] > 0 && --batch[0] == 0 && batch[1] != 0) {
            batch[1] = 0;
            updateNextAlarm(context);
        }
    }

    /**
     * Returns an alarm instance of an alarm that's going to fire next.
     *
     * @param context application context
     * @return an alarm instance that will fire the earliest relative to current time.
     */
    public static AlarmInstance getNextFiringAlarm(Context context) {
        final ContentResolver cr = context.getContentResolver();
        final String activeAlarmQuery = AlarmInstance.ALARM_STATE + "<" + AlarmInstance.FIRED_STATE;
        final List<AlarmInstance> alarmInstances = AlarmInstance.getInstances(cr, activeAlarmQuery);

        AlarmInstance nextAlarm = null;
        for (AlarmInstance instance : alarmInstances) {
            if (nextAlarm == null || instance.getAlarmTime().before(nextAlarm.getAlarmTime())) {
                nextAlarm = instance;
            }
        }
        return nextAlarm;
    }

    /**
     * Like {@link #getNextFiringAlarm}, but leaves out calendar alarms that will stay quiet
     * because their profile only rings near certain Wi-Fi networks and the phone is not near
     * one right now (and no other matching profile rings for them). This is the alarm the
     * widgets and the app show as the next one. The Wi-Fi is checked again when an alarm is
     * due, so the skipped alarms stay scheduled.
     *
     * @return the next alarm that will ring, as far as is known now, or {@code null}
     */
    public static AlarmInstance getNextRingingAlarm(Context context) {
        // Inside one widget update the answer is worked out once (#87).
        final AlarmInstance[] pinned = sPinnedNext.get();
        if (pinned != null) {
            return pinned[0];
        }
        sNextAlarmReadOnMainForTest |= android.os.Looper.myLooper() == android.os.Looper.getMainLooper();
        final ContentResolver cr = context.getContentResolver();
        final String activeAlarmQuery = AlarmInstance.ALARM_STATE + "<" + AlarmInstance.FIRED_STATE;
        final List<AlarmInstance> alarmInstances = new java.util.ArrayList<>(AlarmInstance.getInstances(cr, activeAlarmQuery));
        alarmInstances.sort((a, b) -> a.getAlarmTime().compareTo(b.getAlarmTime()));
        final CalendarWifiGate.QuietCheck quiet =
            new CalendarWifiGate.QuietCheck(context);
        // Settings > Quiet time > Global off: the alarms before its end don't ring.
        for (AlarmInstance instance : alarmInstances) {
            if (isInGlobalOff(context, instance)) {
                continue;
            }
            if (!quiet.staysQuiet(instance)) {
                return instance;
            }
        }
        return null;
    }

    /** Tests: whether the next alarm was read from the database on the main thread (#93). */
    @androidx.annotation.VisibleForTesting
    public static volatile boolean sNextAlarmReadOnMainForTest;

    /** Per thread: the next ringing alarm while {@link #withNextRingingAlarm} runs, else null. */
    private static final ThreadLocal<AlarmInstance[]> sPinnedNext = new ThreadLocal<>();

    /**
     * Runs {@code work} with {@link #getNextRingingAlarm} worked out once: every call inside
     * returns that same answer. A widget update asks for the next alarm many times (time, title,
     * place, sizes, both orientations), and with Wi-Fi profiles each answer reads the database
     * and the calendar (#87). Nested calls keep the outer answer.
     */
    public static void withNextRingingAlarm(Context context, Runnable work) {
        if (sPinnedNext.get() != null) {
            work.run();
            return;
        }
        withNextRingingAlarm(getNextRingingAlarm(context), work);
    }

    /**
     * Runs {@code work} with {@link #getNextRingingAlarm} answering {@code next}, worked out
     * before, for example off the main thread (#93). Nested calls keep the outer answer.
     */
    public static void withNextRingingAlarm(@androidx.annotation.Nullable AlarmInstance next, Runnable work) {
        if (sPinnedNext.get() != null) {
            work.run();
            return;
        }
        sPinnedNext.set(new AlarmInstance[]{next});
        try {
            work.run();
        } finally {
            sPinnedNext.remove();
        }
    }

    /** @return {@code true} if Global off (Settings > Quiet time) lasts past the alarm's time */
    private static boolean isInGlobalOff(Context context, AlarmInstance instance) {
        return GlobalMuteController.isOffActive(context)
            && instance.getAlarmTime().getTimeInMillis() < GlobalMuteController.getOffEndTime(context);
    }

    /**
     * Used in L and later devices where "next alarm" is stored in the Alarm Manager.
     */
    private static void updateNextAlarmInAlarmManager(Context context, AlarmInstance nextAlarm) {
        // Sets a surrogate alarm with alarm manager that provides the AlarmClockInfo for the
        // alarm that is going to fire next. The operation is constructed such that it is ignored
        // by AlarmStateManager.

        final AlarmManager alarmManager = context.getApplicationContext().getSystemService(AlarmManager.class);

        final int flags = (nextAlarm == null ? PendingIntent.FLAG_NO_CREATE : 0) | PendingIntent.FLAG_IMMUTABLE;
        final PendingIntent operation = PendingIntent.getBroadcast(context, 0, createIndicatorIntent(context), flags);

        if (nextAlarm != null) {
            LogUtils.i("Setting upcoming AlarmClockInfo for alarm: " + nextAlarm.mId);
            long alarmTime = realAlarmTime(context, nextAlarm).getTimeInMillis();

            // Create an intent that can be used to show or edit details of the next alarm.
            PendingIntent viewIntent = PendingIntent.getActivity(context, nextAlarm.hashCode(),
                AlarmNotifications.createViewAlarmIntent(context, nextAlarm),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

            final AlarmClockInfo info = new AlarmClockInfo(alarmTime, viewIntent);
            updateNextAlarm(alarmManager, info, operation);
        } else if (operation != null) {
            LogUtils.i("Canceling upcoming AlarmClockInfo");
            alarmManager.cancel(operation);
        }
    }

    private static void updateNextAlarm(AlarmManager am, AlarmClockInfo info, PendingIntent op) {
        // Without "Alarms & reminders" (Android 12/12L) setAlarmClock throws. The alarms themselves
        // are still set (inexactly), only the system's next-alarm indicator is missing then.
        try {
            am.setAlarmClock(info, op);
        } catch (SecurityException e) {
            LogUtils.w("Cannot set the next alarm indicator without exact alarm access", e);
        }
    }

    /**
     * Used by dismissed and missed states, to update parent alarm. This will either
     * disable, delete or reschedule parent alarm.
     *
     * @param context  application context
     * @param instance to update parent for
     */
    private static void updateParentAlarm(Context context, AlarmInstance instance) {
        ContentResolver cr = context.getContentResolver();
        Alarm alarm = Alarm.getAlarm(cr, instance.mAlarmId);
        if (alarm == null) {
            LogUtils.e("Parent has been deleted with instance: " + instance);
            return;
        }

        if (!alarm.isRecurring()) {
            if (alarm.deleteAfterUse) {
                LogUtils.i("Deleting parent alarm: " + alarm.id);
                Alarm.deleteAlarm(cr, alarm.id);
            } else {
                LogUtils.i("Disabling parent alarm: " + alarm.id);
                alarm.enabled = false;
                alarm.updateAlarm(cr);
            }
        } else if (alarm.isIntervalRepeating()) {
            alarm.intervalFireCount++;
            if (alarm.hasReachedIntervalMax()) {
                LogUtils.i("Interval max reached; disabling parent alarm: " + alarm.id);
                alarm.enabled = false;
                alarm.updateAlarm(cr);
                return;
            }
            alarm.updateAlarm(cr);

            final AlarmInstance nextRepeatedInstance = alarm.createInstanceAfter(instance.getAlarmTime());
            LogUtils.i("Creating new instance for interval alarm " + alarm.id + " at " +
                AlarmUtils.getFormattedTime(context, nextRepeatedInstance.getAlarmTime()));
            nextRepeatedInstance.addInstance(cr);
            registerInstance(context, nextRepeatedInstance, true);
        } else {
            AlarmInstance nextRepeatedInstance;

            if (instance.mAlarmState == AlarmInstance.PREDISMISSED_STATE) {
                // Skip-to-next / permanent dismiss button: schedule strictly after this instance.
                nextRepeatedInstance = alarm.createInstanceAfter(instance.getAlarmTime());
            } else {
                // Schedule the next repeating instance which may be before the current instance if a
                // time jump has occurred. Otherwise, if the current instance is the next instance
                // and has already been fired, schedule the subsequent instance.
                nextRepeatedInstance = alarm.createInstanceAfter(getCurrentTime());
                if (instance.mAlarmState > AlarmInstance.FIRED_STATE
                    && nextRepeatedInstance.getAlarmTime().equals(instance.getAlarmTime())) {
                    nextRepeatedInstance = alarm.createInstanceAfter(instance.getAlarmTime());
                }
            }

            LogUtils.i("Creating new instance for repeating alarm " + alarm.id + " at " +
                AlarmUtils.getFormattedTime(context, nextRepeatedInstance.getAlarmTime()));
            nextRepeatedInstance.addInstance(cr);
            registerInstance(context, nextRepeatedInstance, true);
        }
    }

    /**
     * Utility method to create a proper change state intent.
     *
     * @param context  application context
     * @param tag      used to make intent differ from other state change intents.
     * @param instance to change state to
     * @param state    to change to.
     * @return intent that can be used to change an alarm instance state
     */
    public static Intent createStateChangeIntent(Context context, String tag, AlarmInstance instance, Integer state) {
        // This intent is directed to AlarmService, though the actual handling of it occurs here
        // in AlarmStateManager. The reason is that evidence exists showing the jump between the
        // broadcast receiver (AlarmStateManager) and service (AlarmService) can be thwarted by the
        // Out Of Memory killer. If clock is killed during that jump, firing an alarm can fail to
        // occur. To be safer, the call begins in AlarmService, which has the power to display the
        // firing alarm if needed, so no jump is needed.
        Intent intent = AlarmInstance.createIntent(context, AlarmService.class, instance.mId);
        intent.setAction(CHANGE_STATE_ACTION);
        intent.addCategory(tag);
        intent.putExtra(ALARM_GLOBAL_ID_EXTRA, SettingsDAO.getGlobalIntentId(getDefaultSharedPreferences(context)));
        if (state != null) {
            intent.putExtra(ALARM_STATE_EXTRA, state.intValue());
        }
        return intent;
    }

    /**
     * Schedule alarm instance state changes with {@link AlarmManager}.
     *
     * @param ctx      application context
     * @param time     to trigger state change
     * @param instance to change state to
     * @param newState to change to
     */
    private static void scheduleInstanceStateChange(Context ctx, Calendar time, AlarmInstance instance, int newState) {
        sStateChangeScheduler.scheduleInstanceStateChange(ctx, time, instance, newState);
    }

    /**
     * Cancel all {@link AlarmManager} timers for instance.
     *
     * @param ctx      application context
     * @param instance to disable all {@link AlarmManager} timers
     */
    private static void cancelScheduledInstanceStateChange(Context ctx, AlarmInstance instance) {
        sStateChangeScheduler.cancelScheduledInstanceStateChange(ctx, instance);
    }

    /** A calendar alarm that fires more than this before its real moment waits for it. */
    private static final long EARLY_FIRE_MS = 30 * 1000L;

    /**
     * @return {@code true} if an alarm fires because its clock time came, while its real moment is
     * still to come: in the repeated hour of autumn, the clock time is read as the first of the
     * two, an hour early
     */
    public static boolean firesBeforeRealTime(Calendar clockTime, Calendar real, long now) {
        return real != null && real.getTimeInMillis() - now > EARLY_FIRE_MS
            && clockTime.getTimeInMillis() - now <= EARLY_FIRE_MS;
    }

    /**
     * @return the moment the instance really rings. Its clock time is ambiguous in the repeated
     * hour of autumn and means another moment after a time zone change, so the real moment kept
     * by {@link CalendarAlarmTimes} wins where it fits.
     */
    private static Calendar realAlarmTime(Context context, AlarmInstance instance) {
        return CalendarAlarmTimes.alarmTimeOf(context, instance);
    }

    /**
     * @return a time computed from the instance's clock time, moved by the difference to its real
     * moment, or {@code null} for {@code null}
     */
    private static Calendar shiftedToRealTime(Context context, AlarmInstance instance, Calendar fromClockTime) {
        if (fromClockTime == null) {
            return null;
        }
        final long shift = realAlarmTime(context, instance).getTimeInMillis()
            - instance.getAlarmTime().getTimeInMillis();
        if (shift == 0) {
            return fromClockTime;
        }
        final Calendar shifted = (Calendar) fromClockTime.clone();
        shifted.setTimeInMillis(fromClockTime.getTimeInMillis() + shift);
        return shifted;
    }

    /**
     * @return when the ringing instance stops on its own: a moved end (kept ringing after a
     * snooze press, or waited for another alarm) or its normal end; {@code null} for never
     */
    private static Calendar timeoutOf(Context context, AlarmInstance instance) {
        final Calendar moved = CalendarAlarmTimes.getRingEnd(context, instance.mId);
        if (moved != null) {
            return moved;
        }
        return shiftedToRealTime(context, instance, instance.getTimeout(context));
    }

    /** Remembers the real moment a snoozed instance rings again, to the minute. */
    private static void rememberSnoozeTime(Context context, AlarmInstance instance, Calendar until) {
        final long minute = 60_000L;
        final long millis = until.getTimeInMillis() - Math.floorMod(until.getTimeInMillis(), minute);
        CalendarAlarmTimes.setRealTime(context, instance.mId, millis);
    }

    /**
     * Another alarm is ringing, so this one that just fired waits in the queue without sound. Its
     * maximum ring time must not run out while it waits, and it has not really rung yet.
     */
    public static void onQueuedBehindAnotherAlarm(Context context, AlarmInstance instance) {
        cancelScheduledInstanceStateChange(context, instance);
        // Should the alarms be registered again while it waits (a change of time or language),
        // it must not end with its old ring time; a day at most, in case it is never started.
        CalendarAlarmTimes.setRingEnd(context, instance.mId,
            System.currentTimeMillis() + java.util.concurrent.TimeUnit.DAYS.toMillis(1));
        CalendarAlarmLog.forgetLastRang(context, instance);
    }

    /**
     * An alarm that waited for another one starts ringing now: its full ring time counts from
     * now, and the log says it rang now, after another alarm.
     */
    public static void onQueuedAlarmStarts(Context context, AlarmInstance instance) {
        final Calendar normalEnd = instance.getTimeout(context);
        if (normalEnd != null) {
            final long length = Math.max(0, normalEnd.getTimeInMillis() - instance.getAlarmTime().getTimeInMillis());
            final Calendar end = Calendar.getInstance();
            end.setTimeInMillis(System.currentTimeMillis() + length);
            CalendarAlarmTimes.setRingEnd(context, instance.mId, end.getTimeInMillis());
            scheduleInstanceStateChange(context, end, instance, AlarmInstance.MISSED_STATE);
        }
        final long lateMillis = System.currentTimeMillis() - realAlarmTime(context, instance).getTimeInMillis();
        CalendarAlarmLog.record(context, instance,
            CalendarAlarmLog.RANG,
            lateMillis >= LATE_AFTER_MS ? (int) (lateMillis / 60000L) : 0,
            CalendarAlarmLog.RANG_AFTER_OTHER);
    }

    /**
     * This will set the alarm instance to the SILENT_STATE and update
     * the application notifications and schedule any state changes that need
     * to occur in the future.
     *
     * @param context  application context
     * @param instance to set state to
     */
    public static void setSilentState(Context context, AlarmInstance instance) {
        LogUtils.i("Setting silent state to instance " + instance.mId);

        // Update alarm in db
        ContentResolver contentResolver = context.getContentResolver();
        instance.mAlarmState = AlarmInstance.SILENT_STATE;
        instance.updateInstance(contentResolver);

        // Setup instance notification and scheduling timers
        AlarmNotifications.clearNotification(context, instance);
        scheduleInstanceStateChange(context, shiftedToRealTime(context, instance, instance.getNotificationTime(context)),
            instance, AlarmInstance.NOTIFICATION_STATE);
    }

    /**
     * This will set the alarm instance to the NOTIFICATION_STATE and update
     * the application notifications and schedule any state changes that need
     * to occur in the future.
     *
     * @param context  application context
     * @param instance to set state to
     */
    public static void setNotificationState(Context context, AlarmInstance instance) {
        LogUtils.i("Setting notification state to instance " + instance.mId);

        // Update alarm state in db
        ContentResolver contentResolver = context.getContentResolver();
        instance.mAlarmState = AlarmInstance.NOTIFICATION_STATE;
        instance.updateInstance(contentResolver);

        // Setup instance notification and scheduling timers. During Global off the alarm won't
        // ring, so no "upcoming alarm" notification either.
        if (!isInGlobalOff(context, instance)) {
            AlarmNotifications.showUpcomingNotification(context, instance);
        }
        scheduleInstanceStateChange(context, realAlarmTime(context, instance), instance, AlarmInstance.FIRED_STATE);
    }

    /**
     * The decision before ringing threw (#99): "still unknown means ring and log it". Reads the
     * instance again and, unless it is gone or dismissed, sets it FIRED without the calendar
     * decisions, with its normal timeout, and writes a "rang" log entry that says why. Runs off
     * the main thread.
     *
     * @return the instance to ring, or {@code null} if it is gone or dismissed
     */
    static AlarmInstance setFiredAfterFailedDecision(Context context, long instanceId) {
        final ContentResolver cr = context.getContentResolver();
        final AlarmInstance instance = AlarmInstance.getInstance(cr, instanceId);
        if (instance == null || instance.mAlarmState == AlarmInstance.DISMISSED_STATE
            || instance.mAlarmState == AlarmInstance.PREDISMISSED_STATE) {
            return null;
        }
        if (instance.mAlarmState == AlarmInstance.FIRED_STATE) {
            // The decision got as far as setting it FIRED (and logging it) before it threw.
            return instance;
        }
        try {
            final long lateMillis = System.currentTimeMillis() - instance.getAlarmTime().getTimeInMillis();
            CalendarAlarmLog.record(context, instance, CalendarAlarmLog.RANG,
                lateMillis >= LATE_AFTER_MS ? (int) (lateMillis / 60000L) : 0,
                CalendarAlarmLog.RANG_DECISION_FAILED);
            instance.mAlarmState = AlarmInstance.FIRED_STATE;
            instance.updateInstance(cr);
            final Calendar timeout = timeoutOf(context, instance);
            if (timeout != null) {
                scheduleInstanceStateChange(context, timeout, instance, AlarmInstance.MISSED_STATE);
            }
            updateNextAlarm(context);
        } catch (RuntimeException e) {
            // Rings anyway with what is known.
            LogUtils.e("Could not set alarm " + instanceId + " FIRED after a failed decision", e);
            instance.mAlarmState = AlarmInstance.FIRED_STATE;
        }
        return instance;
    }

    /**
     * This will set the alarm instance to the FIRED_STATE and update
     * the application notifications and schedule any state changes that need
     * to occur in the future.
     *
     * @param context  application context
     * @param instance to set state to
     */
    public static void setFiredState(Context context, AlarmInstance instance) {
        LogUtils.i("Setting fire state to instance " + instance.mId);

        // Calendar decisions: real time in autumn, Wi-Fi condition, hand-over, replaced snoozes.
        final boolean wasFiring = instance.mAlarmState == AlarmInstance.FIRED_STATE;
        final CalendarAlarmHooks.Decision decision = CalendarAlarmHooks.beforeFire(context, instance);
        switch (decision.action) {
            case WAIT -> {
                scheduleInstanceStateChange(context, decision.waitUntil, instance, AlarmInstance.FIRED_STATE);
                return;
            }
            case SKIP -> {
                CalendarWifiGate.notifySkipped(context, instance, decision.skipReason);
                // Like a dismissed alarm: the one-time calendar alarm is used up.
                deleteInstanceAndUpdateParent(context, instance, false, false);
                return;
            }
            case GLOBAL_OFF -> {
                CalendarAlarmLog.record(context, instance, CalendarAlarmLog.SKIPPED, 0,
                    CalendarAlarmLog.SKIP_GLOBAL_OFF);
                deleteInstanceAndUpdateParent(context, instance, false, false);
                return;
            }
            default -> {
            }
        }
        for (AlarmInstance replaced : decision.replaced) {
            deleteInstanceAndUpdateParent(context, replaced, false, false);
        }

        if (!wasFiring) {
            // Rang late if the phone could not wake the app in time, for example in deep sleep.
            final long lateMillis = System.currentTimeMillis() - realAlarmTime(context, instance).getTimeInMillis();
            final int lateMinutes = lateMillis >= LATE_AFTER_MS ? (int) (lateMillis / 60000L) : 0;
            CalendarAlarmLog.record(context, instance, CalendarAlarmLog.RANG, lateMinutes, decision.logDetails);
            // The profile's Tasker task, if it has one for this alarm (#77).
            CalendarTasker.onRang(context, instance, instance.mAlarmState == AlarmInstance.SNOOZE_STATE);
            // The profile's task list, if it has one for this alarm.
            com.best.deskclock.mighty.tasklist.CalendarTaskList.onRang(context, instance,
                instance.mAlarmState == AlarmInstance.SNOOZE_STATE);
        }

        // Update alarm state in db
        ContentResolver contentResolver = context.getContentResolver();
        instance.mAlarmState = AlarmInstance.FIRED_STATE;

        // If the alarm ringtone is set to "Random", assign a random ringtone uri to the alarm.
        Alarm alarm = Alarm.getAlarm(context.getContentResolver(), instance.mAlarmId);
        if (alarm != null) {
            if (RingtoneUtils.isRandomRingtone(alarm.alert)) {
                instance.mRingtone = RingtoneUtils.getRandomRingtoneUri();
            } else if (RingtoneUtils.isRandomCustomRingtone(alarm.alert)) {
                instance.mRingtone = RingtoneUtils.getRandomCustomRingtoneUri();
            }
        }

        instance.updateInstance(contentResolver);

        if (instance.mAlarmId != null) {
            // if the time changed *backward* and pushed an instance from missed back to fired,
            // remove any other scheduled instances that may exist
            AlarmInstance.deleteOtherInstances(context, contentResolver, instance.mAlarmId, instance.mId);
        }

        Events.sendAlarmEvent(R.string.action_fire, 0);

        Calendar timeout = timeoutOf(context, instance);
        if (timeout != null) {
            scheduleInstanceStateChange(context, timeout, instance, AlarmInstance.MISSED_STATE);
        }

        // Instance not valid anymore, so find next alarm that will fire and notify system
        updateNextAlarm(context);
    }

    /**
     * This will set the alarm instance to the SNOOZE_STATE and update
     * the application notifications and schedule any state changes that need
     * to occur in the future.
     *
     * @param context  application context
     * @param instance to set state to
     */
    public static void setSnoozeState(final Context context, AlarmInstance instance, boolean showToast) {
        setSnoozeState(context, instance, showToast, null);
    }

    /**
     * Same as {@link #setSnoozeState(Context, AlarmInstance, boolean)}, but allows the caller to
     * force an explicit snooze duration (in minutes) for this snooze, bypassing both the alarm's
     * configured snooze duration and any progressive snooze extension. Used when the user
     * explicitly picks a duration (e.g. long-pressing the snooze button).
     *
     * @param explicitDurationMinutes the duration to snooze for, or {@code null} to use the
     *                                normal (possibly progressive) computed duration
     */
    public static void setSnoozeState(final Context context, AlarmInstance instance, boolean showToast,
                                      Integer explicitDurationMinutes) {
        setSnoozeState(context, instance, showToast, explicitDurationMinutes, CalendarAlarmLog.SNOOZED);
    }

    /**
     * A snooze asked for by a button or gesture (volume, power, flip, shake) on a ringing calendar
     * alarm that may not be snoozed: the profile has snoozing off or its snooze limit is reached.
     * The alarm keeps ringing, and each press moves its end later by the first snooze length
     * (stop at 8:40, a press makes it 8:45, another 8:50), so the press never
     * ends it. Only Dismiss, or a full ring without an answer, does.
     *
     * @return {@code true} if the instance is such an alarm and keeps ringing
     */
    public static boolean keepRingingInsteadOfSnooze(Context context, AlarmInstance instance) {
        if (instance == null || instance.mAlarmState != AlarmInstance.FIRED_STATE) {
            return false;
        }
        final com.best.deskclock.provider.CalendarProfile profile =
            CalendarAlarmRules.getProfileForAlarm(context.getContentResolver(), instance.mAlarmId);
        if (profile == null) {
            return false;
        }
        final AlarmInstance stored = AlarmInstance.getInstance(context.getContentResolver(), instance.mId);
        if (stored == null || stored.mAlarmState != AlarmInstance.FIRED_STATE) {
            return false;
        }
        if (stored.mAutoSilenceDuration > 0) {
            // Each press lets it ring longer by the first snooze length (5 minutes when the
            // profile doesn't snooze), counted from when it would stop now.
            final int snoozeMinutes = profile.snoozeDuration > 0
                ? profile.snoozeDuration : com.best.deskclock.provider.CalendarProfile.DEFAULT_SNOOZE_MINUTES;
            final Calendar current = timeoutOf(context, stored);
            final Calendar end = current != null ? (Calendar) current.clone() : getCurrentTime();
            end.add(Calendar.MINUTE, snoozeMinutes);
            LogUtils.i("Calendar alarm instance " + stored.mId + " may not be snoozed: keeps ringing until "
                + end.getTime());
            // Kept, so a re-registration (time or language change) doesn't fall back to the old end.
            CalendarAlarmTimes.setRingEnd(context, stored.mId, end.getTimeInMillis());
            scheduleInstanceStateChange(context, end, stored, AlarmInstance.MISSED_STATE);
        } else {
            LogUtils.i("Calendar alarm instance " + stored.mId + " may not be snoozed: keeps ringing");
        }
        return true;
    }

    /**
     * @param logType what the calendar alarm log says about this snooze, or {@code null} for nothing
     */
    private static void setSnoozeState(final Context context, AlarmInstance instance, boolean showToast,
                                       Integer explicitDurationMinutes, String logType) {
        final SharedPreferences prefs = getDefaultSharedPreferences(context);
        final ContentResolver contentResolver = context.getContentResolver();
        final Alarm alarm = instance.mAlarmId != null ? Alarm.getAlarm(contentResolver, instance.mAlarmId) : null;

        final int baseSnoozeMinutes = instance.mSnoozeDuration;
        // A calendar alarm that may not be snoozed (any more) keeps ringing when a button or
        // gesture asks for a snooze; only Dismiss or its maximum ring time ends it.
        if ((explicitDurationMinutes == null && baseSnoozeMinutes == ALARM_SNOOZE_DURATION_DISABLED)
            || CalendarAlarmRules.isSnoozeLimitReached(contentResolver, instance)) {
            if (keepRingingInsteadOfSnooze(context, instance)) {
                return;
            }
        }

        // If the "Snooze duration" setting has been set to "None" simply dismiss the alarm,
        // unless the user explicitly requested a specific snooze duration.
        if (explicitDurationMinutes == null && baseSnoozeMinutes == ALARM_SNOOZE_DURATION_DISABLED) {
            deleteInstanceAndUpdateParent(context, instance, true);
            return;
        }

        // Calendar alarms may limit how often they can be snoozed. Once the limit is reached,
        // snoozing dismisses the alarm instead.
        if (CalendarAlarmRules.isSnoozeLimitReached(contentResolver, instance)) {
            LogUtils.i("Snooze limit reached for calendar alarm instance " + instance.mId + ", dismissing");
            CalendarAlarmLog.record(context, instance, CalendarAlarmLog.DISMISSED, 0,
                CalendarAlarmLog.DISMISSED_SNOOZE_LIMIT);
            deleteInstanceAndUpdateParent(context, instance, true, false);
            return;
        }

        // Compute the progressive snooze duration for this upcoming snooze if the parent alarm
        // has snooze extension enabled: base duration + (count - 1) * extension, capped by the
        // configured maximum (if any). An explicit user-chosen duration always takes priority.
        final int upcomingSnoozeCount = instance.mSnoozeCount + 1;
        int snoozeMinutes;
        if (explicitDurationMinutes != null) {
            snoozeMinutes = Math.max(1, explicitDurationMinutes);
        } else if (alarm != null && alarm.snoozeExtendEnabled) {
            int extendedMinutes = alarm.snoozeDuration + (upcomingSnoozeCount - 1) * alarm.snoozeExtendMinutes;
            if (alarm.snoozeExtendMaxMinutes > 0) {
                extendedMinutes = Math.min(extendedMinutes, alarm.snoozeExtendMaxMinutes);
            }
            snoozeMinutes = Math.max(1, extendedMinutes);
            LogUtils.i("Progressive snooze for instance " + instance.mId + ": snoozeCount=" + upcomingSnoozeCount
                + ", computed duration=" + snoozeMinutes + " min");
        } else {
            snoozeMinutes = baseSnoozeMinutes;
        }

        Calendar newAlarmTime = Calendar.getInstance();

        // Stop alarm if this instance is firing it
        AlarmService.stopAlarm(context, instance);

        // Calculate the new snooze alarm time
        newAlarmTime.add(Calendar.MINUTE, snoozeMinutes);

        // Update alarm state and new alarm time in db.
        LogUtils.i("Setting snoozed state to instance " + instance.mId + " for "
            + AlarmUtils.getFormattedTime(context, newAlarmTime));
        instance.setAlarmTime(newAlarmTime);
        instance.mAlarmState = AlarmInstance.SNOOZE_STATE;
        instance.mSnoozeCount++;
        instance.updateInstance(contentResolver);
        rememberSnoozeTime(context, instance, newAlarmTime);
        CalendarAlarmTimes.clearRingEnd(context, instance.mId);

        // A calendar alarm at the end of an event may extend the event until it rings again.
        // The instance keeps the snooze time to the minute, which is when it rings again.
        // Logged first: extending a repeating event gives its occurrence a new event id, and the
        // log entries are moved to it, this one included.
        if (logType != null) {
            CalendarAlarmLog.record(context, instance, logType, snoozeMinutes, null);
        }
        // Only a snooze by the user extends the event. An alarm that stopped after its maximum
        // ring time without an answer (or did not ring at all) leaves the event as it is.
        if (CalendarAlarmLog.SNOOZED.equals(logType)) {
            CalendarEventExtender.onSnoozed(context, instance,
                realAlarmTime(context, instance).getTimeInMillis());
        }
        // Only a snooze by the user starts the profile's Tasker task (#77).
        if (CalendarAlarmLog.SNOOZED.equals(logType)) {
            CalendarTasker.onSnoozed(context, instance, snoozeMinutes);
        }
        DeviceStats.onAlarmSnoozed(context);

        // Setup instance notification and scheduling timers
        AlarmNotifications.showSnoozeNotification(context, instance);
        scheduleInstanceStateChange(context, realAlarmTime(context, instance), instance, AlarmInstance.FIRED_STATE);

        // Display the snooze minutes in a toast.
        final int finalSnoozeMinutes = snoozeMinutes;
        if (showToast) {
            AppExecutors.getMainThread().post(() -> {
                String displayTime = String.format(
                    context.getResources().getQuantityText(R.plurals.alarm_alert_snooze_set, finalSnoozeMinutes).toString(),
                    finalSnoozeMinutes);
                if (DataModel.getDataModel().isApplicationInForeground()) {
                    CustomToast.showLong(context, displayTime);
                } else {
                    Toast.makeText(context, displayTime, Toast.LENGTH_LONG).show();
                }
            });
        }

        // Instance time changed, so find next alarm that will fire and notify system
        updateNextAlarm(context);
    }

    /**
     * Computes the snooze duration (in minutes) that would apply the next time the given instance
     * is snoozed, taking progressive snooze extension into account. Useful for UI that wants to
     * preview the upcoming snooze duration (e.g. a snooze button label).
     */
    public static int computeNextSnoozeMinutes(Context context, Alarm alarm, AlarmInstance instance) {
        final int baseSnoozeMinutes = instance != null ? instance.mSnoozeDuration : alarm.snoozeDuration;
        if (baseSnoozeMinutes == ALARM_SNOOZE_DURATION_DISABLED) {
            return ALARM_SNOOZE_DURATION_DISABLED;
        }

        if (alarm == null || !alarm.snoozeExtendEnabled) {
            return baseSnoozeMinutes;
        }

        final int upcomingSnoozeCount = (instance != null ? instance.mSnoozeCount : 0) + 1;
        int extendedMinutes = alarm.snoozeDuration + (upcomingSnoozeCount - 1) * alarm.snoozeExtendMinutes;
        if (alarm.snoozeExtendMaxMinutes > 0) {
            extendedMinutes = Math.min(extendedMinutes, alarm.snoozeExtendMaxMinutes);
        }
        return Math.max(1, extendedMinutes);
    }

    /**
     * This will set the alarm instance to the MISSED_STATE and update
     * the application notifications and schedule any state changes that need
     * to occur in the future.
     *
     * @param context  application context
     * @param instance to set state to
     */
    public static void setMissedState(Context context, AlarmInstance instance) {
        LogUtils.i("Setting missed state to instance " + instance.mId);

        ContentResolver contentResolver = context.getContentResolver();

        final int maxMissedAlarmRepeatCount = instance.mMissedAlarmRepeatLimit;

        // Rang without an answer until its maximum ring time, or did not ring at all at its time,
        // for example because the phone was off.
        final boolean rang = instance.mAlarmState == AlarmInstance.FIRED_STATE;
        CalendarAlarmTimes.clearRingEnd(context, instance.mId);
        if (!rang) {
            final long lateMillis = System.currentTimeMillis() - realAlarmTime(context, instance).getTimeInMillis();
            CalendarAlarmLog.record(context, instance, CalendarAlarmLog.MISSED,
                (int) Math.max(0, lateMillis / 60000L), null);
        }
        final String snoozeLogType = rang ? CalendarAlarmLog.AUTO_SNOOZED : null;

        if (instance.mSnoozeDuration != ALARM_SNOOZE_DURATION_DISABLED) {
            // If the "Silence after" or the "Repeat missed alarms" feature has been set to "Never"
            // in Settings or in the alarm editing panel, the alarm is snoozed instead of marked as missed.
            if (instance.mAutoSilenceDuration == TIMEOUT_NEVER
                || maxMissedAlarmRepeatCount == Integer.parseInt(DEFAULT_MISSED_ALARM_REPEAT_LIMIT)) {

                LogUtils.i("Alarm auto-silenced. Snoozing");
                setSnoozeState(context, instance, true, null, snoozeLogType);
                return;
            }

            instance.mMissedAlarmCurrentCount += 1;

            // Snooze the alarm until the missed alarm repeat limit is reached.
            if (instance.mMissedAlarmCurrentCount < maxMissedAlarmRepeatCount + 1) {
                LogUtils.i("Alarm auto-silenced. Snoozing (missedAlarmCurrentCount = " + instance.mMissedAlarmCurrentCount + ")");
                setSnoozeState(context, instance, true, null, snoozeLogType);
                return;
            }
        }

        LogUtils.i("Max count reached. Marking instance as MISSED: " + instance.mId);

        if (rang) {
            CalendarAlarmLog.record(context, instance,
                CalendarAlarmLog.NOT_ANSWERED, 0, null);
        }

        // Stop alarm if this instance is firing it
        AlarmService.stopAlarm(context, instance);

        // Check parent if it needs to reschedule, disable or delete itself
        if (instance.mAlarmId != null) {
            updateParentAlarm(context, instance);
        }


        // Update alarm state
        instance.mAlarmState = AlarmInstance.MISSED_STATE;
        instance.updateInstance(contentResolver);

        // Setup instance notification and scheduling timers
        AlarmNotifications.showMissedNotification(context, instance);
        scheduleInstanceStateChange(context, shiftedToRealTime(context, instance, instance.getMissedTimeToLive()),
            instance, AlarmInstance.DISMISSED_STATE);

        cancelPowerOffAlarm(context, instance);
        // Instance is not valid anymore, so find next alarm that will fire and notify system
        updateNextAlarm(context);
    }

    /**
     * The user tapped Dismiss in the "Upcoming alarm" notification: dismisses this alarm and every
     * other alarm of the same calendar event that has not rung yet (before, at the start and at
     * the end), so the whole event stays quiet.
     */
    public static void preDismissEvent(Context context, AlarmInstance instance) {
        final ContentResolver cr = context.getContentResolver();
        // Read the event first: dismissing deletes this alarm, and the event then forgets its id.
        final com.best.deskclock.provider.CalendarAlarmEvent event = instance.mAlarmId == null ? null
            : com.best.deskclock.provider.CalendarAlarmEvent.getEventForAlarm(cr, instance.mAlarmId);
        setPreDismissState(context, instance, true);
        if (event == null) {
            return;
        }
        for (long alarmId : event.getAlarmIds()) {
            if (alarmId < 0 || alarmId == instance.mAlarmId) {
                continue;
            }
            for (AlarmInstance other : AlarmInstance.getInstancesByAlarmId(cr, alarmId)) {
                if (other.mAlarmState < AlarmInstance.FIRED_STATE) {
                    setPreDismissState(context, other, false);
                }
            }
        }
    }

    /**
     * This will set the alarm instance to the PREDISMISSED_STATE and schedule an instance state
     * change to DISMISSED_STATE at the regularly scheduled firing time.
     *
     * @param context  application context
     * @param instance to set state to
     */
    public static void setPreDismissState(Context context, AlarmInstance instance, boolean showToast) {
        LogUtils.i("Setting pre-dismissed state to instance " + instance.mId);
        final boolean alreadyPreDismissed = instance.mAlarmState == AlarmInstance.PREDISMISSED_STATE;
        if (!alreadyPreDismissed) {
            CalendarAlarmLog.record(context, instance, CalendarAlarmLog.DISMISSED_EARLY, 0, null);
        }

        // Update alarm in database
        final ContentResolver contentResolver = context.getContentResolver();
        instance.mMissedAlarmCurrentCount = 0;
        instance.mAlarmState = AlarmInstance.PREDISMISSED_STATE;
        instance.updateInstance(contentResolver);

        // Setup instance notification and scheduling timers
        AlarmNotifications.clearNotification(context, instance);
        scheduleInstanceStateChange(context, realAlarmTime(context, instance), instance, AlarmInstance.DISMISSED_STATE);

        final Alarm alarm = Alarm.getAlarm(contentResolver, instance.mAlarmId);

        // Display the alarm dismissal warning in a toast
        if (alarm != null && showToast && !alreadyPreDismissed) {
            AppExecutors.getMainThread().post(() -> AlarmUtils.showDismissToast(context, alarm, instance));
        }

        // Already pre-dismissed instances are only being re-registered. Their parent was
        // rescheduled when the user originally dismissed them.
        if (instance.mAlarmId != null && !alreadyPreDismissed) {
            updateParentAlarm(context, instance);
        }

        // When the alarm is dismissed from the notification and all days of the week are selected,
        // correctly display the next occurrence in the alarm item.
        final SharedPreferences prefs = getDefaultSharedPreferences(context);
        if (alarm != null && !alreadyPreDismissed && !alarm.isRepeatDayStyleEnabled(prefs)) {
            alarm.enableRepeatDayStyleIfAllDaysSelected(prefs);
        }

        cancelPowerOffAlarm(context, instance);
        updateNextAlarm(context);
    }

    /**
     * This just sets the alarm instance to DISMISSED_STATE.
     */
    public static void setDismissState(Context context, AlarmInstance instance) {
        LogUtils.i("Setting dismissed state to instance " + instance.mId);
        instance.mMissedAlarmCurrentCount = 0;
        instance.mAlarmState = AlarmInstance.DISMISSED_STATE;
        final ContentResolver contentResolver = context.getContentResolver();
        instance.updateInstance(contentResolver);

        // Clean up styled repeat day if needed
        Alarm alarm = Alarm.getAlarm(contentResolver, instance.mAlarmId);
        final SharedPreferences prefs = getDefaultSharedPreferences(context);
        if (alarm != null && alarm.isRepeatDayStyleEnabled(prefs)) {
            alarm.removeRepeatDayStyle(prefs);
        }

        cancelPowerOffAlarm(context, instance);
    }

    /**
     * This will delete the alarm instance, update the application notifications, and schedule
     * any state changes that need to occur in the future.
     *
     * @param context  application context
     * @param instance to set state to
     */
    public static void deleteInstanceAndUpdateParent(Context context, AlarmInstance instance, boolean showToast) {
        deleteInstanceAndUpdateParent(context, instance, showToast, true);
    }

    /**
     * @param byUser {@code true} if the user stopped the alarm: a ringing or snoozed calendar
     *               alarm is then logged as dismissed
     */
    private static void deleteInstanceAndUpdateParent(Context context, AlarmInstance instance, boolean showToast,
                                                      boolean byUser) {
        if (byUser && (instance.mAlarmState == AlarmInstance.FIRED_STATE
            || instance.mAlarmState == AlarmInstance.SNOOZE_STATE)) {
            CalendarAlarmLog.record(context, instance, CalendarAlarmLog.DISMISSED, 0,
                CalendarAlarmLog.DISMISSED_BY_USER);
        }
        final boolean wasPreDismissed = instance.mAlarmState == AlarmInstance.PREDISMISSED_STATE;
        LogUtils.i("Deleting instance " + instance.mId
            + (wasPreDismissed ? " without updating parent alarm." : " and updating parent alarm."));

        // Stop alarm if this instance is firing it
        AlarmService.stopAlarm(context, instance);

        // Remove all other timers and notifications associated to it
        unregisterInstance(context, instance);

        final ContentResolver contentResolver = context.getContentResolver();
        Alarm alarm = Alarm.getAlarm(contentResolver, instance.mAlarmId);

        // Display the alarm dismissal warning in a toast
        if (alarm != null && showToast && !wasPreDismissed) {
            AppExecutors.getMainThread().post(() -> AlarmUtils.showDismissToast(context, alarm, instance));
        }

        // Pre-dismissed instances reschedule their parent when they enter PREDISMISSED_STATE.
        // When their original firing time arrives, only retire the skipped instance. Rescheduling
        // again can recreate the already skipped next occurrence as a normal active instance.
        if (instance.mAlarmId != null && !wasPreDismissed) {
            updateParentAlarm(context, instance);
        }

        // Delete instance as it is not needed anymore
        AlarmInstance.deleteInstance(contentResolver, instance.mId);
        CalendarAlarmTimes.forget(context, instance.mId);

        // Instance is not valid anymore, so find next alarm that will fire and notify system
        updateNextAlarm(context);
    }

    /**
     * The app was switched off (#109): every ringing, waiting and snoozed alarm stops now, as
     * dismissed, with "app switched off" in the alarm log. Timers are not affected. Reads the
     * database: call it off the main thread.
     *
     * @return how many alarms were stopped
     */
    public static int dismissAllForAppOff(Context context) {
        final ContentResolver cr = context.getContentResolver();
        final List<AlarmInstance> stop = new ArrayList<>(
            AlarmInstance.getInstancesByState(cr, AlarmInstance.FIRED_STATE));
        stop.addAll(AlarmInstance.getInstancesByState(cr, AlarmInstance.SNOOZE_STATE));
        return dismissForSwitchOff(context, stop, CalendarAlarmLog.DISMISSED_APP_OFF);
    }

    /**
     * A profile was switched off, also "Off until" (#109): its ringing, waiting and snoozed
     * alarms stop now, as dismissed, with "profile switched off" in the alarm log. Test alarms
     * and other profiles are not affected. Reads the database: call it off the main thread.
     *
     * @return how many alarms were stopped
     */
    public static int dismissAllForProfileOff(Context context, long profileId) {
        final ContentResolver cr = context.getContentResolver();
        final List<AlarmInstance> stop = new ArrayList<>();
        for (CalendarAlarmEvent event : CalendarAlarmEvent.getEventsForProfile(cr, profileId)) {
            for (long alarmId : event.getAlarmIds()) {
                if (alarmId < 0) {
                    continue;
                }
                for (AlarmInstance instance : AlarmInstance.getInstancesByAlarmId(cr, alarmId)) {
                    if (instance.mAlarmState == AlarmInstance.FIRED_STATE
                        || instance.mAlarmState == AlarmInstance.SNOOZE_STATE) {
                        stop.add(instance);
                    }
                }
            }
        }
        return dismissForSwitchOff(context, stop, CalendarAlarmLog.DISMISSED_PROFILE_OFF);
    }

    private static int dismissForSwitchOff(Context context, List<AlarmInstance> stop, String reason) {
        // The ringing one last: stopping it starts the next queued alarm, which by then is gone.
        final long ringing = AlarmService.getRingingInstanceId();
        stop.sort((a, b) -> Boolean.compare(a.mId == ringing, b.mId == ringing));
        for (AlarmInstance instance : stop) {
            CalendarAlarmLog.record(context, instance, CalendarAlarmLog.DISMISSED, 0, reason);
            deleteInstanceAndUpdateParent(context, instance, false, false);
        }
        if (!stop.isEmpty()) {
            LogUtils.i("Switched off (%s): stopped %d alarm(s)", reason, stop.size());
        }
        return stop.size();
    }

    /**
     * Stops the firing instance and permanently disables the parent repeating alarm without
     * scheduling a next occurrence. Non-recurring alarms fall back to
     * {@link #deleteInstanceAndUpdateParent}.
     *
     * @param context   application context
     * @param instance  firing or snoozed instance to retire
     * @param showToast whether to show a toast confirming the alarm was turned off
     */
    public static void deleteInstanceAndDisableParent(Context context, AlarmInstance instance,
                                                      boolean showToast) {
        final ContentResolver contentResolver = context.getContentResolver();
        Alarm alarm = Alarm.getAlarm(contentResolver, instance.mAlarmId);

        if (alarm == null || !alarm.isRecurring()) {
            deleteInstanceAndUpdateParent(context, instance, showToast);
            return;
        }

        LogUtils.i("Deleting instance " + instance.mId + " and disabling parent alarm " + alarm.id);

        alarm.enabled = false;
        alarm.updateAlarm(contentResolver);

        if (showToast) {
            AppExecutors.getMainThread().post(() -> AlarmUtils.showDisableToast(context, alarm, instance));
        }

        // Retire every scheduled occurrence; the parent stays disabled.
        deleteAllInstances(context, alarm.id);
    }

    /**
     * This will set the instance state to DISMISSED_STATE and remove its notifications and
     * alarm timers.
     *
     * @param context  application context
     * @param instance to unregister
     */
    public static void unregisterInstance(Context context, AlarmInstance instance) {
        LogUtils.i("Unregistering instance " + instance.mId);

        // Stop alarm if this instance is firing it
        AlarmService.stopAlarm(context, instance);

        AlarmNotifications.clearNotification(context, instance);
        cancelScheduledInstanceStateChange(context, instance);
        setDismissState(context, instance);
    }

    /**
     * This registers the AlarmInstance to the state manager. This will look at the instance
     * and choose the most appropriate state to put it in. This is primarily used by new
     * alarms, but it can also be called when the system time changes.
     * <p>
     * Most state changes are handled by the states themselves, but during major time changes we
     * have to correct the alarm instance state. This means we have to handle special cases as
     * describe below:
     *
     * <ul>
     *     <li>Make sure all dismissed alarms are never re-activated</li>
     *     <li>Make sure pre-dismissed alarms stay pre-dismissed</li>
     *     <li>Make sure firing alarms stayed fired unless they should be auto-silenced</li>
     *     <li>Missed instance that have parents should be re-enabled if we went back in time</li>
     *     <li>If alarm was SNOOZED, then show the notification but don't update time</li>
     *     <li>If low priority notification was hidden, then make sure it stays hidden</li>
     * </ul>
     * <p>
     * If none of these special case are found, then we just check the time and see what is the
     * proper state for the instance.
     *
     * @param context  application context
     * @param instance to register
     */
    public static void registerInstance(Context context, AlarmInstance instance, boolean updateNextAlarm) {
        LogUtils.i("Registering instance: " + instance.mId);
        final ContentResolver cr = context.getContentResolver();
        final Alarm alarm = Alarm.getAlarm(cr, instance.mAlarmId);
        final Calendar currentTime = getCurrentTime();
        final Calendar alarmTime = realAlarmTime(context, instance);
        final Calendar timeoutTime = timeoutOf(context, instance);
        final Calendar notificationTime = shiftedToRealTime(context, instance, instance.getNotificationTime(context));
        final Calendar missedTTL = shiftedToRealTime(context, instance, instance.getMissedTimeToLive());

        // Handle special use cases here
        if (instance.mAlarmState == AlarmInstance.DISMISSED_STATE) {
            // This should never happen, but add a quick check here
            LogUtils.e("Alarm Instance is dismissed, but never deleted");
            deleteInstanceAndUpdateParent(context, instance, false, false);
            return;
        } else if (instance.mAlarmState == AlarmInstance.FIRED_STATE) {
            // Keep alarm firing, unless it should be timed out
            boolean hasTimeout = timeoutTime != null && currentTime.after(timeoutTime);
            if (!hasTimeout) {
                setFiredState(context, instance);
                return;
            }
        } else if (instance.mAlarmState == AlarmInstance.MISSED_STATE) {
            if (currentTime.before(alarmTime)) {
                // A one-time alarm that deletes itself after use (every calendar alarm) is gone once
                // missed, but its instance keeps the alarm id: foreign keys are not enforced.
                if (instance.mAlarmId == null || alarm == null) {
                    LogUtils.i("Cannot restore missed instance for one-time alarm");
                    // This instance parent got deleted (i.e. deleteAfterUse), so we should not re-activate it.
                    deleteInstanceAndUpdateParent(context, instance, false, false);
                    return;
                }

                // Make sure we re-enable the parent alarm of the instance because it will get activated by the below code
                Objects.requireNonNull(alarm).enabled = true;
                alarm.updateAlarm(cr);

                // If the hours and minutes of the instance differ from those of the parent alarm, it is a Snooze.
                boolean wasSnoozed = alarmTime.get(Calendar.HOUR_OF_DAY) != alarm.hour
                    || alarmTime.get(Calendar.MINUTE) != alarm.minutes;

                if (wasSnoozed) {
                    // We explicitly restore the SNOOZE_STATE to the database.
                    instance.mAlarmState = AlarmInstance.SNOOZE_STATE;
                    instance.updateInstance(cr);
                    LogUtils.i("Restored missed snoozed alarm to SNOOZE_STATE");
                }
            }
        } else if (instance.mAlarmState == AlarmInstance.PREDISMISSED_STATE) {
            if (currentTime.before(alarmTime)) {
                setPreDismissState(context, instance, false);
            } else {
                deleteInstanceAndUpdateParent(context, instance, false, false);
            }
            return;
        }

        // Fix states that are time-sensitive
        if (currentTime.after(missedTTL)) {
            // Alarm is so old, just dismiss it
            if (instance.mAlarmState != AlarmInstance.MISSED_STATE) {
                CalendarAlarmLog.record(context, instance, CalendarAlarmLog.MISSED,
                    (int) Math.max(0, (currentTime.getTimeInMillis() - alarmTime.getTimeInMillis()) / 60000L), null);
            }
            deleteInstanceAndUpdateParent(context, instance, false, false);
        } else if (currentTime.after(alarmTime)) {
            // There is a chance that the TIME_SET occurred right when the alarm should go off, so
            // we need to add a check to see if we should fire the alarm instead of marking it missed.
            Calendar alarmBuffer = Calendar.getInstance();
            alarmBuffer.setTime(alarmTime.getTime());
            alarmBuffer.add(Calendar.SECOND, ALARM_FIRE_BUFFER);
            if (currentTime.before(alarmBuffer)) {
                setFiredState(context, instance);
            } else {
                setMissedState(context, instance);
            }
        } else if (instance.mAlarmState == AlarmInstance.SNOOZE_STATE) {
            // We only want to display snooze notification and not update the time,
            // so handle showing the notification directly
            AlarmNotifications.showSnoozeNotification(context, instance);
            scheduleInstanceStateChange(context, alarmTime, instance, AlarmInstance.FIRED_STATE);
        } else if (currentTime.after(notificationTime)) {
            setNotificationState(context, instance);
        } else {
            // Alarm is still active, so initialize as a silent alarm
            setSilentState(context, instance);
        }

        // The caller prefers to handle updateNextAlarm for optimization
        if (updateNextAlarm) {
            updateNextAlarm(context);
        }
    }

    /**
     * This will delete and unregister all instances associated with alarmId, without affect
     * the alarm itself. This should be used whenever modifying or deleting an alarm.
     *
     * @param context application context
     * @param alarmId to find instances to delete.
     */
    public static void deleteAllInstances(Context context, long alarmId) {
        LogUtils.i("Deleting all instances of alarm: " + alarmId);
        ContentResolver cr = context.getContentResolver();
        List<AlarmInstance> instances = AlarmInstance.getInstancesByAlarmId(cr, alarmId);
        for (AlarmInstance instance : instances) {
            unregisterInstance(context, instance);
            AlarmInstance.deleteInstance(context.getContentResolver(), instance.mId);
            CalendarAlarmTimes.forget(context, instance.mId);
        }
        updateNextAlarm(context);
    }

    /**
     * Sets the AlarmManager wake-ups of the instances that wait to ring again, and the next-alarm
     * indicator. Android deletes all of the app's alarms on "Force stop" (also by some phone
     * makers' battery managers) and when "Alarms & reminders" is turned off on Android 12/12L;
     * the instances stay in the database but nothing would wake them.
     *
     * <p>Only instances that are silent, showing their upcoming notification or snoozed, and whose
     * alarm time is still ahead, are touched: their next state change is set again exactly as
     * their state set it. Ringing, missed and overdue instances are left alone. Safe to repeat:
     * the PendingIntent's request code is the instance id, so setting it again replaces it.
     */
    public static void rescheduleWaitingInstances(Context context) {
        final Calendar now = getCurrentTime();
        int count = 0;
        for (AlarmInstance instance : AlarmInstance.getInstances(context.getContentResolver(), null)) {
            final Calendar alarmTime = realAlarmTime(context, instance);
            if (!now.before(alarmTime)) {
                continue;
            }
            switch (instance.mAlarmState) {
                case AlarmInstance.SILENT_STATE -> scheduleInstanceStateChange(context,
                    shiftedToRealTime(context, instance, instance.getNotificationTime(context)),
                    instance, AlarmInstance.NOTIFICATION_STATE);
                case AlarmInstance.NOTIFICATION_STATE, AlarmInstance.SNOOZE_STATE ->
                    scheduleInstanceStateChange(context, alarmTime, instance, AlarmInstance.FIRED_STATE);
                default -> {
                    continue;
                }
            }
            count++;
        }
        LogUtils.i("Set the wake-ups of %d waiting alarm instances again", count);
        markAlarmsKept(context);
        updateNextAlarm(context);
    }

    /** The action of the marker alarm of {@link #wereAlarmsLost}; the receiver ignores it. */
    private static final String ACTION_ALARMS_KEPT = "com.best.deskclock.action.ALARMS_KEPT";

    /** How far ahead the marker alarm lies: it never needs to ring. */
    private static final long ALARMS_KEPT_MARKER_MS = 365L * 24 * 60 * 60 * 1000;

    private static Intent alarmsKeptIntent(Context context) {
        return new Intent(context, ExactAlarmPermissionReceiver.class).setAction(ACTION_ALARMS_KEPT);
    }

    /**
     * Sets a marker alarm far in the future that doesn't wake the phone. "Force stop" (also by
     * battery managers) and a restart delete it together with all other alarms of the app, so
     * {@link #wereAlarmsLost} can tell whether the waiting alarms must be set again (#88).
     */
    static void markAlarmsKept(Context context) {
        try {
            final PendingIntent marker = PendingIntent.getBroadcast(context, 0, alarmsKeptIntent(context),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            context.getSystemService(AlarmManager.class)
                .set(AlarmManager.RTC, System.currentTimeMillis() + ALARMS_KEPT_MARKER_MS, marker);
        } catch (RuntimeException e) {
            LogUtils.e("Could not set the marker alarm", e);
        }
    }

    /**
     * @return {@code true} if Android may have deleted the app's alarms since they were last set
     * (force stop, restart, first start): the marker alarm of {@link #markAlarmsKept} is gone.
     * When unsure it says {@code true}, so the alarms are rather set once too often.
     */
    public static boolean wereAlarmsLost(Context context) {
        try {
            if (PendingIntent.getBroadcast(context, 0, alarmsKeptIntent(context),
                    PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE) == null) {
                return true;
            }
            // Some phone makers' battery savers may delete the alarms but keep the marker. The next
            // alarm then is missing from Android's alarm clock: Android's next one is later or none.
            final AlarmInstance next = getNextFiringAlarm(context);
            if (next == null) {
                return false;
            }
            final long ours = realAlarmTime(context, next).getTimeInMillis();
            if (ours <= System.currentTimeMillis()) {
                return false;
            }
            final AlarmClockInfo android = context.getSystemService(AlarmManager.class).getNextAlarmClock();
            return android == null || android.getTriggerTime() > ours + 1000;
        } catch (RuntimeException e) {
            return true;
        }
    }

    /**
     * Fix and update all alarm instance when a time change event occurs.
     *
     * @param context application context
     */
    public static void fixAlarmInstances(Context context) {
        LogUtils.i("Fixing alarm instances");
        // Register all instances after major time changes or when phone restarts
        final ContentResolver contentResolver = context.getContentResolver();
        final Calendar currentTime = getCurrentTime();

        // Sort the instances in reverse chronological order so that later instances are fixed or deleted
        // before re-scheduling prior instances (which may re-create or update the later instances).
        final List<AlarmInstance> instances = AlarmInstance.getInstances(contentResolver, null);
        Collections.sort(instances, (lhs, rhs) -> rhs.getAlarmTime().compareTo(lhs.getAlarmTime()));

        for (AlarmInstance instance : instances) {
            final Alarm alarm = Alarm.getAlarm(contentResolver, instance.mAlarmId);
            if (alarm == null) {
                unregisterInstance(context, instance);
                AlarmInstance.deleteInstance(contentResolver, instance.mId);
                CalendarAlarmTimes.forget(context, instance.mId);
                LogUtils.e("Found instance without matching alarm; deleting instance %s", instance);
                continue;
            }
            final Calendar priorAlarmTime = alarm.getPreviousAlarmTime(instance.getAlarmTime());
            final Calendar missedTTLTime = shiftedToRealTime(context, instance, instance.getMissedTimeToLive());
            if (currentTime.before(priorAlarmTime) || currentTime.after(missedTTLTime)) {
                final Calendar oldAlarmTime = instance.getAlarmTime();
                final Calendar newAlarmTime = alarm.getNextAlarmTime(currentTime);
                final CharSequence oldTime = DateFormat.format("MM/dd/yyyy hh:mm a", oldAlarmTime);
                final CharSequence newTime = DateFormat.format("MM/dd/yyyy hh:mm a", newAlarmTime);
                LogUtils.i("A time change has caused an existing alarm scheduled to fire at %s to" +
                    " be replaced by a new alarm scheduled to fire at %s", oldTime, newTime);

                // The time change is so dramatic the AlarmInstance doesn't make any sense;
                // remove it and schedule the new appropriate instance.
                deleteInstanceAndUpdateParent(context, instance, false, false);
            } else {
                registerInstance(context, instance, false);
            }
        }

        updateNextAlarm(context);
    }

    /**
     * Utility method to set alarm instance state via constants.
     *
     * @param context  application context
     * @param instance to change state on
     * @param state    to change to
     */
    private static void setAlarmState(Context context, AlarmInstance instance, int state) {
        if (instance == null) {
            LogUtils.e("Null alarm instance while setting state to %d", state);
            return;
        }
        switch (state) {
            case AlarmInstance.SILENT_STATE -> setSilentState(context, instance);
            case AlarmInstance.NOTIFICATION_STATE -> setNotificationState(context, instance);
            case AlarmInstance.FIRED_STATE -> setFiredState(context, instance);
            case AlarmInstance.SNOOZE_STATE -> setSnoozeState(context, instance, true);
            case AlarmInstance.MISSED_STATE -> setMissedState(context, instance);
            case AlarmInstance.PREDISMISSED_STATE -> preDismissEvent(context, instance);
            case AlarmInstance.DISMISSED_STATE -> deleteInstanceAndUpdateParent(context, instance, true);
            default -> LogUtils.e("Trying to change to unknown alarm state: " + state);
        }
    }

    public static void handleIntent(Context context, Intent intent) {
        final String action = intent.getAction();
        LogUtils.v("AlarmStateManager received intent " + intent);
        if (CHANGE_STATE_ACTION.equals(action)) {
            Uri uri = intent.getData();
            AlarmInstance instance = AlarmInstance.getInstance(context.getContentResolver(), AlarmInstance.getId(uri));
            if (instance == null) {
                LogUtils.e("Can not change state for unknown instance: " + uri);
                return;
            }

            int globalId = SettingsDAO.getGlobalIntentId(getDefaultSharedPreferences(context));
            int intentId = intent.getIntExtra(ALARM_GLOBAL_ID_EXTRA, -1);
            int alarmState = intent.getIntExtra(ALARM_STATE_EXTRA, -1);
            if (intentId != globalId) {
                LogUtils.i("IntentId: " + intentId + " GlobalId: " + globalId + " AlarmState: " + alarmState);
                // Allows to dismiss/disable/snooze requests to go through
                if (!intent.hasCategory(ALARM_DISMISS_TAG)
                    && !intent.hasCategory(ALARM_DISABLE_TAG)
                    && !intent.hasCategory(ALARM_SNOOZE_TAG)) {
                    LogUtils.i("Ignoring old Intent");
                    return;
                }
            }

            if (intent.getBooleanExtra(FROM_NOTIFICATION_EXTRA, false)) {
                if (intent.hasCategory(ALARM_DISABLE_TAG)) {
                    Events.sendAlarmEvent(R.string.action_disable, R.string.label_notification);
                } else if (intent.hasCategory(ALARM_DISMISS_TAG)) {
                    Events.sendAlarmEvent(R.string.action_dismiss, R.string.label_notification);
                } else if (intent.hasCategory(ALARM_SNOOZE_TAG)) {
                    Events.sendAlarmEvent(R.string.action_snooze, R.string.label_notification);
                }
            }

            final String source = intent.hasExtra(SOURCE_EXTRA)
                ? intent.getStringExtra(SOURCE_EXTRA)
                : intent.getBooleanExtra(FROM_NOTIFICATION_EXTRA, false)
                ? CalendarAlarmLog.SOURCE_NOTIFICATION
                : intent.hasCategory(ALARM_DISMISS_TAG) || intent.hasCategory(ALARM_DISABLE_TAG)
                || intent.hasCategory(ALARM_SNOOZE_TAG)
                ? CalendarAlarmLog.SOURCE_OTHER
                : null;
            CalendarAlarmLog.withSource(source, () -> changeState(context, intent, instance, alarmState));
        } else if (ACTION_DISMISS_MISSED_ALARM.equals(action)) {
            int notificationId = intent.getIntExtra(AlarmNotifications.EXTRA_NOTIFICATION_ID, -1);
            long instanceId = intent.getLongExtra(AlarmNotifications.EXTRA_MISSED_ALARM_INSTANCE_ID, -1);

            // Update the missed alarm notifications group
            AlarmNotifications.updateMissedAlarmGroupNotification(context, notificationId, null);

            // Clean instance
            if (instanceId != -1) {
                AlarmInstance instance = AlarmInstance.getInstance(context.getContentResolver(), instanceId);
                if (instance != null) {
                    deleteInstanceAndUpdateParent(context, instance, false, false);
                }
            }
        }
    }

    /** The state change of a {@link #CHANGE_STATE_ACTION} intent. */
    private static void changeState(Context context, Intent intent, AlarmInstance instance, int alarmState) {
        if (intent.hasCategory(ALARM_DISABLE_TAG)) {
            deleteInstanceAndDisableParent(context, instance, true);
        } else if (alarmState == AlarmInstance.SNOOZE_STATE && intent.hasExtra(SNOOZE_MINUTES_EXTRA)) {
            // One of the snooze lengths of a calendar alarm.
            setSnoozeState(context, instance, true, intent.getIntExtra(SNOOZE_MINUTES_EXTRA, 0));
        } else if (alarmState >= 0) {
            setAlarmState(context, instance, alarmState);
        } else {
            registerInstance(context, instance, true);
        }
    }

    /**
     * Creates an intent that can be used to set an AlarmManager alarm to set the next alarm
     * indicators.
     */
    public static Intent createIndicatorIntent(Context context) {
        return new Intent(context, AlarmStateManager.class).setAction(INDICATOR_ACTION);
    }

    /**
     * Attempts to set a power-off alarm on supported devices.
     * <p>
     * On certain models (e.g., ZTE Libero 5G II), this action is blocked by the system.
     * This method performs a compatibility check before sending the broadcast.</p>
     */
    private static void setPowerOffAlarm(Context context, AlarmInstance instance) {
        try {
            LogUtils.i("Set next Power-off alarm : instance id " + instance.mId);
            Intent intent = new Intent(ACTION_SET_POWEROFF_ALARM);
            intent.addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
            intent.setPackage(POWER_OFF_ALARM_PACKAGE);
            intent.putExtra(TIME, instance.getAlarmTime().getTimeInMillis());
            context.sendBroadcast(intent);
        } catch (Exception ignored) {
            // Power-off alarm feature is unsupported or blocked.
        }
    }

    /**
     * Attempts to cancel a previously set power-off alarm on supported devices.
     * <p>
     * Some manufacturers (e.g., ZTE Libero 5G II) do not support this broadcast,
     * in which case the method safely aborts and logs a warning.
     */
    private static void cancelPowerOffAlarm(Context context, AlarmInstance instance) {
        try {
            LogUtils.i("Cancel Power-off alarm : instance id " + instance.mId);
            Intent intent = new Intent(ACTION_CANCEL_POWEROFF_ALARM);
            intent.addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
            intent.putExtra(TIME, instance.getAlarmTime().getTimeInMillis());
            intent.setPackage(POWER_OFF_ALARM_PACKAGE);
            context.sendBroadcast(intent);
        } catch (Exception ignored) {
            // Power-off alarm feature is unsupported or blocked.
        }
    }

    @SuppressLint({"WakelockTimeout", "Wakelock"})
    @Override
    public void onReceive(final Context context, final Intent intent) {
        if (INDICATOR_ACTION.equals(intent.getAction())) {
            return;
        }

        final PendingResult result = goAsync();
        final PowerManager.WakeLock wl = AlarmAlertWakeLock.createPartialWakeLock(context);
        // A time limit as a safety net, so the phone can never be kept awake for good.
        wl.acquire(HANDLE_INTENT_WAKE_LOCK_TIMEOUT_MS);
        AppExecutors.getDiskIO().execute(() -> {
            try {
                handleIntent(context, intent);
            } finally {
                result.finish();
                if (wl.isHeld()) {
                    wl.release();
                }
            }
        });
    }

    /**
     * Abstracts away how state changes are scheduled. The {@link AlarmManagerStateChangeScheduler}
     * implementation schedules callbacks within the system AlarmManager. Alternate
     * implementations, such as test case mocks can subvert this behavior.
     */
    interface StateChangeScheduler {
        void scheduleInstanceStateChange(Context context, Calendar time, AlarmInstance instance, int newState);

        void cancelScheduledInstanceStateChange(Context context, AlarmInstance instance);
    }

    /**
     * Schedules state change callbacks within the AlarmManager.
     */
    private static class AlarmManagerStateChangeScheduler implements StateChangeScheduler {
        @Override
        public void scheduleInstanceStateChange(Context context, Calendar time, AlarmInstance instance, int newState) {
            final long timeInMillis = time.getTimeInMillis();
            LogUtils.i("Scheduling state change %d to instance %d at %s (%d)", newState,
                instance.mId, AlarmUtils.getFormattedTime(context, time), timeInMillis);
            final Intent stateChangeIntent = createStateChangeIntent(context, ALARM_MANAGER_TAG, instance, newState);
            // Treat alarm state change as high priority, use foreground broadcasts
            stateChangeIntent.addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
            // The moment it rings starts AlarmService as a foreground service: with battery
            // optimization on, Android refused a plain service start from an alarm ("Background
            // start not allowed") and the alarm was lost. AlarmService goes into the foreground
            // at once for a ringing alarm (enterForegroundWhileDeciding).
            final int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
            final PendingIntent pendingIntent = newState == AlarmInstance.FIRED_STATE
                ? PendingIntent.getForegroundService(context, instance.hashCode(), stateChangeIntent, flags)
                : PendingIntent.getService(context, instance.hashCode(), stateChangeIntent, flags);

            final AlarmManager am = context.getApplicationContext().getSystemService(AlarmManager.class);
            // One planned state change per instance, as before: the other kind of start goes.
            final PendingIntent other = newState == AlarmInstance.FIRED_STATE
                ? PendingIntent.getService(context, instance.hashCode(), stateChangeIntent,
                    PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE)
                : PendingIntent.getForegroundService(context, instance.hashCode(), stateChangeIntent,
                    PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
            if (other != null) {
                am.cancel(other);
                other.cancel();
            }
            // Ensure the alarm fires even if the device is dozing. On Android 12/12L without
            // "Alarms & reminders" an exact alarm would throw: set it inexactly instead of losing it.
            if (PermissionUtils.canScheduleExactAlarms(context)) {
                if (newState == AlarmInstance.FIRED_STATE && setAlarmClock(context, am, instance, timeInMillis, pendingIntent)) {
                    return;
                }
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, timeInMillis, pendingIntent);
            } else {
                LogUtils.w("No exact alarm access: instance %d is set inexactly", instance.mId);
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, timeInMillis, pendingIntent);
            }
        }

        /**
         * Plans the moment the alarm rings as an alarm clock. Only then may AlarmService go into
         * the foreground at that moment on Android 12+ whether or not the phone dozes: an
         * exact "allow while idle" alarm grants that only in Doze, and the alarm was lost
         * (the service crashed) when it rang with the phone awake.
         *
         * @return {@code false} if Android refused it; the caller sets an exact alarm then
         */
        private static boolean setAlarmClock(Context context, AlarmManager am, AlarmInstance instance,
                                             long timeInMillis, PendingIntent operation) {
            try {
                final PendingIntent show = PendingIntent.getActivity(context, instance.hashCode(),
                    AlarmNotifications.createViewAlarmIntent(context, instance),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                am.setAlarmClock(new AlarmClockInfo(timeInMillis, show), operation);
                return true;
            } catch (RuntimeException e) {
                LogUtils.w("Could not set instance %d as an alarm clock: %s", instance.mId, e);
                return false;
            }
        }

        @Override
        public void cancelScheduledInstanceStateChange(Context context, AlarmInstance instance) {
            LogUtils.v("Canceling instance " + instance.mId + " timers");

            // Create the PendingIntents that match any one set for this instance: a plain service
            // start, or a foreground service start for the moment it rings.
            final Intent intent = createStateChangeIntent(context, ALARM_MANAGER_TAG, instance, null);
            final int flags = PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE;
            final AlarmManager am = context.getApplicationContext().getSystemService(AlarmManager.class);
            for (PendingIntent pendingIntent : new PendingIntent[]{
                PendingIntent.getService(context, instance.hashCode(), intent, flags),
                PendingIntent.getForegroundService(context, instance.hashCode(), intent, flags)}) {
                if (pendingIntent != null) {
                    am.cancel(pendingIntent);
                    pendingIntent.cancel();
                }
            }
        }
    }
}
