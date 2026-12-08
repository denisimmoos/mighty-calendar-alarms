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
            final RemoteViews row = new RemoteViews(mContext.getPackageName(), R.layout.appwidget_today_row);
            if (position >= mItems.size()) {
                return row;
            }
            final TodayAlarms.Item item = mItems.get(position);
            row.setTextViewText(R.id.todayRowTime, TodayAlarms.time(mContext, item.time()));
            final String span = TodayAlarms.span(mContext, item);
            row.setTextViewText(R.id.todayRowSpan, span);
            row.setViewVisibility(R.id.todayRowSpan, span.isEmpty() ? View.GONE : View.VISIBLE);
            if (item.color() != 0) {
                // The event's color in the calendar, gray for an alarm that is off.
                row.setTextColor(R.id.todayRowColor, item.state() == TodayAlarms.STATE_OFF
                    ? ContextCompat.getColor(mContext, R.color.today_widget_off_color) : item.color());
                row.setViewVisibility(R.id.todayRowColor, View.VISIBLE);
            } else {
                row.setViewVisibility(R.id.todayRowColor, View.INVISIBLE);
            }
            final String details = TodayAlarms.details(mContext, item, true);
            row.setTextViewText(R.id.todayRowDetails, details);
            if (item.state() == TodayAlarms.STATE_OFF) {
                // A disabled alarm: grayed out and struck through.
                final int gray = ContextCompat.getColor(mContext, R.color.today_widget_off_color);
                final SpannableString title = new SpannableString(item.title());
                title.setSpan(new StrikethroughSpan(), 0, title.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                row.setTextViewText(R.id.todayRowTitle, title);
                row.setTextColor(R.id.todayRowTime, gray);
                row.setTextColor(R.id.todayRowSpan, gray);
                row.setTextColor(R.id.todayRowTitle, gray);
                row.setTextColor(R.id.todayRowDetails, gray);
            } else {
                row.setTextViewText(R.id.todayRowTitle, item.title());
            }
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
            return 1;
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
