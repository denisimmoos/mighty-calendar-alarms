// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.widgets;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.text.format.DateFormat;
import android.widget.RemoteViews;

import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;
import androidx.core.widget.RemoteViewsCompat;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.mighty.calendar.MorningAgenda;
import com.best.deskclock.mighty.calendar.TodayAlarmTaps;
import com.best.deskclock.mighty.calendar.TodayAlarms;
import com.best.deskclock.utils.DeviceUtils;
import com.best.deskclock.utils.LogUtils;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Today widget: all calendar alarms of the day, not just the next one. A tap on the widget or
 * on one of its alarms opens the list of profiles.
 * <p>
 * Every update hands over all rows at once (#54), so each change (a new alarm, one switched
 * off, midnight) must call {@link #refresh} or {@link #updateAppWidget}. The alarms are read
 * from the database off the main thread.
 */
public class TodayAppWidgetProvider extends AppWidgetProvider {

    /** Name used by {@link com.best.deskclock.utils.WidgetUtils#updateWidget}. */
    public static void updateAppWidget(Context context, AppWidgetManager wm, int widgetId) {
        final Context appContext = context.getApplicationContext();
        AppExecutors.getDiskIO().execute(() -> update(appContext, wm, widgetId));
    }

    /** Shows the alarms as they are now, for example after a change or at midnight. */
    public static void refresh(Context context) {
        final Context appContext = context.getApplicationContext();
        AppExecutors.getDiskIO().execute(() -> refreshNow(appContext));
    }

    @WorkerThread
    @VisibleForTesting
    static void refreshNow(Context context) {
        try {
            if (!DeviceUtils.isUserUnlocked(context)) {
                return;
            }
            final AppWidgetManager wm = AppWidgetManager.getInstance(context);
            if (wm == null) {
                return;
            }
            for (int id : wm.getAppWidgetIds(new ComponentName(context, TodayAppWidgetProvider.class))) {
                update(context, wm, id);
            }
        } catch (Exception e) {
            LogUtils.e("TodayAppWidgetProvider: refresh failed", e);
        }
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager wm, int[] widgetIds) {
        final Context appContext = context.getApplicationContext();
        final PendingResult result = goAsync();
        AppExecutors.getDiskIO().execute(() -> {
            try {
                for (int id : widgetIds) {
                    update(appContext, wm, id);
                }
            } finally {
                result.finish();
            }
        });
        // Plans the refresh at midnight, also when the morning agenda is off.
        MorningAgenda.schedule(appContext);
    }

    @WorkerThread
    private static void update(Context context, AppWidgetManager wm, int widgetId) {
        try {
            wm.updateAppWidget(widgetId, build(context, widgetId));
        } catch (Exception e) {
            LogUtils.e("TodayAppWidgetProvider: could not update widget " + widgetId, e);
        }
    }

    /** Reads today's alarms and builds the widget. Reads the database: not on the main thread. */
    @WorkerThread
    static RemoteViews build(Context context, int widgetId) {
        final long now = System.currentTimeMillis();
        List<TodayAlarms.Item> items;
        try {
            items = TodayAlarms.forWidget(context, now);
        } catch (Exception e) {
            LogUtils.e("TodayAppWidgetProvider: could not read today's alarms", e);
            items = new ArrayList<>();
        }
        // The rows include the alarms that already rang (#73); the count matches them.
        int count = items.size();
        try {
            if (count == 0) {
                count = TodayAlarms.count(context, now);
            }
        } catch (Exception e) {
            LogUtils.e("TodayAppWidgetProvider: could not count today's alarms", e);
        }
        return build(context, widgetId, items, count);
    }

    /** Builds the widget with these alarms, without reading the database. */
    @VisibleForTesting
    static RemoteViews build(Context context, int widgetId, List<TodayAlarms.Item> items, int count) {
        final RemoteViews rv = new RemoteViews(context.getPackageName(), R.layout.appwidget_today);
        final String pattern = DateFormat.getBestDateTimePattern(
            context.getResources().getConfiguration().getLocales().get(0), "EEEdMMM");
        rv.setTextViewText(R.id.todayHeader, context.getString(R.string.today_widget_header,
            DateFormat.format(pattern, new Date())));
        rv.setTextViewText(R.id.todayCount, count > 0 ? String.valueOf(count) : "");

        RemoteViewsCompat.setRemoteAdapter(context, rv, widgetId, R.id.todayList,
            TodayWidgetRows.collection(context, items));
        rv.setEmptyView(R.id.todayList, R.id.todayEmpty);

        final PendingIntent open = PendingIntent.getActivity(context, 0, MorningAgenda.profilesIntent(context),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        rv.setOnClickPendingIntent(R.id.today_widget, open);
        rv.setOnClickPendingIntent(R.id.todayEmpty, open);
        // The rows fill in which alarm and what was tapped: mutable, as Android requires for a template.
        final PendingIntent template = PendingIntent.getActivity(context, 1, TodayAlarmTaps.createIntent(context),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
        rv.setPendingIntentTemplate(R.id.todayList, template);
        return rv;
    }
}
