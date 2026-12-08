// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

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
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.Date;
import java.util.List;

/**
 * The morning agenda as a window: at the agenda time, today's calendar alarms pop up over
 * whatever is on screen. Close shuts it; Profiles opens the list of profiles.
 */
public class MorningAgendaActivity extends AppCompatActivity {

    private AlertDialog mDialog;

    public static Intent createIntent(Context context) {
        return new Intent(context, MorningAgendaActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // The helper notification that opened the window is no longer needed.
        androidx.core.app.NotificationManagerCompat.from(this).cancel(MorningAgenda.POPUP_NOTIFICATION_ID);
        final Context appContext = getApplicationContext();
        CalendarAlarmSync.EXECUTOR.execute(() -> {
            final List<TodayAlarms.Item> items = TodayAlarms.forToday(appContext, System.currentTimeMillis());
            AppExecutors.getMainThread().post(() -> {
                if (!isFinishing() && !isDestroyed()) {
                    show(items);
                }
            });
        });
    }

    @Override
    protected void onDestroy() {
        if (mDialog != null) {
            mDialog.setOnDismissListener(null);
            mDialog.dismiss();
        }
        super.onDestroy();
    }

    @VisibleForTesting
    public AlertDialog getDialog() {
        return mDialog;
    }

    @VisibleForTesting
    public void show(List<TodayAlarms.Item> items) {
        final View view = createView(new android.view.ContextThemeWrapper(this, R.style.MorningAgendaDialogTheme), items);
        mDialog = new MaterialAlertDialogBuilder(this, R.style.MorningAgendaDialogTheme)
            .setView(view)
            .setPositiveButton(R.string.morning_agenda_close, (d, w) -> d.dismiss())
            .setNeutralButton(R.string.morning_agenda_profiles, (d, w) ->
                startActivity(MorningAgenda.profilesIntent(this)))
            .setOnDismissListener(d -> finish())
            .create();
        roundCorners(this, mDialog);
        mDialog.show();
    }

    /** Round corners, as on the other windows of the app. */
    static void roundCorners(Context context, AlertDialog dialog) {
        final android.graphics.drawable.GradientDrawable background = new android.graphics.drawable.GradientDrawable();
        background.setColor(com.google.android.material.color.MaterialColors.getColor(context,
            com.google.android.material.R.attr.colorSurfaceContainerHigh, 0xFFF3EDF7));
        background.setCornerRadius(28 * context.getResources().getDisplayMetrics().density);
        final int inset = Math.round(24 * context.getResources().getDisplayMetrics().density);
        dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.InsetDrawable(background, inset, 0, inset, 0));
    }

    static View createView(Context context, List<TodayAlarms.Item> items) {
        final View view = LayoutInflater.from(context).inflate(R.layout.morning_agenda_popup, null);
        final String pattern = DateFormat.getBestDateTimePattern(
            context.getResources().getConfiguration().getLocales().get(0), "EEEEdMMMM");
        ((TextView) view.findViewById(R.id.agendaPopupTitle)).setText(items.isEmpty()
            ? context.getString(R.string.morning_agenda_notification_none_title)
            : context.getResources().getQuantityString(R.plurals.morning_agenda_notification_title,
                items.size(), items.size()));
        ((TextView) view.findViewById(R.id.agendaPopupSubtitle)).setText(context.getString(
            R.string.morning_agenda_popup_subtitle, DateFormat.format(pattern, new Date())));
        final ViewGroup rows = view.findViewById(R.id.agendaPopupRows);
        view.findViewById(R.id.agendaPopupEmpty).setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
        final int gray = androidx.core.content.ContextCompat.getColor(context, R.color.today_widget_off_color);
        for (TodayAlarms.Item item : items) {
            final View row = LayoutInflater.from(context).inflate(R.layout.morning_agenda_popup_row, rows, false);
            final TextView time = row.findViewById(R.id.agendaPopupTime);
            final TextView event = row.findViewById(R.id.agendaPopupEvent);
            final TextView details = row.findViewById(R.id.agendaPopupDetails);
            time.setText(TodayAlarms.time(context, item.time()));
            final TextView color = row.findViewById(R.id.agendaPopupColor);
            if (item.color() != 0) {
                color.setTextColor(item.state() == TodayAlarms.STATE_OFF ? gray : item.color());
                color.setVisibility(View.VISIBLE);
            }
            event.setText(item.title());
            final String text = TodayAlarms.details(context, item, true);
            details.setText(text);
            details.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
            if (item.state() == TodayAlarms.STATE_OFF) {
                // A disabled alarm: grayed out and struck through, as in the Today widget.
                time.setTextColor(gray);
                event.setTextColor(gray);
                details.setTextColor(gray);
                event.setPaintFlags(event.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
            }
            rows.addView(row);
        }
        return view;
    }
}
