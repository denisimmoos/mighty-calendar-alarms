// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.settings;

import android.content.Context;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.text.format.DateUtils;

import androidx.annotation.VisibleForTesting;
import androidx.preference.Preference;

import com.best.deskclock.R;
import com.best.deskclock.mighty.calendar.CalendarPauseSheet;
import com.best.deskclock.mighty.calendar.CalendarProfilePause;
import com.best.deskclock.mighty.calendar.MorningAgenda;
import com.google.android.material.timepicker.MaterialTimePicker;
import com.google.android.material.timepicker.TimeFormat;

import java.util.Calendar;

/**
 * Settings > Morning agenda: a quiet notification at a chosen time that lists the calendar
 * alarms of the day. On by default. A long press on the switch turns it off until a set time,
 * like the switch of a profile.
 */
public class MorningAgendaSettingsFragment extends ScreenFragment {

    private static final String TAG_TIME = "morning_agenda_time";

    private GlobalSwitchPreference mSwitchPref;
    private Preference mTimePref;
    private CalendarPauseSheet mSheet;
    /** Switches the row back on on screen when "Off until" ends while the screen is open. */
    private final android.os.Handler mHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable mRefresh = this::refresh;

    @Override
    protected String getFragmentTitle() {
        return getString(R.string.morning_agenda_title);
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        addPreferencesFromResource(R.xml.settings_morning_agenda);
        mSwitchPref = findPreference(MorningAgenda.KEY_ENABLED);
        mTimePref = findPreference("key_morning_agenda_time");
        mSwitchPref.setOnPreferenceChangeListener((pref, value) -> {
            MorningAgenda.setEnabled(requireContext(), (Boolean) value);
            refresh();
            return false;
        });
        mSwitchPref.setOnLongPress(() -> mSheet = CalendarPauseSheet.showAgenda(requireContext(),
            getParentFragmentManager(), this::refresh));
        mTimePref.setOnPreferenceClickListener(pref -> {
            pickTime();
            return true;
        });
        // Still open after a rotation: the picker sets the time again.
        if (getParentFragmentManager().findFragmentByTag(TAG_TIME) instanceof MaterialTimePicker picker) {
            listenTo(picker);
        }
        refresh();
    }

    @Override
    public void onResume() {
        super.onResume();
        refresh();
    }

    @Override
    public void onPause() {
        super.onPause();
        mHandler.removeCallbacks(mRefresh);
    }

    @VisibleForTesting
    public CalendarPauseSheet getSheet() {
        return mSheet;
    }

    /** The switch, its summary and the time from what is saved; an ended "Off until" shows as on. */
    @VisibleForTesting
    public void refresh() {
        final Context context = getContext();
        if (context == null || mSwitchPref == null) {
            return;
        }
        mHandler.removeCallbacks(mRefresh);
        final long now = System.currentTimeMillis();
        final boolean enabled = MorningAgenda.isEnabled(context);
        final boolean paused = enabled && MorningAgenda.isPaused(context, now);
        mSwitchPref.setChecked(enabled && !paused);
        if (paused) {
            final long end = MorningAgenda.getOffUntil(context);
            mSwitchPref.setSummary(context.getString(R.string.morning_agenda_paused_summary,
                CalendarProfilePause.formatEnd(context, end)));
            if (end - now < DateUtils.DAY_IN_MILLIS) {
                mHandler.postDelayed(mRefresh, Math.max(0, end - now) + 500);
            }
        } else {
            mSwitchPref.setSummary(enabled ? R.string.morning_agenda_enabled_summary
                : R.string.morning_agenda_off_summary);
        }
        mTimePref.setEnabled(enabled);
        final int minutes = MorningAgenda.getMinutes(context);
        final Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, minutes / 60);
        c.set(Calendar.MINUTE, minutes % 60);
        mTimePref.setSummary(DateFormat.getTimeFormat(context).format(c.getTime()));
    }

    private void pickTime() {
        final Context context = requireContext();
        final int minutes = MorningAgenda.getMinutes(context);
        final MaterialTimePicker picker = new MaterialTimePicker.Builder()
            .setTimeFormat(DateFormat.is24HourFormat(context) ? TimeFormat.CLOCK_24H : TimeFormat.CLOCK_12H)
            .setHour(minutes / 60)
            .setMinute(minutes % 60)
            .build();
        listenTo(picker);
        picker.show(getParentFragmentManager(), TAG_TIME);
    }

    private void listenTo(MaterialTimePicker picker) {
        picker.addOnPositiveButtonClickListener(v -> {
            MorningAgenda.setMinutes(requireContext(), picker.getHour() * 60 + picker.getMinute());
            refresh();
        });
    }
}
