// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.widgets;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ListView;
import android.widget.RemoteViews;

import com.best.deskclock.R;
import com.best.deskclock.mighty.calendar.TodayAlarms;

import java.util.List;

/**
 * Builds the Today widget as a view for screenshots: the widget's header from the provider and
 * its rows from the widget service, as the launcher would show them.
 */
public final class TodayWidgetScreenshots {

    private TodayWidgetScreenshots() {
    }

    public static View widget(Context context, List<TodayAlarms.Item> items) {
        final View widget = TodayAppWidgetProvider.build(context, 1, items, items.size()).apply(context, null);
        final ListView list = widget.findViewById(R.id.todayList);
        ((android.widget.TextView) widget.findViewById(R.id.todayCount))
            .setText(items.isEmpty() ? "" : String.valueOf(items.size()));
        if (items.isEmpty()) {
            list.setVisibility(View.GONE);
            widget.findViewById(R.id.todayEmpty).setVisibility(View.VISIBLE);
            return widget;
        }
        list.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return items.size(); }
            @Override public Object getItem(int i) { return items.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View convertView, ViewGroup parent) {
                final RemoteViews row = TodayWidgetRows.row(context, items.get(i));
                return row.apply(context, parent);
            }
        });
        return widget;
    }

    /** The Today widget of an empty screen with statistics (#113), its rows as the launcher shows them. */
    public static View widgetWithStats(Context context, com.best.deskclock.mighty.calendar.WidgetStats.Today allStats,
                                       boolean upcoming, int widthDp, int heightDp) {
        final com.best.deskclock.mighty.calendar.WidgetStats.Today stats = TodayWidgetRows.fit(context,
            context.getString(upcoming ? R.string.today_widget_empty_upcoming : R.string.today_widget_empty),
            allStats, widthDp, heightDp);
        final View widget = TodayAppWidgetProvider.build(context, 1, List.of(), 0, upcoming, stats).apply(context, null);
        final ListView list = widget.findViewById(R.id.todayList);
        final String message = context.getString(upcoming
            ? R.string.today_widget_empty_upcoming : R.string.today_widget_empty);
        final androidx.core.widget.RemoteViewsCompat.RemoteCollectionItems rows =
            TodayWidgetRows.statsCollection(context, message, stats);
        widget.findViewById(R.id.todayEmpty).setVisibility(View.GONE);
        list.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return rows.getItemCount(); }
            @Override public Object getItem(int i) { return i; }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View convertView, ViewGroup parent) {
                return rows.getItemView(i).apply(context, parent);
            }
        });
        return widget;
    }

    /** The Today widget's third screen, the statistics (#113). */
    public static View statsScreen(Context context, com.best.deskclock.mighty.calendar.WidgetStats.Today allStats,
                                   int widthDp, int heightDp) {
        final com.best.deskclock.mighty.calendar.WidgetStats.Today stats =
            TodayWidgetRows.fit(context, null, allStats, widthDp, heightDp);
        final View widget = TodayAppWidgetProvider.buildStatsScreen(context, 1, stats).apply(context, null);
        final ListView list = widget.findViewById(R.id.todayList);
        final androidx.core.widget.RemoteViewsCompat.RemoteCollectionItems rows =
            TodayWidgetRows.statsCollection(context, null, stats);
        widget.findViewById(R.id.todayEmpty).setVisibility(View.GONE);
        list.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return rows.getItemCount(); }
            @Override public Object getItem(int i) { return i; }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View convertView, ViewGroup parent) {
                return rows.getItemView(i).apply(context, parent);
            }
        });
        return widget;
    }
}
