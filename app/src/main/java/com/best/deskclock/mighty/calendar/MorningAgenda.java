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
 * calendar alarms of the day, also when there are none. Also refreshes the Today widget at
 * midnight, when a new day starts.
 */
public final class MorningAgenda extends BroadcastReceiver {

    public static final String KEY_ENABLED = "key_morning_agenda_enabled";
    /** Minutes after midnight. */
    public static final String KEY_MINUTES = "key_morning_agenda_minutes";
    /** "Off until": no agenda before this time, 0 when not paused. */
    public static final String KEY_OFF_UNTIL = "key_morning_agenda_off_until";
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
        final String action = intent.getAction();
        final PendingResult result = goAsync();
        CalendarAlarmSync.EXECUTOR.execute(() -> {
            try {
                if (ACTION_AGENDA.equals(action) && isEnabled(appContext)
                    && !isPaused(appContext, System.currentTimeMillis())) {
                    show(appContext);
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

    public static boolean isEnabled(Context context) {
        return DeskClockApplication.getDefaultSharedPreferences(context).getBoolean(KEY_ENABLED, DEFAULT_ENABLED);
    }

    /** @return the end of "Off until", 0 if the agenda is not paused. */
    public static long getOffUntil(Context context) {
        return DeskClockApplication.getDefaultSharedPreferences(context).getLong(KEY_OFF_UNTIL, 0);
    }

    /** @return {@code true} while "Off until" lasts. */
    public static boolean isPaused(Context context, long now) {
        return getOffUntil(context) > now;
    }

    /** "Off until": the switch stays on, the agenda skips the days before {@code end}. */
    public static void offUntil(Context context, long end) {
        DeskClockApplication.getDefaultSharedPreferences(context).edit()
            .putBoolean(KEY_ENABLED, true).putLong(KEY_OFF_UNTIL, end).apply();
        schedule(context.getApplicationContext());
    }

    /** The switch: on or off for good, ending an "Off until". */
    public static void setEnabled(Context context, boolean enabled) {
        DeskClockApplication.getDefaultSharedPreferences(context).edit()
            .putBoolean(KEY_ENABLED, enabled).remove(KEY_OFF_UNTIL).apply();
        schedule(context.getApplicationContext());
    }

    public static int getMinutes(Context context) {
        return DeskClockApplication.getDefaultSharedPreferences(context).getInt(KEY_MINUTES, DEFAULT_MINUTES);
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
                if (!SdkUtils.isAtLeastAndroid12() || PermissionUtils.canScheduleExactAlarms(context)) {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, agenda);
                } else {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, agenda);
                }
            } else {
                am.cancel(agenda);
                NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID);
            }
            // A new day: the Today widget shows the new day's alarms. No need to wake the phone.
            am.set(AlarmManager.RTC, TodayAlarms.endOfDay(now) + 1000, pendingIntent(context, ACTION_NEW_DAY));
        } catch (Exception e) {
            LogUtils.e("MorningAgenda: could not schedule", e);
        }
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
        final NotificationManager nm = context.getSystemService(NotificationManager.class);
        // Low importance: no sound, no vibration, no pop-up.
        nm.createNotificationChannel(new NotificationChannel(CHANNEL_ID,
            context.getString(R.string.morning_agenda_channel), NotificationManager.IMPORTANCE_LOW));
        final PendingIntent open = PendingIntent.getActivity(context, NOTIFICATION_ID, profilesIntent(context),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, build(context, items, open));
    }

    @VisibleForTesting
    static android.app.Notification build(Context context, List<TodayAlarms.Item> items, PendingIntent open) {
        final NotificationCompat.Builder b = new NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_morning_agenda)
            .setSubText(context.getString(R.string.morning_agenda_title))
            .setSilent(true)
            .setShowWhen(false)
            .setAutoCancel(true)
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

    private static RemoteViews bigView(Context context, String title, List<TodayAlarms.Item> items) {
        final RemoteViews big = new RemoteViews(context.getPackageName(), R.layout.notification_agenda);
        big.setTextViewText(R.id.agendaTitle, title);
        final int gray = ContextCompat.getColor(context, R.color.today_widget_off_color);
        final int shown = Math.min(items.size(), items.size() > MAX_ROWS ? MAX_ROWS - 1 : MAX_ROWS);
        for (int i = 0; i < shown; i++) {
            final TodayAlarms.Item item = items.get(i);
            final RemoteViews row = new RemoteViews(context.getPackageName(), R.layout.notification_agenda_row);
            row.setTextViewText(R.id.agendaRowTime, TodayAlarms.time(context, item.time()));
            final String details = TodayAlarms.details(context, item, false);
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
