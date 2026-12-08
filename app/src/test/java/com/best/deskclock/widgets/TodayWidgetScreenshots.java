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
        final View widget = TodayAppWidgetProvider.build(context, 1).apply(context, null);
        final TodayWidgetService.Factory factory = new TodayWidgetService.Factory(context);
        factory.setItems(items);
        final ListView list = widget.findViewById(R.id.todayList);
        ((android.widget.TextView) widget.findViewById(R.id.todayCount))
            .setText(items.isEmpty() ? "" : String.valueOf(items.size()));
        if (items.isEmpty()) {
            list.setVisibility(View.GONE);
            widget.findViewById(R.id.todayEmpty).setVisibility(View.VISIBLE);
            return widget;
        }
        list.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return factory.getCount(); }
            @Override public Object getItem(int i) { return items.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View convertView, ViewGroup parent) {
                final RemoteViews row = factory.getViewAt(i);
                return row.apply(context, parent);
            }
        });
        return widget;
    }
}
