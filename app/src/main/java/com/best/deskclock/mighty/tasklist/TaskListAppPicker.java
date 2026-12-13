// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import android.content.Context;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.best.deskclock.R;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.List;
import java.util.function.Consumer;

/** "Add app" in the list editor: the phone's apps with icon and name, A to Z, with a search field. */
final class TaskListAppPicker {

    private TaskListAppPicker() {
    }

    static void show(Context context, List<TaskListApps.App> apps, Consumer<TaskListApps.App> onPick) {
        final float density = context.getResources().getDisplayMetrics().density;
        final int pad = Math.round(20 * density);
        final LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(pad, Math.round(8 * density), pad, 0);

        final TextInputLayout searchLayout = new TextInputLayout(context, null,
            com.google.android.material.R.attr.textInputOutlinedStyle);
        searchLayout.setHint(context.getString(R.string.task_list_app_search));
        final TextInputEditText search = new TextInputEditText(searchLayout.getContext());
        search.setSingleLine(true);
        searchLayout.addView(search);
        content.addView(searchLayout);

        final TextView empty = new TextView(context);
        empty.setText(R.string.task_list_app_none);
        empty.setPadding(0, pad, 0, pad);
        empty.setGravity(Gravity.CENTER);
        empty.setVisibility(apps.isEmpty() ? View.VISIBLE : View.GONE);
        content.addView(empty);

        final ListView list = new ListView(context);
        final Adapter adapter = new Adapter(context, apps);
        list.setAdapter(adapter);
        list.setDivider(null);
        content.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            Math.round(380 * density)));

        final AlertDialog dialog = new MaterialAlertDialogBuilder(context)
            .setTitle(R.string.task_list_add_app)
            .setView(content)
            .setNegativeButton(android.R.string.cancel, null)
            .create();
        list.setOnItemClickListener((parent, view, position, id) -> {
            dialog.dismiss();
            onPick.accept(adapter.getItem(position));
        });
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                adapter.setApps(TaskListApps.filter(apps, s.toString()));
                empty.setVisibility(adapter.getCount() == 0 ? View.VISIBLE : View.GONE);
            }
        });
        dialog.show();
    }

    /** One row per app: its icon and name. */
    private static final class Adapter extends BaseAdapter {

        private final Context mContext;
        private List<TaskListApps.App> mApps;

        Adapter(Context context, List<TaskListApps.App> apps) {
            mContext = context;
            mApps = apps;
        }

        void setApps(List<TaskListApps.App> apps) {
            mApps = apps;
            notifyDataSetChanged();
        }

        @Override
        public int getCount() {
            return mApps.size();
        }

        @Override
        public TaskListApps.App getItem(int position) {
            return mApps.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            final float density = mContext.getResources().getDisplayMetrics().density;
            final TextView row = convertView instanceof TextView ? (TextView) convertView : new TextView(mContext);
            final TaskListApps.App app = getItem(position);
            row.setText(app.label());
            row.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinHeight(Math.round(52 * density));
            row.setCompoundDrawablePadding(Math.round(16 * density));
            if (app.icon() != null) {
                final int size = Math.round(36 * density);
                app.icon().setBounds(0, 0, size, size);
                row.setCompoundDrawablesRelative(app.icon(), null, null, null);
            } else {
                row.setCompoundDrawablesRelative(null, null, null, null);
            }
            return row;
        }
    }
}
