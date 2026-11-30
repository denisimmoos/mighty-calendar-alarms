// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.settings;

import android.content.Context;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;
import androidx.preference.Preference;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.mighty.calendar.CalendarPicker;
import com.best.deskclock.mighty.calendar.DefaultCalendar;
import com.best.deskclock.mighty.calendar.DeviceCalendars;
import com.best.deskclock.uicomponents.toast.CustomToast;

import java.util.List;

/**
 * Settings > Calendars: how often the calendars are synced, the calendar new profiles and series
 * start with, and how long finished series stay in "Edit an existing series".
 */
public class CalendarsSettingsFragment extends ScreenFragment
    implements Preference.OnPreferenceClickListener {

    private Preference mDefaultCalendar;

    @Override
    protected String getFragmentTitle() {
        return getString(R.string.calendars_title);
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        addPreferencesFromResource(R.xml.settings_calendars);
        mDefaultCalendar = findPreference(DefaultCalendar.PREFERENCE_KEY);
        mDefaultCalendar.setOnPreferenceClickListener(this);
    }

    @Override
    public void onResume() {
        super.onResume();
        mDefaultCalendar.setSummary(DefaultCalendar.describe(requireContext()));
    }

    @Override
    public boolean onPreferenceClick(@NonNull Preference pref) {
        if (DefaultCalendar.PREFERENCE_KEY.equals(pref.getKey())) {
            chooseDefaultCalendar();
            return true;
        }
        return false;
    }

    /** The grouped calendar picker, with "None" to have no default. */
    @VisibleForTesting
    public void chooseDefaultCalendar() {
        final Context appContext = requireContext().getApplicationContext();
        AppExecutors.getDiskIO().execute(() -> {
            final List<DeviceCalendars.CalendarInfo> calendars = DeviceCalendars.getCalendars(appContext);
            AppExecutors.getMainThread().post(() -> {
                if (!isAdded()) {
                    return;
                }
                if (calendars.isEmpty()) {
                    CustomToast.showLong(requireContext(), getString(R.string.calendar_alarm_no_calendars));
                    return;
                }
                final DeviceCalendars.CalendarInfo current = DefaultCalendar.find(appContext, calendars);
                CalendarPicker.show(requireContext(), calendars, current == null ? -1 : current.id, false, info -> {
                    DefaultCalendar.set(appContext, info);
                    mDefaultCalendar.setSummary(DefaultCalendar.describe(appContext));
                }, R.string.default_calendar_title, () -> {
                    DefaultCalendar.set(appContext, null);
                    mDefaultCalendar.setSummary(DefaultCalendar.describe(appContext));
                });
            });
        });
    }
}
