// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.Manifest;
import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.widget.RemoteViews;

import androidx.annotation.VisibleForTesting;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import com.best.deskclock.DeskClock;
import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.PermissionUtils;
import com.best.deskclock.utils.SdkUtils;
import com.best.deskclock.widgets.TodayAppWidgetProvider;

import java.util.Calendar;
import java.util.List;

/**
 * Settings > Morning agenda: once a day at the chosen time, a quiet notification lists the
 * calendar alarms of the day, also when there are none. It stays until midnight, or until the
 * agenda is switched off; a tap opens the agenda window ({@link MorningAgendaActivity}). Also refreshes the Today
 * widget at midnight, when a new day starts.
 */
public final class MorningAgenda extends BroadcastReceiver {

    public static final String KEY_ENABLED = "key_morning_agenda_enabled";
    /** Minutes after midnight. */
    public static final String KEY_MINUTES = "key_morning_agenda_minutes";
    /** "Off until": no agenda before this time, 0 when not paused. */
    public static final String KEY_OFF_UNTIL = "key_morning_agenda_off_until";
    /** The day (its midnight) of the agenda that is shown. Kept on this phone only. */
    static final String KEY_SHOWN_DAY = "key_morning_agenda_shown_day";
    public static final boolean DEFAULT_ENABLED = true;
    public static final int DEFAULT_MINUTES = 7 * 60;

    static final String CHANNEL_ID = "morning_agenda";
    static final int NOTIFICATION_ID = 0x4d41;
    /** At most this many rows; the rest is "+N more". */
    static final int MAX_ROWS = 8;

    private static final String ACTION_AGENDA = "com.best.deskclock.action.MORNING_AGENDA";
    private static final String ACTION_NEW_DAY = "com.best.deskclock.action.TODAY_NEW_DAY";

    @Override
    public void onReceive(Context context, Intent intent) {
        final Context appContext = context.getApplicationContext();
        final boolean agenda = ACTION_AGENDA.equals(intent.getAction());
        final PendingResult result = goAsync();
        CalendarAlarmSync.EXECUTOR.execute(() -> {
            try {
                if (agenda && isOn(appContext, System.currentTimeMillis())) {
                    show(appContext);
                } else {
                    // Paused, or a new day: the last agenda lists another day's alarms.
                    cancel(appContext);
                }
                TodayAppWidgetProvider.refresh(appContext);
            } catch (Throwable e) {
                LogUtils.e("MorningAgenda: failed", e);
            } finally {
                schedule(appContext);
                result.finish();
            }
        });
    }

    private static SharedPreferences prefs(Context context) {
        return DeskClockApplication.getDefaultSharedPreferences(context);
    }

    /** @return the switch: on, also while "Off until" lasts. */
    public static boolean isEnabled(Context context) {
        return prefs(context).getBoolean(KEY_ENABLED, DEFAULT_ENABLED);
    }

    public static int getMinutes(Context context) {
        return prefs(context).getInt(KEY_MINUTES, DEFAULT_MINUTES);
    }

    /** @return the end of "Off until", 0 if the agenda is not paused. */
    public static long getOffUntil(Context context) {
        return prefs(context).getLong(KEY_OFF_UNTIL, 0);
    }

    /** @return {@code true} while "Off until" lasts. */
    public static boolean isPaused(Context context, long now) {
        return getOffUntil(context) > now;
    }

    /** @return {@code true} if the agenda comes at {@code now}: switched on and not paused. */
    static boolean isOn(Context context, long now) {
        return isEnabled(context) && !isPaused(context, now);
    }

