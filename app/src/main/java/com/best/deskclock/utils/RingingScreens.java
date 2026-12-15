// SPDX-License-Identifier: GPL-3.0-only
package com.best.deskclock.utils;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.provider.Settings;

import androidx.annotation.VisibleForTesting;

import com.best.deskclock.alarms.AlarmActivity;
import com.best.deskclock.alarms.AlarmService;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.timer.ExpiredTimersActivity;

/**
 * Opens the ringing screen of an alarm or a timer without its notification (#102).
 *
 * <p>Android opens these screens only through the full-screen intent of the ringing
 * notification. Without notification permission that intent never fires: the alarm or timer
 * rings with no screen and no Stop. While the app is in front, or with "Display over other apps"
 * (which lets an app start an activity from the background), the screen is opened directly.
 */
public final class RingingScreens {

    /** The ringing alarm whose screen the app opened when it was shown, or -1. */
    private static long sOpenedAlarmId = -1;
    /** Whether the app opened the timer screen for the timers that are expired now. */
    private static boolean sOpenedTimers;
    /** Whether a screen of the app is shown; set on the main thread, read by the services. */
    private static volatile boolean sAppShown;

    private RingingScreens() {
    }

    /** Called when an alarm starts ringing. */
    public static void onAlarmRinging(Context context, AlarmInstance instance) {
        if (mayOpenDirectly(context)) {
            sOpenedAlarmId = instance.mId;
            open(context, alarmScreen(context, instance.mId));
        }
    }

    /** Called when a timer expires. */
    public static void onTimerExpired(Context context) {
        if (mayOpenDirectly(context)) {
            sOpenedTimers = true;
            open(context, timerScreen(context));
        } else {
            // A newly expired timer: the next time the app comes to the front shows its screen.
            sOpenedTimers = false;
        }
    }

    /**
     * Called when no screen of the app is shown any more (Home, Back, screen off). The next time
     * the app comes to the front, the ringing screen opens again: otherwise an alarm or timer left
     * with Home would ring on with no Stop anywhere.
     */
    public static void onAppHidden() {
        sAppShown = false;
        sOpenedAlarmId = -1;
        sOpenedTimers = false;
    }

    /** Called when a screen of the app is shown. */
    public static void onAppShown() {
        sAppShown = true;
    }

    /**
     * Opens the ringing screen when the app is shown while an alarm rings or a timer is expired.
     * Once each time the app comes to the front: Back from that screen then leads into the app
     * instead of straight back to the ringing screen.
     */
    public static void openWhileRinging(Activity activity) {
        final long alarmId = AlarmService.getRingingInstanceId();
        if (alarmId == -1) {
            sOpenedAlarmId = -1;
        } else if (alarmId != sOpenedAlarmId) {
            sOpenedAlarmId = alarmId;
            open(activity, alarmScreen(activity, alarmId));
            return;
        }

        if (DataModel.getDataModel().getExpiredTimers().isEmpty()) {
            sOpenedTimers = false;
        } else if (!sOpenedTimers) {
            sOpenedTimers = true;
            open(activity, timerScreen(activity));
        }
    }

    /**
     * @return {@code true} when the full-screen intent can't open the ringing screen (notifications
     * are off) but the app may start it itself: it is in front (#106), or it may start activities
     * from the background ("Display over other apps").
     */
    private static boolean mayOpenDirectly(Context context) {
        return !PermissionUtils.areNotificationsEnabled(context)
            && (sAppShown || Settings.canDrawOverlays(context));
    }

    /** The intent of the alarm screen, also the full-screen intent of the ringing notification. */
    public static Intent alarmScreen(Context context, long instanceId) {
        // The action keeps it different from the content intent of the notification.
        return AlarmInstance.createIntent(context, AlarmActivity.class, instanceId)
            .setAction("fullscreen_activity")
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_USER_ACTION);
    }

    /** The intent of the timer screen, also the full-screen intent of the timer notification. */
    public static Intent timerScreen(Context context) {
        return new Intent(context, ExpiredTimersActivity.class)
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_USER_ACTION);
    }

    private static void open(Context context, Intent intent) {
        try {
            context.startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException e) {
            // Refused by Android: the alarm or timer still rings, as before.
            LogUtils.e("Ringing screen could not be opened", e);
        }
    }

    @VisibleForTesting
    public static void resetForTest() {
        sAppShown = false;
        sOpenedAlarmId = -1;
        sOpenedTimers = false;
    }
}
