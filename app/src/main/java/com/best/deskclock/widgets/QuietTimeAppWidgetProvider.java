// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.widgets;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.text.format.DateUtils;
import android.widget.RemoteViews;

import androidx.annotation.VisibleForTesting;

import com.best.deskclock.R;
import com.best.deskclock.mighty.calendar.CalendarProfilePause;
import com.best.deskclock.mighty.calendar.QuietTimeWidgetActivity;
import com.best.deskclock.mighty.calendar.TodayAlarms;
import com.best.deskclock.mighty.mute.GlobalMuteController;
import com.best.deskclock.tiles.QuietTileService;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.PermissionUtils;

/**
 * Quiet time widget: Global mute and Global off side by side. A tap on a button switches it on
 * (without an end) or off; a tap on its time line opens the "Off until" sheet for it. On Android
 * 12+ the launcher's long-press menu ("Widget settings") opens the sheet too.
 * <p>
 * Same state as Settings &gt; Quiet time: every change there or here calls {@link #refresh}, and
 * the widget plans its own refresh for when an end time is reached.
 */
public class QuietTimeAppWidgetProvider extends AppWidgetProvider {

    @Override
    public void onUpdate(Context context, AppWidgetManager wm, int[] widgetIds) {
        update(context.getApplicationContext(), wm, widgetIds);
    }

    /** Name used by {@link com.best.deskclock.utils.WidgetUtils#updateWidget}. */
    public static void updateAppWidget(Context context, AppWidgetManager wm, int widgetId) {
        update(context.getApplicationContext(), wm, new int[]{widgetId});
    }

    /** Shows the state as it is now, on every Quiet time widget. */
    public static void refresh(Context context) {
        try {
            final Context appContext = context.getApplicationContext();
            QuietTileService.refreshAll(appContext);
            final AppWidgetManager wm = AppWidgetManager.getInstance(appContext);
            if (wm == null) {
                return;
            }
            update(appContext, wm,
                wm.getAppWidgetIds(new ComponentName(appContext, QuietTimeAppWidgetProvider.class)));
            // Also without a widget: the Quick Settings tiles (#110) follow the same end times.
            scheduleRefresh(appContext);
        } catch (Exception e) {
            LogUtils.e("QuietTimeAppWidgetProvider: refresh failed", e);
        }
    }

    private static void update(Context context, AppWidgetManager wm, int[] widgetIds) {
        if (widgetIds == null || widgetIds.length == 0) {
            return;
        }
        final RemoteViews views = build(context, System.currentTimeMillis());
        for (int id : widgetIds) {
            wm.updateAppWidget(id, views);
        }
        scheduleRefresh(context);
    }

    /** @return the widget as it is at {@code now} */
    @VisibleForTesting
    static RemoteViews build(Context context, long now) {
        final boolean muted = GlobalMuteController.isActive(context);
        final boolean off = GlobalMuteController.isOffActive(context);
        final RemoteViews rv = new RemoteViews(context.getPackageName(), R.layout.appwidget_quiet_time);

        rv.setInt(R.id.quietMuteButton, "setBackgroundResource",
            muted ? R.drawable.appwidget_quiet_mute_on : R.drawable.appwidget_quiet_button);
        rv.setTextViewCompoundDrawables(R.id.quietMuteToggle, 0,
            muted ? R.drawable.ic_quiet_volume_off : R.drawable.ic_quiet_volume_up, 0, 0);
        rv.setTextViewText(R.id.quietMuteToggle,
            context.getString(muted ? R.string.quiet_widget_muted : R.string.quiet_widget_mute));
        rv.setTextViewText(R.id.quietMuteTime,
            timeLine(context, muted, GlobalMuteController.getEndTime(context), now));
        // While Global off is on nothing rings, so the mute doesn't matter: dimmed.
        rv.setFloat(R.id.quietMuteButton, "setAlpha", off && !muted ? 0.5f : 1f);

        rv.setInt(R.id.quietOffButton, "setBackgroundResource",
            off ? R.drawable.appwidget_quiet_off_on : R.drawable.appwidget_quiet_button);
        rv.setTextViewCompoundDrawables(R.id.quietOffToggle, 0,
            off ? R.drawable.ic_quiet_bell_off : R.drawable.ic_quiet_bell, 0, 0);
        rv.setTextViewText(R.id.quietOffToggle,
            context.getString(off ? R.string.quiet_widget_alarms_off : R.string.quiet_widget_alarms));
        rv.setTextViewText(R.id.quietOffTime,
            timeLine(context, off, GlobalMuteController.getOffEndTime(context), now));

        rv.setContentDescription(R.id.quietMuteToggle, context.getString(muted
            ? R.string.quiet_widget_mute_turn_off : R.string.quiet_widget_mute_turn_on));
        rv.setContentDescription(R.id.quietOffToggle, context.getString(off
            ? R.string.quiet_widget_off_turn_off : R.string.quiet_widget_off_turn_on));

        rv.setOnClickPendingIntent(R.id.quietMuteToggle,
            QuietTimeWidgetReceiver.toggle(context, QuietTimeWidgetReceiver.ACTION_TOGGLE_MUTE));
        rv.setOnClickPendingIntent(R.id.quietOffToggle,
            QuietTimeWidgetReceiver.toggle(context, QuietTimeWidgetReceiver.ACTION_TOGGLE_OFF));
        rv.setOnClickPendingIntent(R.id.quietMuteTime, QuietTimeWidgetActivity.pendingIntent(context, true));
        rv.setOnClickPendingIntent(R.id.quietOffTime, QuietTimeWidgetActivity.pendingIntent(context, false));
        return rv;
    }

