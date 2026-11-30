// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.utils.LogUtils;


/**
 * Fetches calendar changes made elsewhere and checks the calendar at the interval set in the
 * settings (1 hour by default), also while the phone is idle (Doze), where the regular
 * background checks may be put off for hours. This way an event added shortly before it starts
 * still gets its alarm.
 */
public final class CalendarAlarmWakeReceiver extends BroadcastReceiver {

    /** When the next check is planned, in milliseconds since the epoch. Kept on this phone only. */
    static final String KEY_NEXT_CHECK = "key_calendar_alarm_next_check";

    @Override
    public void onReceive(Context context, Intent intent) {
        final Context appContext = context.getApplicationContext();
        final PendingResult result = goAsync();
        CalendarAlarmSync.EXECUTOR.execute(() -> {
            try {
                // Fetch changes others made in shared calendars at the set interval; when they
                // arrive, the calendar change check picks them up.
                DeviceCalendars.requestSyncForProfiles(appContext);
                CalendarAlarmSync.syncAll(appContext, CalendarAlarmLog.TRIGGER_INTERVAL);
                // Away from or back at a profile's Wi-Fi: the widgets show the alarm that rings next.
                NextAlarmWifiRefresher.refreshIfChanged(appContext);
            } catch (Throwable e) {
                LogUtils.e("CalendarAlarmWakeReceiver: calendar check failed", e);
            } finally {
                // Always plan the next check, also after a failure, so the checks never stop.
                try {
                    // With all profiles switched off there is nothing to check until one is on again.
                    if (CalendarAlarmWorker.hasEnabledProfile(appContext)) {
                        scheduleNext(appContext);
                    } else {
                        cancel(appContext);
                    }
                } catch (Throwable e) {
                    LogUtils.e("CalendarAlarmWakeReceiver: could not plan the next check", e);
                    scheduleNext(appContext);
                }
                result.finish();
            }
        });
    }

    /**
     * Makes sure the next check is planned. One that is already planned within one interval is
     * kept: the app starts often (for every background check, widget update or alarm), and planning
     * it again each time would keep pushing it back, so it might hardly ever run.
     */
    static void schedule(Context context) {
        final long now = System.currentTimeMillis();
        final long next = DeskClockApplication.getDefaultSharedPreferences(context).getLong(KEY_NEXT_CHECK, 0);
        if (isPlanned(next, now, CalendarSyncInterval.getMillis(context)) && findPendingIntent(context) != null) {
            return;
        }
        if (next > 0 && next <= now) {
            // The planned check is overdue and got lost, for example after a restart: run it
            // soon instead of a whole interval later.
            scheduleAt(context, nextCheckAfterOverdue(now));
            return;
        }
        scheduleNext(context);
    }

    /** How soon an overdue check runs. */
    static final long OVERDUE_DELAY_MS = 60L * 1000;

    static long nextCheckAfterOverdue(long now) {
        return now + OVERDUE_DELAY_MS;
    }

    /**
     * How late a planned check may be and still count as planned. While the phone sleeps, Android
     * delivers it late on purpose; planning it anew then would push it back by a whole interval.
     */
    static final long LATE_GRACE_MS = 30L * 60 * 1000;

    /**
     * @return {@code true} if a check planned for {@code next} is still to come (at most one
     * interval away), or is due and only held back a little by Android.
     */
    static boolean isPlanned(long next, long now, long intervalMs) {
        return next > 0 && next > now - LATE_GRACE_MS && next <= now + intervalMs;
    }

    /**
     * The interval was changed in the settings: plan the next check with the new interval.
     */
    static void onIntervalChanged(Context context) {
        final Context appContext = context.getApplicationContext();
        CalendarAlarmSync.EXECUTOR.execute(() -> {
            if (CalendarAlarmWorker.hasEnabledProfile(appContext)) {
                scheduleNext(appContext);
            }
        });
    }

    /**
     * Plans the next check one interval from now, replacing one already planned.
     */
    private static void scheduleNext(Context context) {
        scheduleAt(context, System.currentTimeMillis() + CalendarSyncInterval.getMillis(context));
    }

    private static void scheduleAt(Context context, long next) {
        try {
            final AlarmManager am = context.getSystemService(AlarmManager.class);
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, createPendingIntent(context));
            DeskClockApplication.getDefaultSharedPreferences(context).edit().putLong(KEY_NEXT_CHECK, next).apply();
        } catch (Exception e) {
            LogUtils.e("CalendarAlarmWakeReceiver: could not schedule the calendar check", e);
        }
    }

    static void cancel(Context context) {
        try {
            context.getSystemService(AlarmManager.class).cancel(createPendingIntent(context));
            // Forget the planned time too, so a later schedule() plans a new check.
            DeskClockApplication.getDefaultSharedPreferences(context).edit().remove(KEY_NEXT_CHECK).apply();
        } catch (Exception e) {
            LogUtils.e("CalendarAlarmWakeReceiver: could not cancel the calendar check", e);
        }
    }

    /**
     * @return the check's intent if one exists, else {@code null}. After a restart Android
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
