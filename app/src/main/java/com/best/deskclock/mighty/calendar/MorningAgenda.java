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
    /** The agenda also pops up in a window (MorningAgendaActivity). */
    public static final String KEY_POPUP = "key_morning_agenda_popup";
    /** "Off until" of the pop-up, 0 when not paused. */
    public static final String KEY_POPUP_OFF_UNTIL = "key_morning_agenda_popup_off_until";
    /** Minutes after midnight of the pop-up; unset, it follows the agenda's time. */
    public static final String KEY_POPUP_MINUTES = "key_morning_agenda_popup_minutes";
    public static final boolean DEFAULT_ENABLED = true;
    public static final boolean DEFAULT_POPUP = true;
    /** The day (its midnight) of the agenda that is shown. Kept on this phone only. */
    static final String KEY_SHOWN_DAY = "key_morning_agenda_shown_day";
    public static final int DEFAULT_MINUTES = 7 * 60;

    static final String CHANNEL_ID = "morning_agenda";
    static final int NOTIFICATION_ID = 0x4d41;
    static final String POPUP_CHANNEL_ID = "morning_agenda_popup";
    static final int POPUP_NOTIFICATION_ID = 0x4d42;
    /** The pop-up's helper notification goes away by itself; the agenda notification stays. */
    static final long POPUP_TIMEOUT_MS = 10 * 60 * 1000L;
    /** At most this many rows; the rest is "+N more". */
    static final int MAX_ROWS = 8;

    private static final String ACTION_AGENDA = "com.best.deskclock.action.MORNING_AGENDA";
    private static final String ACTION_POPUP = "com.best.deskclock.action.MORNING_AGENDA_POPUP";
    private static final String ACTION_NEW_DAY = "com.best.deskclock.action.TODAY_NEW_DAY";

    @Override
    public void onReceive(Context context, Intent intent) {
        final Context appContext = context.getApplicationContext();
        final String action = intent.getAction();
        final PendingResult result = goAsync();
        CalendarAlarmSync.EXECUTOR.execute(() -> {
            try {
                final long now = System.currentTimeMillis();
                if (ACTION_AGENDA.equals(action) && isEnabled(appContext) && !isPaused(appContext, now)) {
                    show(appContext);
                }
                if (ACTION_POPUP.equals(action) && isEnabled(appContext) && !isPaused(appContext, now)
                    && showsPopup(appContext, now)) {
                    popUp(appContext);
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

    public static int getPopupMinutes(Context context) {
        return DeskClockApplication.getDefaultSharedPreferences(context).getInt(KEY_POPUP_MINUTES, getMinutes(context));
    }

    public static boolean isPopupEnabled(Context context) {
        return DeskClockApplication.getDefaultSharedPreferences(context).getBoolean(KEY_POPUP, DEFAULT_POPUP);
    }

    /** @return the end of the pop-up's "Off until", 0 if it is not paused. */
    public static long getPopupOffUntil(Context context) {
        return DeskClockApplication.getDefaultSharedPreferences(context).getLong(KEY_POPUP_OFF_UNTIL, 0);
    }

    /** @return {@code true} if the agenda pops up in a window at {@code now}. */
    public static boolean showsPopup(Context context, long now) {
        return isPopupEnabled(context) && getPopupOffUntil(context) <= now;
    }

    /** The pop-up switch: on or off for good, ending its "Off until". */
    public static void setPopupEnabled(Context context, boolean enabled) {
        DeskClockApplication.getDefaultSharedPreferences(context).edit()
            .putBoolean(KEY_POPUP, enabled).remove(KEY_POPUP_OFF_UNTIL).apply();
        schedule(context.getApplicationContext());
    }

    /** "Off until" for the pop-up: the agenda comes as a notification only before {@code end}. */
    public static void popupOffUntil(Context context, long end) {
        DeskClockApplication.getDefaultSharedPreferences(context).edit()
            .putBoolean(KEY_POPUP, true).putLong(KEY_POPUP_OFF_UNTIL, end).apply();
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
            final PendingIntent popup = pendingIntent(context, ACTION_POPUP);
            if (isEnabled(context) && isPopupEnabled(context)) {
                final long next = nextTime(now, getPopupMinutes(context));
                if (!SdkUtils.isAtLeastAndroid12() || PermissionUtils.canScheduleExactAlarms(context)) {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, popup);
                } else {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, popup);
                }
            } else {
                am.cancel(popup);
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
        final android.app.Notification notification = build(context, items, open);
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification);
        DeskClockApplication.getDefaultSharedPreferences(context).edit()
            .putLong(KEY_SHOWN_DAY, TodayAlarms.startOfDay(now)).apply();
    }

    /**
     * Opens today's alarms in a window. Android lets an app open a window from the background only
     * in a few cases: a full-screen notification on a silent channel of its own does it when the
     * screen is off or locked; when the phone is in use, Android shows it as a pop-up notification
     * that opens the window when tapped.
     */
    static void popUp(Context context) {
        try {
            final NotificationManager nm = context.getSystemService(NotificationManager.class);
            final NotificationChannel channel = new NotificationChannel(POPUP_CHANNEL_ID,
                context.getString(R.string.morning_agenda_popup_channel), NotificationManager.IMPORTANCE_HIGH);
            channel.setSound(null, null);
            channel.enableVibration(false);
            nm.createNotificationChannel(channel);
            final PendingIntent window = PendingIntent.getActivity(context, POPUP_NOTIFICATION_ID,
                MorningAgendaActivity.createIntent(context),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            final NotificationCompat.Builder b = new NotificationCompat.Builder(context, POPUP_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_morning_agenda)
                .setContentTitle(context.getString(R.string.morning_agenda_title))
                .setContentText(context.getString(R.string.morning_agenda_popup_tap))
                .setSilent(true)
                .setAutoCancel(true)
                .setTimeoutAfter(POPUP_TIMEOUT_MS)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(window)
                .setFullScreenIntent(window, true);
            NotificationManagerCompat.from(context).notify(POPUP_NOTIFICATION_ID, b.build());
        } catch (SecurityException e) {
            LogUtils.e("MorningAgenda: no permission for the pop-up", e);
        }
    }

    /**
     * Updates today's agenda while it is shown, for example when an alarm rang or was switched
     * off. Yesterday's agenda stays as it was until the next one replaces it.
     */
    public static void refreshIfShown(Context context) {
        final Context appContext = context.getApplicationContext();
        CalendarAlarmSync.EXECUTOR.execute(() -> {
            try {
                final long now = System.currentTimeMillis();
                if (DeskClockApplication.getDefaultSharedPreferences(appContext).getLong(KEY_SHOWN_DAY, 0)
                        != TodayAlarms.startOfDay(now) || !isShowing(appContext)) {
                    return;
                }
                show(appContext);
            } catch (Throwable e) {
                LogUtils.e("MorningAgenda: could not update the agenda", e);
            }
        });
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
            // Stays until the next agenda replaces it, also after a tap.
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
