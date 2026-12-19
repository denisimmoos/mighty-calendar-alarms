// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.widgets;

import android.content.Context;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.StrikethroughSpan;
import android.view.View;
import android.widget.RemoteViews;

import androidx.annotation.VisibleForTesting;
import androidx.core.content.ContextCompat;
import androidx.core.widget.RemoteViewsCompat;

import com.best.deskclock.R;
import com.best.deskclock.mighty.calendar.TodayAlarmTaps;
import com.best.deskclock.mighty.calendar.TodayAlarms;
import com.best.deskclock.mighty.calendar.WidgetStats;

import java.util.List;

/**
 * The rows of the Today widget. They are handed to the widget all at once with every update
 * ({@link RemoteViewsCompat.RemoteCollectionItems}), instead of a service the launcher asks for
 * each row (#54).
 */
final class TodayWidgetRows {

    /**
     * appwidget_today_row and appwidget_today_row_off, and the statistics' message, numbers and
     * line (#113). The same for both kinds of list, so the launcher keeps its row views apart.
     */
    static final int VIEW_TYPE_COUNT = 5;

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

    /**
     * @return the rows of an empty widget with statistics (#113): the message, the numbers if
     *     there are any, then the lines. In a list, so a widget too small for all of them scrolls
     *     instead of cutting text off.
     */
    static RemoteViewsCompat.RemoteCollectionItems statsCollection(Context context, @androidx.annotation.Nullable String message,
                                                                   WidgetStats.Today stats) {
        final RemoteViewsCompat.RemoteCollectionItems.Builder builder =
            new RemoteViewsCompat.RemoteCollectionItems.Builder()
                .setHasStableIds(false)
                .setViewTypeCount(VIEW_TYPE_COUNT);
        int id = 0;
        if (message != null) {
            final RemoteViews top = new RemoteViews(context.getPackageName(), R.layout.appwidget_today_stats_message);
            top.setTextViewText(R.id.todayStatsMessage, message);
            builder.addItem(id++, top);
        }
        final WidgetStats.Counts counts = stats.counts();
        if (counts != null) {
            final RemoteViews tiles = new RemoteViews(context.getPackageName(), R.layout.appwidget_today_stats_tiles);
            tiles.setTextViewText(R.id.todayStatRang, String.valueOf(counts.rang()));
            tiles.setTextViewText(R.id.todayStatSnoozed, String.valueOf(counts.snoozed()));
            tiles.setTextViewText(R.id.todayStatMissed, String.valueOf(counts.missed()));
            tiles.setTextViewText(R.id.todayStatsCaption, stats.caption());
            builder.addItem(id++, tiles);
        }
        for (WidgetStats.Line line : stats.lines()) {
            final RemoteViews row = new RemoteViews(context.getPackageName(), R.layout.appwidget_today_stats_line);
            row.setImageViewResource(R.id.todayStatsLineIcon, line.icon());
            row.setTextViewText(R.id.todayStatsLineText, line.text());
            builder.addItem(id++, row);
        }
        return builder.build();
    }

    /** Height of the widget's padding and header, in dp, with a little to spare: what the list does not get. */
    private static final int CHROME_DP = 24 + 30 + 12;
    /** Width of the widget's side padding, in dp. */
    private static final int SIDES_DP = 28;

    /**
     * @return the statistics that fit a widget of this size, most important first, so no row is
     *     cut off at the bottom (#113). A size of 0 is unknown: everything.
     */
    static WidgetStats.Today fit(Context context, @androidx.annotation.Nullable String message, WidgetStats.Today stats,
                                 int widthDp, int heightDp) {
        if (widthDp <= 0 || heightDp <= 0) {
            return stats;
        }
        final float scale = context.getResources().getConfiguration().fontScale;
        float left = heightDp - CHROME_DP - (message == null ? 0 : textHeight(message, 15, widthDp - SIDES_DP, scale) + 8);
        WidgetStats.Counts counts = null;
        if (stats.counts() != null) {
            final float tiles = 62 + 18 * scale;
            if (tiles <= left) {
                counts = stats.counts();
                left -= tiles;
            }
        }
        final java.util.List<WidgetStats.Line> lines = new java.util.ArrayList<>();
        for (WidgetStats.Line line : stats.lines()) {
            final float height = textHeight(line.text(), 14, widthDp - SIDES_DP - 26, scale) + 10;
            if (height > left) {
                break;
            }
            lines.add(line);
            left -= height;
        }
        return new WidgetStats.Today(counts, counts == null ? null : stats.caption(), lines);
    }

    /** @return about how high a text of this size is when it wraps in this width, in dp */
    @VisibleForTesting
    static float textHeight(String text, int sp, int widthDp, float scale) {
        // An average character is a little over half the text size wide; rather too much than
        // too little, so a row is left out instead of cut off.
        final float textWidth = text.length() * sp * 0.5f * scale;
        final int lines = Math.max(1, (int) Math.ceil(textWidth / Math.max(1, widthDp)));
        return lines * sp * 1.34f * scale;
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
        row.setTextViewText(R.id.todayRowDetails, TodayAlarms.details(context, item));
        row.setTextViewText(R.id.todayRowStatus, item.status());
        row.setViewVisibility(R.id.todayRowStatus, item.status().isEmpty() ? View.GONE : View.VISIBLE);
        // Time: the profile's upcoming alarms. Event: edit it in the calendar app.
        row.setOnClickFillInIntent(R.id.todayRowTimeArea, TodayAlarmTaps.profileFillIn(item));
        row.setOnClickFillInIntent(R.id.todayRowEventArea, TodayAlarmTaps.eventFillIn(item));
        return row;
    }
}
