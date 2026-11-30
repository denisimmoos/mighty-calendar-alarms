// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.settings;

import android.content.Context;
import android.database.ContentObserver;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.mighty.calendar.CalendarAlarmLog;
import com.best.deskclock.mighty.calendar.CalendarAlarmLogKeepPreference;
import com.best.deskclock.mighty.calendar.CalendarLogEventOpener;
import com.best.deskclock.mighty.calendar.CalendarProfileEventsActivity;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.provider.EventLogStore;

import java.util.List;
import java.util.Map;

/**
 * Settings screen of the alarm log: the device statistics, how long entries are kept, and all
 * entries of all profiles, newest first. Tapping an entry of an existing profile opens that
 * profile with its history.
 */
public class AlarmLogFragment extends ScreenFragment {

    private static final String KEY_ENTRIES = "key_alarm_log_entries";

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final Runnable mReload = this::reload;
    private final ContentObserver mObserver = new ContentObserver(mHandler) {
        @Override
        public void onChange(boolean selfChange) {
            mHandler.removeCallbacks(mReload);
            mHandler.postDelayed(mReload, 300);
        }
    };

    @Override
    protected String getFragmentTitle() {
        return getString(R.string.alarm_log_title);
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        addPreferencesFromResource(R.xml.settings_alarm_log);

        final Preference stats = findPreference(PreferencesKeys.KEY_MIGHTY_DEVICE_STATS);
        if (stats != null) {
            stats.setOnPreferenceClickListener(pref -> {
                MightySettingsRows.showDeviceStatsDialog(requireContext(), pref);
                return true;
            });
        }

        final CalendarAlarmLogKeepPreference keep = findPreference(CalendarAlarmLog.KEY_KEEP_DAYS);
        if (keep != null) {
            keep.setOnChanged(() -> {
                mHandler.removeCallbacks(mReload);
                mHandler.postDelayed(mReload, 300);
            });
        }
    }

    @Override
    public void onStart() {
        super.onStart();
        requireContext().getContentResolver().registerContentObserver(
            EventLogStore.CONTENT_URI, true, mObserver);
    }

    @Override
    public void onResume() {
        super.onResume();
        MightySettingsRows.updateDeviceStatsSummary(requireContext(),
            findPreference(PreferencesKeys.KEY_MIGHTY_DEVICE_STATS));
        reload();
    }

    @Override
    public void onStop() {
        requireContext().getContentResolver().unregisterContentObserver(mObserver);
        mHandler.removeCallbacks(mReload);
        super.onStop();
    }

    private void reload() {
        final Context appContext = requireContext().getApplicationContext();
        AppExecutors.getDiskIO().execute(() -> {
            final List<CalendarAlarmLog.Entry> entries =
                CalendarAlarmLog.getEntries(appContext, CalendarProfile.INVALID_ID);
            final Map<Long, String> names = CalendarAlarmLog.currentProfileNames(appContext.getContentResolver());
            AppExecutors.getMainThread().post(() -> show(entries, names));
        });
    }

    private void show(List<CalendarAlarmLog.Entry> entries, Map<Long, String> names) {
        if (!isAdded()) {
            return;
        }
        final PreferenceCategory category = findPreference(KEY_ENTRIES);
        if (category == null) {
            return;
        }
        final Context context = requireContext();
        category.removeAll();
        if (entries.isEmpty()) {
            final Preference empty = newRow(context);
            empty.setTitle(R.string.alarm_log_empty_title);
            empty.setSummary(R.string.alarm_log_empty);
            empty.setSelectable(false);
            category.addPreference(empty);
            return;
        }
        for (CalendarAlarmLog.Entry entry : entries) {
            final Preference row = newRow(context);
            row.setTitle(CalendarAlarmLog.title(context, entry));
            final String line = CalendarAlarmLog.describeLine(context, entry, names, true);
            if (CalendarAlarmLog.isProblem(entry)) {
                // Like in a profile's history: alarms that did not ring or were not answered stand out.
                final android.text.SpannableString red = new android.text.SpannableString(line);
                red.setSpan(new android.text.style.ForegroundColorSpan(com.google.android.material.color.MaterialColors
                        .getColor(context, androidx.appcompat.R.attr.colorError, android.graphics.Color.RED)),
                    0, line.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                row.setSummary(red);
            } else {
                row.setSummary(line);
            }
            final long profileId = entry.profileId;
            if (CalendarLogEventOpener.canOpen(entry)) {
                // Opens the calendar entry of that occurrence, whatever happened to the alarm.
                row.setOnPreferenceClickListener(pref -> {
                    CalendarLogEventOpener.open(context, entry);
                    return true;
                });
            } else if (names.containsKey(profileId)) {
                row.setOnPreferenceClickListener(pref -> {
                    startActivity(CalendarProfileEventsActivity.createHistoryIntent(context, profileId));
                    return true;
                });
            } else {
                row.setSelectable(false);
            }
            category.addPreference(row);
        }
    }

    private static Preference newRow(Context context) {
        final Preference row = new Preference(context);
        row.setLayoutResource(R.layout.settings_preference_layout);
        row.setIconSpaceReserved(false);
        row.setSingleLineTitle(false);
        row.setPersistent(false);
        return row;
    }
}
