/*
 * Copyright (C) 2007 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.alarms;

import static android.content.Intent.ACTION_APPLICATION_LOCALE_CHANGED;
import static android.content.Intent.ACTION_LOCALE_CHANGED;
import static android.content.Intent.ACTION_TIME_CHANGED;
import static com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences;

import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.PowerManager.WakeLock;

import androidx.core.content.ContextCompat;

import com.best.deskclock.base.AlarmAlertWakeLock;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.base.KeepAliveService;
import com.best.deskclock.controller.Controller;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.mighty.calendar.CalendarAlarmLog;
import com.best.deskclock.mighty.calendar.CalendarAlarmSync;
import com.best.deskclock.mighty.calendar.CalendarAlarmTimes;
import com.best.deskclock.mighty.calendar.CalendarAlarmWorker;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.NotificationUtils;

import java.util.List;


public class AlarmInitReceiver extends BroadcastReceiver {

    /** Longest the phone stays awake for one broadcast, also if a calendar check hangs. */
    static final long RECEIVER_WAKE_LOCK_TIMEOUT_MS = 10 * 60 * 1000L;

    /**
     * When running on N devices, we're interested in the boot completed event that is sent while
     * the user is still locked, so that we can schedule alarms.
     */
    private static final String ACTION_BOOT_COMPLETED = Intent.ACTION_LOCKED_BOOT_COMPLETED;

    /** The actions declared in the manifest; an explicit broadcast can carry any other (#128). */
    // Android 12 and older just never send the locale action of Android 13.
    @SuppressLint("InlinedApi")
    private static final List<String> ACTIONS = List.of(Intent.ACTION_LOCKED_BOOT_COMPLETED,
        Intent.ACTION_BOOT_COMPLETED, ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
        ACTION_LOCALE_CHANGED, ACTION_APPLICATION_LOCALE_CHANGED);

    /**
     * This receiver handles a variety of actions:
     *
     * <ul>
     *     <li>Update timers and stopwatch data on ACTION_BOOT_COMPLETED, TIME_SET and TIMEZONE_CHANGED</li>
     *     <li>Starts the {@link KeepAliveService} if enabled in the settings on ACTION_BOOT_COMPLETED</li>
     *     <li>Rebuild notifications on ACTION_BOOT_COMPLETED, LOCALE_CHANGED and APPLICATION_LOCALE_CHANGED</li>
     *     <li>Fix alarm states on ACTION_BOOT_COMPLETED, TIME_SET, TIMEZONE_CHANGED, LOCALE_CHANGED and APPLICATION_LOCALE_CHANGED</li>
     * </ul>
     */

    @SuppressLint("Wakelock")
    @Override
    public void onReceive(final Context context, Intent intent) {
        final String action = intent.getAction();
        LogUtils.i("AlarmInitReceiver " + action);
        if (action == null || !ACTIONS.contains(action)) {
            return;
        }

        SharedPreferences prefs = getDefaultSharedPreferences(context);

        final PendingResult result = goAsync();
        final WakeLock wl = AlarmAlertWakeLock.createPartialWakeLock(context);
        // A limit, so a check that hangs can never keep the phone awake.
        wl.acquire(RECEIVER_WAKE_LOCK_TIMEOUT_MS);

        // Updates stopwatch and timer data after a device reboot so they are as accurate as
        // possible.
        // Starts the KeepAliveService if enabled in the settings.
        if (ACTION_BOOT_COMPLETED.equals(action)) {
            // Ensure that KeepAliveService is the first to be called after a restart
            if (SettingsDAO.isForegroundServiceEnabled(prefs)) {
                ContextCompat.startForegroundService(context, new Intent(context, KeepAliveService.class));
            }

            DataModel.getDataModel().updateAfterReboot();
        } else if (Intent.ACTION_BOOT_COMPLETED.equals(action)) {
            // Android 15+ also sends it when the app runs again after "Force stop", which
            // deleted a running timer's expiry alarm (#97). After a restart the locked boot
            // broadcast already set it, so this sets the same alarm once more.
            DataModel.getDataModel().rearmTimersIfLost();
        } else if (ACTION_TIME_CHANGED.equals(action)) {
            // Stopwatch and timer data need to be updated on time change so the reboot
            // functionality works as expected.
            DataModel.getDataModel().updateAfterTimeSet();
        }

        // Update shortcuts so they exist for the user.
        if (ACTION_BOOT_COMPLETED.equals(action)
            || ACTION_LOCALE_CHANGED.equals(action)
            || ACTION_APPLICATION_LOCALE_CHANGED.equals(action)) {
            Controller.getController().updateShortcuts();
            DataModel.getDataModel().updateAllNotifications();

            NotificationUtils.updateNotificationChannels(context);
            if (!ACTION_BOOT_COMPLETED.equals(action)) {
                // In the new language. After a restart it is refreshed below.
                com.best.deskclock.widgets.QuietTimeAppWidgetProvider.refresh(context);
            }
        }

        AppExecutors.getDiskIO().execute(() -> {
            try {
                // Wake-ups set before are old from now on, and all are set again right below.
                // Both in one task: while it waits its turn, an alarm that fires still counts
                // instead of being dropped as an old one (#128).
                SettingsDAO.updateGlobalIntentId(prefs);

                // An alarm instance keeps its time as clock time. After a change of time zone
                // (also while the phone was off), calendar alarms go back to their real moment
                // first: otherwise one can look past and count as missed, or ring hours late.
                if (Intent.ACTION_TIMEZONE_CHANGED.equals(action)
                    || ACTION_BOOT_COMPLETED.equals(action) || Intent.ACTION_BOOT_COMPLETED.equals(action)) {
                    CalendarAlarmTimes.restoreAfterZoneChange(context);
                }

                // Update all the alarm instances
                AlarmStateManager.fixAlarmInstances(context);

                // Calendar alarms follow the event's real start time. After a restart or a change
                // of time or time zone, check the calendar right away instead of waiting.
                // The calendar can only be read once the phone is unlocked after a restart. On
                // Android 7 and newer the locked boot broadcast comes before that, and the normal
                // BOOT_COMPLETED follows right after the first unlock: check then.
                if ((ACTION_BOOT_COMPLETED.equals(action) || Intent.ACTION_BOOT_COMPLETED.equals(action)
                    || ACTION_TIME_CHANGED.equals(action)
                    || Intent.ACTION_TIMEZONE_CHANGED.equals(action))
                    && com.best.deskclock.utils.DeviceUtils.isUserUnlocked(context)) {
                    final boolean timeChange = ACTION_TIME_CHANGED.equals(action)
                        || Intent.ACTION_TIMEZONE_CHANGED.equals(action);
                    CalendarAlarmSync.syncAll(context, timeChange
                        ? CalendarAlarmLog.TRIGGER_TIME_CHANGE
                        : CalendarAlarmLog.TRIGGER_BOOT);
                    CalendarAlarmWorker.ensureScheduled(context);
                    // The agenda's time of day is local time: plan it again.
                    com.best.deskclock.mighty.calendar.MorningAgenda.schedule(context);
                    com.best.deskclock.mighty.calendar.WidgetStats.schedule(context);
                    // Its planned refresh at the end of a mute or off is gone after a restart.
                    com.best.deskclock.widgets.QuietTimeAppWidgetProvider.refresh(context);
                }
            } finally {
                result.finish();
                if (wl.isHeld()) {
                    wl.release();
                }
                LogUtils.v("AlarmInitReceiver finished");
            }
        });
    }
}
