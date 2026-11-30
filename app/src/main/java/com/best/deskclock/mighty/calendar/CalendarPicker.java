// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ListAdapter;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;
import androidx.appcompat.app.AlertDialog;

import com.best.deskclock.R;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Chooses a calendar. The calendars are grouped by account, each group with a line between and a
 * header that says where the calendars come from (Google, Exchange / Outlook, this phone, DAVx⁵...)
 * and the account name. Each calendar shows its color and a check mark when it is the chosen one.
 */
public final class CalendarPicker {

    private CalendarPicker() {
    }

    /** The source of an account, such as "Google", or the account type itself if unknown. */
    @NonNull
    public static String source(Context context, String accountType) {
        final String type = accountType == null ? "" : accountType.toLowerCase(Locale.ROOT);
        if (type.equals("com.google")) {
            return context.getString(R.string.picker_source_google);
        }
        if (DeviceCalendars.isOutlookAccountType(type)) {
            return context.getString(R.string.picker_source_exchange);
        }
        if (type.equals(android.provider.CalendarContract.ACCOUNT_TYPE_LOCAL.toLowerCase(Locale.ROOT))
            || type.contains("local") || type.contains("phone")) {
            return context.getString(R.string.picker_source_local);
        }
        if (type.contains("davdroid") || type.contains("davx")) {
            return context.getString(R.string.picker_source_davx);
        }
        if (type.contains("samsung")) {
            return context.getString(R.string.picker_source_samsung);
        }
        return accountType == null ? "" : accountType;
    }

    /** A header (account) or a calendar row of the list. */
    private record Row(DeviceCalendars.CalendarInfo info, boolean header, boolean first) {
    }

    /**
     * Shows the picker. The list is the dialog's own list, so the dialog keeps its title and
     * Cancel button on screen however many calendars there are; the list scrolls between them.
     *
     * @param writableOnly leave out read-only calendars, for new events
     * @param onChosen     gets the chosen calendar
     */
    public static AlertDialog show(Context context, List<DeviceCalendars.CalendarInfo> calendars, long selectedId,
                                   boolean writableOnly, Consumer<DeviceCalendars.CalendarInfo> onChosen) {
        return show(context, calendars, selectedId, writableOnly, onChosen, 0, null);
    }

    /**
     * As above, with a title of its own (0 for the usual one) and a "None" button ({@code null}
     * for none).
     */
    public static AlertDialog show(Context context, List<DeviceCalendars.CalendarInfo> calendars, long selectedId,
                                   boolean writableOnly, Consumer<DeviceCalendars.CalendarInfo> onChosen,
                                   int title, @androidx.annotation.Nullable Runnable onNone) {
        final ListAdapter adapter = adapter(context, calendars, selectedId, writableOnly);
        final MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(context)
            .setTitle(title != 0 ? title
                : writableOnly ? R.string.calendar_picker_title_writable : R.string.calendar_alarm_choose_calendar)
            .setAdapter(adapter, (dialog, which) -> {
                final Row row = (Row) adapter.getItem(which);
                if (!row.header) {
                    onChosen.accept(row.info);
                }
            })
            .setNegativeButton(android.R.string.cancel, null);
        if (onNone != null) {
            builder.setNeutralButton(R.string.default_calendar_none_button, (dialog, which) -> onNone.run());
        }
        return builder.show();
    }

    /** The rows: per account a header, then its calendars. */
    @VisibleForTesting
    static ListAdapter adapter(Context context, List<DeviceCalendars.CalendarInfo> calendars, long selectedId,
                               boolean writableOnly) {
        // Groups by account, in the order of the calendars (sorted by account, then name).
        final Map<String, List<DeviceCalendars.CalendarInfo>> groups = new LinkedHashMap<>();
        for (DeviceCalendars.CalendarInfo info : calendars) {
            if (writableOnly && !info.canWrite) {
                continue;
            }
            groups.computeIfAbsent(info.accountType + "\n" + info.accountName, k -> new ArrayList<>()).add(info);
        }
        final List<Row> rows = new ArrayList<>();
        boolean first = true;
        for (List<DeviceCalendars.CalendarInfo> group : groups.values()) {
            rows.add(new Row(group.get(0), true, first));
            first = false;
            for (DeviceCalendars.CalendarInfo info : group) {
                rows.add(new Row(info, false, false));
            }
        }
        final LayoutInflater inflater = LayoutInflater.from(context);
        return new BaseAdapter() {
            @Override
            public int getCount() {
                return rows.size();
            }

            @Override
            public Object getItem(int position) {
                return rows.get(position);
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public int getViewTypeCount() {
                return 2;
            }

            @Override
            public int getItemViewType(int position) {
                return rows.get(position).header ? 0 : 1;
            }

            @Override
            public boolean areAllItemsEnabled() {
                return false;
            }

            @Override
            public boolean isEnabled(int position) {
                return !rows.get(position).header;
            }

            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                final Row row = rows.get(position);
                final DeviceCalendars.CalendarInfo info = row.info;
                if (row.header) {
                    final View header = convertView != null ? convertView
                        : inflater.inflate(R.layout.calendar_picker_header, parent, false);
                    header.findViewById(R.id.picker_divider).setVisibility(row.first ? View.GONE : View.VISIBLE);
                    ((TextView) header.findViewById(R.id.picker_source)).setText(source(context, info.accountType));
                    final TextView accountName = header.findViewById(R.id.picker_account);
                    accountName.setText(info.accountName);
                    accountName.setVisibility(info.accountName.isEmpty() ? View.GONE : View.VISIBLE);
                    return header;
                }
                final View item = convertView != null ? convertView
                    : inflater.inflate(R.layout.calendar_picker_item, parent, false);
                final GradientDrawable dot = new GradientDrawable();
                dot.setShape(GradientDrawable.OVAL);
                dot.setColor(info.color == 0 ? 0xFF9E9E9E : (info.color | 0xFF000000));
                item.findViewById(R.id.picker_color).setBackground(dot);
                ((TextView) item.findViewById(R.id.picker_name)).setText(info.displayName);
                final TextView note = item.findViewById(R.id.picker_note);
                note.setText(R.string.picker_read_only);
                note.setVisibility(info.canWrite ? View.GONE : View.VISIBLE);
                item.findViewById(R.id.picker_check).setVisibility(
                    info.id == selectedId ? View.VISIBLE : View.INVISIBLE);
                return item;
            }
        };
    }
}
