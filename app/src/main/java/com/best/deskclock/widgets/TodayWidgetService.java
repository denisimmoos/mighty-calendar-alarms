// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.widgets;

import android.content.Context;
import android.content.Intent;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.StrikethroughSpan;
import android.view.View;
import android.widget.RemoteViews;
import android.widget.RemoteViewsService;

import androidx.annotation.VisibleForTesting;
import androidx.core.content.ContextCompat;

import com.best.deskclock.R;
import com.best.deskclock.mighty.calendar.TodayAlarmTaps;
import com.best.deskclock.mighty.calendar.TodayAlarms;
import com.best.deskclock.utils.LogUtils;

import java.util.ArrayList;
import java.util.List;

/** The rows of the Today widget. */
public class TodayWidgetService extends RemoteViewsService {

    @Override
    public RemoteViewsFactory onGetViewFactory(Intent intent) {
        return new Factory(getApplicationContext());
    }

    static final class Factory implements RemoteViewsFactory {

        private final Context mContext;
        private List<TodayAlarms.Item> mItems = new ArrayList<>();

        Factory(Context context) {
            mContext = context;
        }

        @Override
        public void onCreate() {
        }

        /** Shows these alarms instead of reading them, for the screenshots. */
        @VisibleForTesting
        void setItems(List<TodayAlarms.Item> items) {
            mItems = items;
        }

        @Override
        public void onDataSetChanged() {
            try {
                mItems = TodayAlarms.forToday(mContext, System.currentTimeMillis());
            } catch (Exception e) {
                LogUtils.e("TodayWidgetService: could not read today's alarms", e);
                mItems = new ArrayList<>();
            }
        }

        @Override
        public void onDestroy() {
            mItems = new ArrayList<>();
        }

        @Override
        public int getCount() {
            return mItems.size();
        }

        @Override
        public RemoteViews getViewAt(int position) {
            if (position >= mItems.size()) {
                return new RemoteViews(mContext.getPackageName(), R.layout.appwidget_today_row);
            }
            final TodayAlarms.Item item = mItems.get(position);
            final boolean off = item.state() == TodayAlarms.STATE_OFF;
            // An alarm that is off has its own gray layout; colors set here would stay on the
            // row view the launcher reuses for the next alarm.
            final RemoteViews row = new RemoteViews(mContext.getPackageName(),
                off ? R.layout.appwidget_today_row_off : R.layout.appwidget_today_row);
            row.setTextViewText(R.id.todayRowTime, TodayAlarms.time(mContext, item.time()));
            final String span = TodayAlarms.span(mContext, item);
            row.setTextViewText(R.id.todayRowSpan, span);
            row.setViewVisibility(R.id.todayRowSpan, span.isEmpty() ? View.GONE : View.VISIBLE);
            if (item.color() != 0) {
                // The event's color in the calendar, gray for an alarm that is off.
                row.setTextColor(R.id.todayRowColor,
                    off ? ContextCompat.getColor(mContext, R.color.today_widget_off_color) : item.color());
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
            row.setTextViewText(R.id.todayRowDetails, TodayAlarms.details(mContext, item, true));
            // Time: the profile's upcoming alarms. Event: edit it in the calendar app.
            row.setOnClickFillInIntent(R.id.todayRowTimeArea, TodayAlarmTaps.profileFillIn(item));
            row.setOnClickFillInIntent(R.id.todayRowEventArea, TodayAlarmTaps.eventFillIn(item));
            return row;
        }

        @Override
        public RemoteViews getLoadingView() {
            return null;
        }

        @Override
        public int getViewTypeCount() {
            // appwidget_today_row and appwidget_today_row_off
            return 2;
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public boolean hasStableIds() {
            return false;
        }
    }
}
