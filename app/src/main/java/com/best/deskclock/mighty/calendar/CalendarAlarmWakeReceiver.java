// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.utils.LogUtils;

import java.util.concurrent.TimeUnit;

/**
 * Checks the calendar about once an hour, also while the phone is idle (Doze), where the regular
 * background checks may be put off for hours. This way an event added shortly before it starts
 * still gets its alarm.
 */
public final class CalendarAlarmWakeReceiver extends BroadcastReceiver {

    private static final long INTERVAL_MS = TimeUnit.HOURS.toMillis(1);

    /** When the next hourly check is planned, in milliseconds since the epoch. Kept on this phone only. */
    static final String KEY_NEXT_CHECK = "key_calendar_alarm_next_hourly_check";

    @Override
    public void onReceive(Context context, Intent intent) {
        final Context appContext = context.getApplicationContext();
        final PendingResult result = goAsync();
        CalendarAlarmSync.EXECUTOR.execute(() -> {
            try {
                // Fetch changes others made in shared calendars at least once an hour; when they
                // arrive, the calendar change check picks them up.
                DeviceCalendars.requestSyncForProfiles(appContext);
                CalendarAlarmSync.syncAll(appContext);
                // With all profiles switched off there is nothing to check until one is on again.
                if (CalendarAlarmWorker.hasEnabledProfile(appContext)) {
                    scheduleNext(appContext);
                } else {
                    cancel(appContext);
                }
            } finally {
                result.finish();
            }
        });
    }

    /**
     * Makes sure the hourly check is planned. One that is already planned within the next hour is
     * kept: the app starts often (for every background check, widget update or alarm), and planning
     * it again each time would keep pushing it back, so it might hardly ever run.
     */
    static void schedule(Context context) {
        final long now = System.currentTimeMillis();
        final long next = DeskClockApplication.getDefaultSharedPreferences(context).getLong(KEY_NEXT_CHECK, 0);
        if (isPlanned(next, now) && findPendingIntent(context) != null) {
            return;
        }
        scheduleNext(context);
    }

    /**
     * @return {@code true} if a check planned for {@code next} is still to come, at most an hour away.
     */
    static boolean isPlanned(long next, long now) {
        return next > now && next <= now + INTERVAL_MS;
    }

    /**
     * Plans the next hourly check an hour from now, replacing one already planned.
     */
    private static void scheduleNext(Context context) {
        try {
            final long next = System.currentTimeMillis() + INTERVAL_MS;
            final AlarmManager am = context.getSystemService(AlarmManager.class);
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, createPendingIntent(context));
            DeskClockApplication.getDefaultSharedPreferences(context).edit().putLong(KEY_NEXT_CHECK, next).apply();
        } catch (Exception e) {
            LogUtils.e("CalendarAlarmWakeReceiver: could not schedule the hourly check", e);
        }
    }

    static void cancel(Context context) {
        try {
            context.getSystemService(AlarmManager.class).cancel(createPendingIntent(context));
            // Forget the planned time too, so a later schedule() plans a new check.
            DeskClockApplication.getDefaultSharedPreferences(context).edit().remove(KEY_NEXT_CHECK).apply();
        } catch (Exception e) {
            LogUtils.e("CalendarAlarmWakeReceiver: could not cancel the hourly check", e);
        }
    }

    /**
     * @return the hourly check's intent if one exists, else {@code null}. After a restart Android
     * has forgotten both the intent and the planned check, so this tells a stored time apart from
     * a check that is really planned.
     */
    private static PendingIntent findPendingIntent(Context context) {
        final Intent intent = new Intent(context, CalendarAlarmWakeReceiver.class);
        return PendingIntent.getBroadcast(context, 0, intent,
            PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent createPendingIntent(Context context) {
        final Intent intent = new Intent(context, CalendarAlarmWakeReceiver.class);
        return PendingIntent.getBroadcast(context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
