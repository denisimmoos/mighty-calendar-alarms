// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.settings;

import android.content.Context;
import android.os.Bundle;
import android.text.format.DateFormat;

import androidx.preference.Preference;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;
import com.google.android.material.timepicker.MaterialTimePicker;
import com.google.android.material.timepicker.TimeFormat;

import java.util.Calendar;

/**
 * Settings > Morning agenda: a quiet notification at a chosen time that lists the calendar
 * alarms of the day. On by default.
 */
public class MorningAgendaSettingsFragment extends ScreenFragment {

    public static final String KEY_ENABLED = "key_morning_agenda_enabled";
    /** Minutes after midnight. */
    public static final String KEY_MINUTES = "key_morning_agenda_minutes";
    public static final int DEFAULT_MINUTES = 7 * 60;

    private Preference mTimePref;

    @Override
    protected String getFragmentTitle() {
        return getString(R.string.morning_agenda_title);
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        addPreferencesFromResource(R.xml.settings_morning_agenda);
        mTimePref = findPreference("key_morning_agenda_time");
        mTimePref.setOnPreferenceClickListener(pref -> {
            pickTime();
            return true;
        });
        updateTime();
    }

    public static int getMinutes(Context context) {
        return DeskClockApplication.getDefaultSharedPreferences(context).getInt(KEY_MINUTES, DEFAULT_MINUTES);
    }

    private void pickTime() {
        final Context context = requireContext();
        final int minutes = getMinutes(context);
        final MaterialTimePicker picker = new MaterialTimePicker.Builder()
            .setTimeFormat(DateFormat.is24HourFormat(context) ? TimeFormat.CLOCK_24H : TimeFormat.CLOCK_12H)
            .setHour(minutes / 60)
            .setMinute(minutes % 60)
            .build();
        picker.addOnPositiveButtonClickListener(v -> {
            DeskClockApplication.getDefaultSharedPreferences(context).edit()
                .putInt(KEY_MINUTES, picker.getHour() * 60 + picker.getMinute()).apply();
            updateTime();
        });
        picker.show(getParentFragmentManager(), "morning_agenda_time");
    }

    private void updateTime() {
        final Context context = requireContext();
        final int minutes = getMinutes(context);
        final Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, minutes / 60);
        c.set(Calendar.MINUTE, minutes % 60);
        mTimePref.setSummary(DateFormat.getTimeFormat(context).format(c.getTime()));
    }
}
