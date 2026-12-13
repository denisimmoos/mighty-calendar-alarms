// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import android.content.Context;
import android.text.Editable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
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
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.tabs.TabLayout;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.List;
import java.util.function.Consumer;

/**
 * "Add app or shortcut" in the list editor: two tabs, the phone's apps and the shortcuts apps
 * offer, each with icon and name, A to Z, and one search field.
 */
final class TaskListAppPicker {

    private TaskListAppPicker() {
    }

    /**
     * @param apps   the apps with a launcher icon
     * @param makers the apps' shortcut makers; a pick opens the app to choose the spot
     */
    static void show(Context context, List<TaskListApps.App> apps, List<TaskListApps.App> makers,
                     Consumer<TaskListApps.App> onPick) {
        final float density = context.getResources().getDisplayMetrics().density;
        final int pad = Math.round(20 * density);
        final LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(pad, Math.round(8 * density), pad, 0);

        final TabLayout tabs = new TabLayout(context);
        tabs.addTab(tabs.newTab().setText(R.string.task_list_app_tab_apps));
        tabs.addTab(tabs.newTab().setText(R.string.task_list_app_tab_shortcuts));
        tabs.setTabMode(TabLayout.MODE_FIXED);
        tabs.setTabGravity(TabLayout.GRAVITY_FILL);
        content.addView(tabs);

        final TextInputLayout searchLayout = new TextInputLayout(context, null,
            com.google.android.material.R.attr.textInputOutlinedStyle);
        searchLayout.setHint(context.getString(R.string.task_list_app_search));
        final TextInputEditText search = new TextInputEditText(searchLayout.getContext());
        search.setSingleLine(true);
        searchLayout.addView(search);
        final LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        searchParams.topMargin = Math.round(8 * density);
        content.addView(searchLayout, searchParams);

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
        final Runnable refresh = () -> {
            final boolean shortcuts = tabs.getSelectedTabPosition() == 1;
            final CharSequence query = search.getText();
            adapter.setApps(TaskListApps.filter(shortcuts ? makers : apps, query == null ? "" : query.toString()));
            empty.setText(shortcuts ? R.string.task_list_shortcut_none : R.string.task_list_app_none);
            empty.setVisibility(adapter.getCount() == 0 ? View.VISIBLE : View.GONE);
            searchLayout.setHint(context.getString(shortcuts ? R.string.task_list_shortcut_search
                : R.string.task_list_app_search));
        };
        tabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                refresh.run();
            }

            @Override
            public void onTabUnselected(TabLayout.Tab tab) {
            }

            @Override
            public void onTabReselected(TabLayout.Tab tab) {
            }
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
                refresh.run();
            }
        });
        dialog.show();
    }

    /** One row per app: its icon and name; a shortcut maker also says what it offers. */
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
            if (app.detail().isEmpty()) {
                row.setText(app.label());
            } else {
                final SpannableStringBuilder text = new SpannableStringBuilder(app.label()).append('\n');
                final int start = text.length();
                text.append(app.detail());
                text.setSpan(new RelativeSizeSpan(0.8f), start, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                text.setSpan(new ForegroundColorSpan(MaterialColors.getColor(row,
                    com.google.android.material.R.attr.colorOnSurfaceVariant)), start, text.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                row.setText(text);
            }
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
