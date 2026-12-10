// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.widgets;

import android.content.Context;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.StrikethroughSpan;
import android.view.View;
import android.widget.RemoteViews;

import androidx.core.content.ContextCompat;
import androidx.core.widget.RemoteViewsCompat;

import com.best.deskclock.R;
import com.best.deskclock.mighty.calendar.TodayAlarmTaps;
import com.best.deskclock.mighty.calendar.TodayAlarms;

import java.util.List;

/**
 * The rows of the Today widget. They are handed to the widget all at once with every update
 * ({@link RemoteViewsCompat.RemoteCollectionItems}), instead of a service the launcher asks for
 * each row (#54).
 */
final class TodayWidgetRows {

    /** appwidget_today_row and appwidget_today_row_off. */
    static final int VIEW_TYPE_COUNT = 2;

    private TodayWidgetRows() {
    }

    /** @return all rows of the widget, in the order of {@code items} */
    static RemoteViewsCompat.RemoteCollectionItems collection(Context context, List<TodayAlarms.Item> items) {
        final RemoteViewsCompat.RemoteCollectionItems.Builder builder =
            new RemoteViewsCompat.RemoteCollectionItems.Builder()
                .setHasStableIds(false)
                // Must cover both row layouts, or the launcher reuses a gray row for an alarm
                // that is on (1.3.7-beta).
                .setViewTypeCount(VIEW_TYPE_COUNT);
        for (int i = 0; i < items.size(); i++) {
            builder.addItem(i, row(context, items.get(i)));
        }
        return builder.build();
    }

    /** @return the row of one alarm */
    static RemoteViews row(Context context, TodayAlarms.Item item) {
        final boolean off = item.state() == TodayAlarms.STATE_OFF;
        // Off and past alarms are gray (#73), only off ones are struck through.
        final boolean gray = off || item.state() == TodayAlarms.STATE_RANG;
        // Gray rows have their own layout; colors set here would stay on the row view the
        // launcher reuses for the next alarm.
        final RemoteViews row = new RemoteViews(context.getPackageName(),
            gray ? R.layout.appwidget_today_row_off : R.layout.appwidget_today_row);
        row.setTextViewText(R.id.todayRowTime, TodayAlarms.time(context, item.time()));
        final String span = TodayAlarms.span(context, item);
        row.setTextViewText(R.id.todayRowSpan, span);
        row.setViewVisibility(R.id.todayRowSpan, span.isEmpty() ? View.GONE : View.VISIBLE);
        if (item.color() != 0) {
            // The event's color in the calendar, gray for an alarm that is off.
            row.setTextColor(R.id.todayRowColor,
                gray ? ContextCompat.getColor(context, R.color.today_widget_off_color) : item.color());
            row.setViewVisibility(R.id.todayRowColor, View.VISIBLE);
        } else {
            row.setViewVisibility(R.id.todayRowColor, View.INVISIBLE);
        }
        if (off) {
            final SpannableString title = new SpannableString(item.title());
            title.setSpan(new StrikethroughSpan(), 0, title.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            row.setTextViewText(R.id.todayRowTitle, title);
        } else {
            row.setTextViewText(R.id.todayRowTitle, item.title());
        }
        // "Rang" moved from the details to the status line below (#73).
        row.setTextViewText(R.id.todayRowDetails, TodayAlarms.details(context, item, false));
        row.setTextViewText(R.id.todayRowStatus, item.status());
        row.setViewVisibility(R.id.todayRowStatus, item.status().isEmpty() ? View.GONE : View.VISIBLE);
        // Time: the profile's upcoming alarms. Event: edit it in the calendar app.
        row.setOnClickFillInIntent(R.id.todayRowTimeArea, TodayAlarmTaps.profileFillIn(item));
        row.setOnClickFillInIntent(R.id.todayRowEventArea, TodayAlarmTaps.eventFillIn(item));
        return row;
    }
}