    /** The switch: on or off for good, ending an "Off until". */
    public static void setEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).remove(KEY_OFF_UNTIL).apply();
        schedule(context.getApplicationContext());
    }

    /** "Off until": the switch stays on, the agenda skips the days before {@code end}. */
    public static void offUntil(Context context, long end) {
        prefs(context).edit().putBoolean(KEY_ENABLED, true).putLong(KEY_OFF_UNTIL, end).apply();
        schedule(context.getApplicationContext());
    }

    public static void setMinutes(Context context, int minutes) {
        prefs(context).edit().putInt(KEY_MINUTES, minutes).apply();
        schedule(context.getApplicationContext());
    }

    /** @return the next time of day {@code minutes} after {@code now}, today or tomorrow. */
    @VisibleForTesting
    static long nextTime(long now, int minutes) {
        final Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        c.set(Calendar.HOUR_OF_DAY, minutes / 60);
        c.set(Calendar.MINUTE, minutes % 60);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        if (c.getTimeInMillis() <= now) {
            c.add(Calendar.DAY_OF_YEAR, 1);
            // Same time of day also across a daylight saving change.
            c.set(Calendar.HOUR_OF_DAY, minutes / 60);
            c.set(Calendar.MINUTE, minutes % 60);
        }
        return c.getTimeInMillis();
    }

    /**
     * Plans the next agenda (if it is on) and the Today widget's refresh at midnight. Replaces
     * what was planned, so it is safe to call often: on every process start, after a change of the
     * settings, the time or the time zone.
     */
    public static void schedule(Context context) {
        try {
            final AlarmManager am = context.getSystemService(AlarmManager.class);
            final long now = System.currentTimeMillis();
            final PendingIntent agenda = pendingIntent(context, ACTION_AGENDA);
            if (isEnabled(context)) {
                final long next = nextTime(now, getMinutes(context));
                PermissionUtils.setWakeUp(context, am, next, agenda);
            } else {
                am.cancel(agenda);
            }
            if (!isOn(context, now)) {
                // Switched off or "Off until": no agenda on screen while it lasts.
                cancel(context);
            }
            // A new day: the Today widget shows the new day's alarms. On time, as the Quiet time
            // widget's end: an alarm that doesn't wake the phone can come hours late in Doze.
            // Only while there is something to change at midnight: a Today widget, or an agenda
            // on screen. Otherwise the phone would wake every night for nothing (#91).
            final PendingIntent newDay = pendingIntent(context, ACTION_NEW_DAY);
            if (needsNewDay(context)) {
                PermissionUtils.setWakeUp(context, am, TodayAlarms.endOfDay(now) + 1000, newDay);
            } else {
                am.cancel(newDay);
            }
        } catch (Exception e) {
            LogUtils.e("MorningAgenda: could not schedule", e);
        }
    }

    private static void cancel(Context context) {
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID);
    }

    private static PendingIntent pendingIntent(Context context, String action) {
        final Intent intent = new Intent(context, MorningAgenda.class).setAction(action);
        return PendingIntent.getBroadcast(context, action.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** @return opens the app on the Calendar tab, the list of profiles. */
    public static Intent profilesIntent(Context context) {
        return new Intent(context, DeskClock.class)
            .setAction(DeskClock.ACTION_SHOW_CALENDAR_ALARMS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    /** Posts the agenda of today. Reads the calendar: call it off the main thread. */
    public static void show(Context context) {
        if (SdkUtils.isAtLeastAndroid13() && ContextCompat.checkSelfPermission(context,
            Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        final long now = System.currentTimeMillis();
        final List<TodayAlarms.Item> items = TodayAlarms.forToday(context, now);
        // Low importance: no sound, no vibration, no pop-up.
        context.getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(
            CHANNEL_ID, context.getString(R.string.morning_agenda_channel), NotificationManager.IMPORTANCE_LOW));
        final PendingIntent open = PendingIntent.getActivity(context, NOTIFICATION_ID,
            MorningAgendaActivity.createIntent(context), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, build(context, items, open));
        prefs(context).edit().putLong(KEY_SHOWN_DAY, TodayAlarms.startOfDay(now)).apply();
    }

    /**
     * Updates today's agenda while it is shown, for example when an alarm rang or was switched
     * off. Yesterday's agenda is gone: the new day removes it.
     */
    public static void refreshIfShown(Context context) {
        final Context appContext = context.getApplicationContext();
        CalendarAlarmSync.EXECUTOR.execute(() -> {
            try {
                final long now = System.currentTimeMillis();
                if (prefs(appContext).getLong(KEY_SHOWN_DAY, 0)
                        != TodayAlarms.startOfDay(now) || !isShowing(appContext)) {
                    return;
                }
                show(appContext);
            } catch (Throwable e) {
                LogUtils.e("MorningAgenda: could not update the agenda", e);
            }
        });
    }

    /** @return {@code true} if a Today widget is on the home screen or the agenda is shown */
    @VisibleForTesting
    static boolean needsNewDay(Context context) {
        try {
            final android.appwidget.AppWidgetManager wm = android.appwidget.AppWidgetManager.getInstance(context);
            if (wm != null && wm.getAppWidgetIds(new android.content.ComponentName(context,
                    TodayAppWidgetProvider.class)).length > 0) {
                return true;
            }
            return isShowing(context);
        } catch (RuntimeException e) {
            // Not sure: rather wake once too often.
            return true;
        }
    }

    private static boolean isShowing(Context context) {
        for (android.service.notification.StatusBarNotification n
                : context.getSystemService(NotificationManager.class).getActiveNotifications()) {
            if (n.getId() == NOTIFICATION_ID) {
                return true;
            }
        }
        return false;
    }

    @VisibleForTesting
    static android.app.Notification build(Context context, List<TodayAlarms.Item> items, PendingIntent open) {
        final NotificationCompat.Builder b = new NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_morning_agenda)
            .setSubText(context.getString(R.string.morning_agenda_title))
            .setSilent(true)
            .setShowWhen(false)
            // Stays until midnight, also after a tap.
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(open);
        if (items.isEmpty()) {
            return b.setContentTitle(context.getString(R.string.morning_agenda_notification_none_title))
                .setContentText(context.getString(R.string.morning_agenda_notification_none_text))
                .build();
        }
        final String title = context.getResources().getQuantityString(
            R.plurals.morning_agenda_notification_title, items.size(), items.size());
        TodayAlarms.Item first = items.get(0);
        for (TodayAlarms.Item item : items) {
            if (item.state() != TodayAlarms.STATE_OFF && item.state() != TodayAlarms.STATE_RANG) {
                first = item;
                break;
            }
        }
        b.setContentTitle(title)
            .setContentText(context.getString(R.string.morning_agenda_first,
                TodayAlarms.time(context, first.time()), first.title()));
        b.setCustomBigContentView(bigView(context, title, items));
        b.setStyle(new NotificationCompat.DecoratedCustomViewStyle());
        return b.build();
    }

    private static String join(String first, String rest) {
        return rest.isEmpty() ? first : first + " · " + rest;
    }

    private static RemoteViews bigView(Context context, String title, List<TodayAlarms.Item> items) {
        final RemoteViews big = new RemoteViews(context.getPackageName(), R.layout.notification_agenda);
        big.setTextViewText(R.id.agendaTitle, title);
        final int gray = ContextCompat.getColor(context, R.color.today_widget_off_color);
        final int shown = Math.min(items.size(), items.size() > MAX_ROWS ? MAX_ROWS - 1 : MAX_ROWS);
        for (int i = 0; i < shown; i++) {
            final TodayAlarms.Item item = items.get(i);
            final RemoteViews row = new RemoteViews(context.getPackageName(), R.layout.notification_agenda_row);
            row.setTextViewText(R.id.agendaRowTime, TodayAlarms.time(context, item.time()));
            if (item.color() != 0) {
                row.setTextColor(R.id.agendaRowColor, item.state() == TodayAlarms.STATE_OFF ? gray : item.color());
                row.setViewVisibility(R.id.agendaRowColor, android.view.View.VISIBLE);
            }
            // The row has no line under the time: an all-day event says so after its title.
            final String details = item.allDay()
                ? join(context.getString(R.string.calendar_info_all_day), TodayAlarms.details(context, item))
                : TodayAlarms.details(context, item);
            row.setTextViewText(R.id.agendaRowText, details.isEmpty() ? item.title() : item.title() + " · " + details);
            if (item.state() == TodayAlarms.STATE_OFF) {
                // A disabled alarm: grayed out.
                row.setTextColor(R.id.agendaRowTime, gray);
                row.setTextColor(R.id.agendaRowText, gray);
            }
            big.addView(R.id.agendaRows, row);
        }
        if (shown < items.size()) {
            final RemoteViews row = new RemoteViews(context.getPackageName(), R.layout.notification_agenda_row);
            row.setTextViewText(R.id.agendaRowTime, "");
            row.setTextViewText(R.id.agendaRowText,
                context.getString(R.string.morning_agenda_more, items.size() - shown));
            big.addView(R.id.agendaRows, row);
        }
        return big;
    }
}
