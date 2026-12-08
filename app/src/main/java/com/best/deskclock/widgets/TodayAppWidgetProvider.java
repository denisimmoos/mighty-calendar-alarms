// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.widgets;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.text.format.DateFormat;
import android.widget.RemoteViews;

import com.best.deskclock.R;
import com.best.deskclock.mighty.calendar.MorningAgenda;
import com.best.deskclock.mighty.calendar.TodayAlarmTaps;
import com.best.deskclock.mighty.calendar.TodayAlarms;
import com.best.deskclock.utils.DeviceUtils;
import com.best.deskclock.utils.LogUtils;

import java.util.Date;

/**
 * Today widget: all calendar alarms of the day, not just the next one. A tap on the widget or
 * on one of its alarms opens the list of profiles.
 */
public class TodayAppWidgetProvider extends AppWidgetProvider {

    /** Name used by {@link com.best.deskclock.utils.WidgetUtils#updateWidget}. */
    public static void updateAppWidget(Context context, AppWidgetManager wm, int widgetId) {
        wm.updateAppWidget(widgetId, build(context, widgetId));
        wm.notifyAppWidgetViewDataChanged(widgetId, R.id.todayList);
    }

    /** Shows the alarms as they are now, for example after a change or at midnight. */
    public static void refresh(Context context) {
        try {
            if (!DeviceUtils.isUserUnlocked(context)) {
                return;
            }
            final AppWidgetManager wm = AppWidgetManager.getInstance(context);
            if (wm == null) {
                return;
            }
            for (int id : wm.getAppWidgetIds(new ComponentName(context, TodayAppWidgetProvider.class))) {
                updateAppWidget(context, wm, id);
            }
        } catch (Exception e) {
            LogUtils.e("TodayAppWidgetProvider: refresh failed", e);
        }
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager wm, int[] widgetIds) {
        for (int id : widgetIds) {
            updateAppWidget(context, wm, id);
        }
        // Plans the refresh at midnight, also when the morning agenda is off.
        MorningAgenda.schedule(context.getApplicationContext());
    }

    static RemoteViews build(Context context, int widgetId) {
        final RemoteViews rv = new RemoteViews(context.getPackageName(), R.layout.appwidget_today);
        final String pattern = DateFormat.getBestDateTimePattern(
            context.getResources().getConfiguration().getLocales().get(0), "EEEdMMM");
        rv.setTextViewText(R.id.todayHeader, context.getString(R.string.today_widget_header,
            DateFormat.format(pattern, new Date())));
        int count = 0;
        try {
            count = TodayAlarms.count(context, System.currentTimeMillis());
        } catch (Exception e) {
            LogUtils.e("TodayAppWidgetProvider: could not count today's alarms", e);
        }
        rv.setTextViewText(R.id.todayCount, count > 0 ? String.valueOf(count) : "");

        final Intent service = new Intent(context, TodayWidgetService.class)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
        // One adapter per widget: the extras alone don't tell the intents apart.
        service.setData(Uri.parse(service.toUri(Intent.URI_INTENT_SCHEME)));
        rv.setRemoteAdapter(R.id.todayList, service);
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