    /** @return "until 07:00 ›" with an end time, else (off, or on without an end) "Until… ›" */
    @VisibleForTesting
    static String timeLine(Context context, boolean on, long end, long now) {
        if (!on || end == GlobalMuteController.FOREVER) {
            return context.getString(R.string.quiet_widget_pick);
        }
        return context.getString(R.string.quiet_widget_until, endLabel(context, end, now));
    }

    /** @return an end time as "07:00" today, else with the weekday (within 6 days) or the date */
    public static String endLabel(Context context, long end, long now) {
        if (end < TodayAlarms.endOfDay(now)) {
            // Today: the time as everywhere else in the app.
            return TodayAlarms.time(context, end);
        }
        final int flags = DateUtils.FORMAT_SHOW_TIME | (end - now < 6 * DateUtils.DAY_IN_MILLIS
            ? DateUtils.FORMAT_SHOW_WEEKDAY | DateUtils.FORMAT_ABBREV_WEEKDAY
            : DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_ABBREV_MONTH);
        return DateUtils.formatDateTime(context, end, flags);
    }

    /**
     * Plans a refresh for when the first end time is reached, so the widget turns back by itself.
     * Exact and allowed while idle, as the end of a profile pause: an inexact alarm that doesn't
     * wake the phone came hours late, and the button stayed blue or orange after its end.
     */
    @VisibleForTesting
    static void scheduleRefresh(Context context) {
        long next = Long.MAX_VALUE;
        if (GlobalMuteController.isActive(context)) {
            next = Math.min(next, GlobalMuteController.getEndTime(context));
        }
        if (GlobalMuteController.isOffActive(context)) {
            next = Math.min(next, GlobalMuteController.getOffEndTime(context));
        }
        final AlarmManager am = context.getSystemService(AlarmManager.class);
        if (am == null) {
            return;
        }
        final PendingIntent refresh = refreshIntent(context);
        if (next == Long.MAX_VALUE || next == GlobalMuteController.FOREVER) {
            am.cancel(refresh);
            return;
        }
        try {
            PermissionUtils.setWakeUp(context, am, next + 1000, refresh);
        } catch (RuntimeException e) {
            LogUtils.e("QuietTimeAppWidgetProvider: could not plan the refresh at the end", e);
        }
    }

    @VisibleForTesting
    static PendingIntent refreshIntent(Context context) {
        return PendingIntent.getBroadcast(context, 0,
            new Intent(context, QuietTimeWidgetReceiver.class).setAction(QuietTimeWidgetReceiver.ACTION_REFRESH),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** A change from the widget: the same as one in Settings &gt; Quiet time. */
    public static void refreshAfterChange(Context context) {
        refresh(context);
        CalendarProfilePause.globalChanged(context);
    }
}
