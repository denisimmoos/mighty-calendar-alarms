// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.utils;

import static android.Manifest.permission.POST_NOTIFICATIONS;

import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.os.Build;
import android.content.pm.PackageManager;
import android.os.PowerManager;

import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentActivity;

public class PermissionUtils {

    private static final String PERMISSION_POWER_OFF_ALARM = "org.codeaurora.permission.POWER_OFF_ALARM";

    /**
     * @return {@code true} when Ignore Battery Optimizations permission is granted;
     * {@code false} otherwise.
     */
    public static boolean isIgnoringBatteryOptimizations(Context context) {
        final PowerManager powerManager = context.getApplicationContext().getSystemService(PowerManager.class);
        return powerManager.isIgnoringBatteryOptimizations(context.getPackageName());
    }

    /**
     * @return {@code true} when Notifications permission is granted; {@code false} otherwise.
     */
    public static boolean areNotificationsEnabled(Context context) {
        return isNotificationPermissionGranted(context) && isRingingChannelOn(context);
    }

    /** @return {@code true} when the app may post notifications at all. */
    public static boolean isNotificationPermissionGranted(Context context) {
        if (SdkUtils.isAtLeastAndroid13()
            && ContextCompat.checkSelfPermission(context, POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled();
    }

    /**
     * @return {@code false} when the user turned off the notification category of ringing alarms
     * and timers in Android's settings: then their full-screen intent never opens the ringing
     * screen either, so the app treats it like notifications that are off.
     */
    public static boolean isRingingChannelOn(Context context) {
        final NotificationManager nm = context.getSystemService(NotificationManager.class);
        final NotificationChannel channel = nm == null ? null
            : nm.getNotificationChannel(NotificationUtils.FIRING_NOTIFICATION_CHANNEL_ID);
        return channel == null || channel.getImportance() != NotificationManager.IMPORTANCE_NONE;
    }

    /**
     * @return {@code true} when Full Screen Notifications permission is granted for Android 14+;
     * {@code false} otherwise.
     */
    public static boolean areFullScreenNotificationsEnabled(Context context) {
        if (SdkUtils.isAtLeastAndroid14()) {
            final NotificationManager notificationManager = context.getApplicationContext().getSystemService(NotificationManager.class);
            return notificationManager.canUseFullScreenIntent();
        }

        return false;
    }

    /**
     * @return {@code true} on Android 12 and 12L, where the user can turn off "Alarms & reminders"
     * (SCHEDULE_EXACT_ALARM). From Android 13 on, USE_EXACT_ALARM is granted and can't be revoked.
     */
    public static boolean isExactAlarmPermissionRevocable() {
        return SdkUtils.isAndroid12Only();
    }

    /**
     * @return {@code true} when the app may set exact alarms: always before Android 12, otherwise
     * with "Alarms & reminders" allowed or the app exempt from battery optimization.
     */
    public static boolean canScheduleExactAlarms(Context context) {
        // A plain SDK_INT check, so lint sees that canScheduleExactAlarms() runs on Android 12+ only.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return true;
        }
        final AlarmManager am = context.getApplicationContext().getSystemService(AlarmManager.class);
        return am != null && am.canScheduleExactAlarms();
    }

    /**
     * Wakes the phone at {@code time} (RTC), also in Doze: exactly when the app may, otherwise as
     * close as Android allows. For work that must happen on time but is no alarm itself.
     */
    public static void setWakeUp(Context context, AlarmManager am, long time, PendingIntent operation) {
        setWakeUp(context, am, AlarmManager.RTC_WAKEUP, time, operation);
    }

    /**
     * Like {@link #setWakeUp(Context, AlarmManager, long, PendingIntent)}, with the alarm
     * {@code type} of {@code time} (for example {@link AlarmManager#ELAPSED_REALTIME_WAKEUP}).
     */
    public static void setWakeUp(Context context, AlarmManager am, int type, long time, PendingIntent operation) {
        if (canScheduleExactAlarms(context)) {
            try {
                am.setExactAndAllowWhileIdle(type, time, operation);
                return;
            } catch (SecurityException e) {
                // Revoked right now: inexact below.
            }
        }
        am.setAndAllowWhileIdle(type, time, operation);
    }

    /**
     * @return {@code true} when essential permissions are not granted; {@code false} otherwise.
     */
    public static boolean areEssentialPermissionsNotGranted(Context context) {
        return !isIgnoringBatteryOptimizations(context)
            || !areNotificationsEnabled(context)
            || SdkUtils.isAtLeastAndroid14() && !areFullScreenNotificationsEnabled(context)
            || isExactAlarmPermissionRevocable() && !canScheduleExactAlarms(context);
    }

    /**
     * Grant or revoke Power-off alarm permission (available only on specific devices).
     */
    public static void grantPowerOffAlarmPermission(FragmentActivity activity) {
        int powerOffAlarmCode = 1001;

        if (activity.checkSelfPermission(PERMISSION_POWER_OFF_ALARM) != PackageManager.PERMISSION_GRANTED) {
            activity.requestPermissions(new String[]{PERMISSION_POWER_OFF_ALARM}, powerOffAlarmCode);
        }
    }

}
