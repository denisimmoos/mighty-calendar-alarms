// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Paint;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.VisibleForTesting;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;

import java.util.Date;
import java.util.List;

/**
 * Today's calendar alarms in a window, opened from the morning agenda notification or the app
 * shortcut "Today's alarms". Close (or a tap beside the window) shuts it; Profiles opens the list
 * of profiles. In a row, the time opens the upcoming alarms of the alarm's profile and the event
 * opens it in the calendar app for editing.
 */
public class MorningAgendaActivity extends AppCompatActivity {

    public static Intent createIntent(Context context) {
        return new Intent(context, MorningAgendaActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.morning_agenda_popup);
        final View root = findViewById(R.id.agendaPopupScrim);
        keepClearOfSystemBars(root);
        root.setOnClickListener(v -> finish());
        findViewById(R.id.agendaPopupClose).setOnClickListener(v -> finish());
        findViewById(R.id.agendaPopupProfiles).setOnClickListener(v -> {
            startActivity(MorningAgenda.profilesIntent(this));
            finish();
        });
        // Hidden until the alarms are read, so the window never shows half filled.
        root.setVisibility(View.INVISIBLE);
        final Context appContext = getApplicationContext();
        CalendarAlarmSync.EXECUTOR.execute(() -> {
            final List<TodayAlarms.Item> items = TodayAlarms.forWidget(appContext, System.currentTimeMillis());
            AppExecutors.getMainThread().post(() -> {
                if (!isFinishing() && !isDestroyed()) {
                    bind(root, items);
                    bindTaps(this, root, items);
                    root.setVisibility(View.VISIBLE);
                }
            });
        });
    }

    /**
     * Keeps the window clear of Android's bars: since Android 15 the app is drawn behind the
     * navigation bar (back button or gesture line), which covered the Close button. The dimmed
     * area still fills the whole screen; only its padding grows by the bars.
     */
    @VisibleForTesting
    static void keepClearOfSystemBars(View root) {
        final int left = root.getPaddingLeft();
        final int top = root.getPaddingTop();
        final int right = root.getPaddingRight();
        final int bottom = root.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            final Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(left + bars.left, top + bars.top, right + bars.right, bottom + bars.bottom);
            return insets;
        });
        ViewCompat.requestApplyInsets(root);
    }

    /** The taps of the rows, as in the Today widget: see {@link TodayAlarmTaps}. */
    static void bindTaps(Activity activity, View view, List<TodayAlarms.Item> items) {
        final ViewGroup rows = view.findViewById(R.id.agendaPopupRows);
        for (int i = 0; i < items.size() && i < rows.getChildCount(); i++) {
            final TodayAlarms.Item item = items.get(i);
            final View row = rows.getChildAt(i);
            row.findViewById(R.id.agendaPopupTimeArea).setOnClickListener(v -> {
                TodayAlarmTaps.openProfile(activity, item.profileId(), TodayAlarmTaps.isPast(item));
                activity.finish();
            });
            row.findViewById(R.id.agendaPopupEventArea).setOnClickListener(v -> {
                if (TodayAlarmTaps.isEventGone(item)) {
                    TodayAlarmTaps.openProfile(activity, item.profileId(), true);
                } else {
                    TodayAlarmTaps.openEvent(activity, item);
                }
                activity.finish();
            });
        }
    }

    /** Fills the window: title, day and one row per alarm, as in the Today widget. */
    static void bind(View view, List<TodayAlarms.Item> items) {
        final Context context = view.getContext();
        final String pattern = DateFormat.getBestDateTimePattern(
            context.getResources().getConfiguration().getLocales().get(0), "EEEEdMMMM");
        ((TextView) view.findViewById(R.id.agendaPopupTitle)).setText(items.isEmpty()
            ? context.getString(R.string.morning_agenda_notification_none_title)
            : context.getResources().getQuantityString(R.plurals.morning_agenda_notification_title,
                items.size(), items.size()));
        ((TextView) view.findViewById(R.id.agendaPopupSubtitle)).setText(context.getString(
            R.string.morning_agenda_popup_subtitle, DateFormat.format(pattern, new Date())));
        view.findViewById(R.id.agendaPopupEmpty).setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
        final ViewGroup rows = view.findViewById(R.id.agendaPopupRows);
        rows.removeAllViews();
        final int gray = ContextCompat.getColor(context, R.color.today_widget_off_color);
        for (TodayAlarms.Item item : items) {
            final View row = LayoutInflater.from(context).inflate(R.layout.morning_agenda_popup_row, rows, false);
            final TextView time = row.findViewById(R.id.agendaPopupTime);
            final TextView span = row.findViewById(R.id.agendaPopupSpan);
            final TextView color = row.findViewById(R.id.agendaPopupColor);
            final TextView event = row.findViewById(R.id.agendaPopupEvent);
            final TextView details = row.findViewById(R.id.agendaPopupDetails);
            final TextView status = row.findViewById(R.id.agendaPopupStatus);
            final boolean off = item.state() == TodayAlarms.STATE_OFF;
            // Off and past alarms are gray, as in the Today widget; only off ones are struck through.
            final boolean grayRow = off || item.state() == TodayAlarms.STATE_RANG;
            time.setText(TodayAlarms.time(context, item.time()));
            span.setText(TodayAlarms.span(context, item));
            span.setVisibility(span.length() == 0 ? View.GONE : View.VISIBLE);
            if (item.color() != 0) {
                color.setTextColor(grayRow ? gray : item.color());
                color.setVisibility(View.VISIBLE);
            }
            event.setText(item.title());
            final String text = TodayAlarms.details(context, item);
            details.setText(text);
            details.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
            status.setText(item.status());
            status.setVisibility(item.status().isEmpty() ? View.GONE : View.VISIBLE);
            if (grayRow) {
                time.setTextColor(gray);
                span.setTextColor(gray);
                event.setTextColor(gray);
                details.setTextColor(gray);
                status.setTextColor(gray);
            }
            if (off) {
                event.setPaintFlags(event.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
            }
            rows.addView(row);
        }
    }
}
