// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.settings;

import static com.best.deskclock.settings.PreferencesKeys.KEY_ANALOG_WIDGET_CUSTOMIZATION;
import static com.best.deskclock.settings.PreferencesKeys.KEY_DIGITAL_WIDGET_CUSTOMIZATION;
import static com.best.deskclock.settings.PreferencesKeys.KEY_NEXT_ALARM_WIDGET_CUSTOMIZATION;
import static com.best.deskclock.settings.PreferencesKeys.KEY_VERTICAL_WIDGET_CUSTOMIZATION;

import android.content.Context;
import android.os.Bundle;
import android.text.format.DateUtils;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;
import androidx.preference.Preference;

import com.best.deskclock.R;
import com.best.deskclock.mighty.calendar.CalendarPauseSheet;
import com.best.deskclock.mighty.calendar.CalendarProfilePause;
import com.best.deskclock.mighty.calendar.WidgetStats;
import com.best.deskclock.uicomponents.toast.CustomToast;

public class WidgetSettingsFragment extends ScreenFragment implements Preference.OnPreferenceClickListener {

    Preference mAnalogWidgetCustomizationPref;
    Preference mDigitalWidgetCustomizationPref;
    Preference mVerticalWidgetCustomizationPref;
    Preference mNextAlarmWidgetCustomizationPref;
    /** Statistics when empty (#113): tap switches, long press "Off until". */
    private GlobalSwitchPreference mStatsPref;
    private CalendarPauseSheet mSheet;
    /** Shows the switch on again when its "Off until" ends while the screen is open. */
    private final android.os.Handler mHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable mRefresh = this::refreshStats;

    @Override
    protected String getFragmentTitle() {
        return getString(R.string.widgets_settings);
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        addPreferencesFromResource(R.xml.settings_widgets);

        mAnalogWidgetCustomizationPref = findPreference(KEY_ANALOG_WIDGET_CUSTOMIZATION);
        mDigitalWidgetCustomizationPref = findPreference(KEY_DIGITAL_WIDGET_CUSTOMIZATION);
        mVerticalWidgetCustomizationPref = findPreference(KEY_VERTICAL_WIDGET_CUSTOMIZATION);
        mNextAlarmWidgetCustomizationPref = findPreference(KEY_NEXT_ALARM_WIDGET_CUSTOMIZATION);
        mStatsPref = findPreference(WidgetStats.KEY_ENABLED);

        setupPreferences();
        mStatsPref.setOnPreferenceChangeListener((pref, value) -> {
            WidgetStats.setEnabled(requireContext(), (Boolean) value);
            refreshStats();
            return false;
        });
        mStatsPref.setOnLongPress(() -> mSheet = CalendarPauseSheet.showWidgetStats(requireContext(),
            getParentFragmentManager(), end -> {
                final Context context = requireContext();
                WidgetStats.offUntil(context, end);
                CustomToast.show(context, context.getString(R.string.widget_stats_off_done,
                    CalendarProfilePause.formatEnd(context, end)));
                refreshStats();
            }));
        refreshStats();
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshStats();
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

    /** The statistics switch and its summary from what is saved; an ended "Off until" shows as on. */
    @VisibleForTesting
    public void refreshStats() {
        final Context context = getContext();
        if (context == null || mStatsPref == null) {
            return;
        }
        mHandler.removeCallbacks(mRefresh);
        final long now = System.currentTimeMillis();
        final boolean enabled = WidgetStats.isEnabled(context);
        final boolean paused = enabled && WidgetStats.isPaused(context, now);
        mStatsPref.setChecked(enabled && !paused);
        if (paused) {
            final long end = WidgetStats.getOffUntil(context);
            mStatsPref.setSummary(context.getString(R.string.widget_stats_paused_summary,
                CalendarProfilePause.formatEnd(context, end)));
            if (end - now < DateUtils.DAY_IN_MILLIS) {
                mHandler.postDelayed(mRefresh, Math.max(0, end - now) + 500);
            }
        } else {
            mStatsPref.setSummary(enabled ? R.string.widget_stats_enabled_summary : R.string.widget_stats_off_summary);
        }
    }

    @Override
    public void onDestroy() {
        nullifyPreferenceListeners(mAnalogWidgetCustomizationPref, mDigitalWidgetCustomizationPref, mVerticalWidgetCustomizationPref,
            mNextAlarmWidgetCustomizationPref);
        mHandler.removeCallbacks(mRefresh);
        mStatsPref = null;

        nullifyAllPrefs();

        super.onDestroy();
    }

    @Override
    public boolean onPreferenceClick(@NonNull Preference pref) {
        switch (pref.getKey()) {
            case KEY_ANALOG_WIDGET_CUSTOMIZATION -> animateAndShowFragment(new AppWidgetAnalogSettingsFragment());

            case KEY_DIGITAL_WIDGET_CUSTOMIZATION -> animateAndShowFragment(new AppWidgetDigitalSettingsFragment());

            case KEY_VERTICAL_WIDGET_CUSTOMIZATION -> animateAndShowFragment(new AppWidgetVerticalSettingsFragment());

            case KEY_NEXT_ALARM_WIDGET_CUSTOMIZATION -> animateAndShowFragment(new AppWidgetNextAlarmSettingsFragment());
        }

        return true;
    }

    private void setupPreferences() {
        mAnalogWidgetCustomizationPref.setOnPreferenceClickListener(this);

        mDigitalWidgetCustomizationPref.setOnPreferenceClickListener(this);

        mVerticalWidgetCustomizationPref.setOnPreferenceClickListener(this);

        mNextAlarmWidgetCustomizationPref.setOnPreferenceClickListener(this);
    }

    private void nullifyAllPrefs() {
        mAnalogWidgetCustomizationPref = null;
        mDigitalWidgetCustomizationPref = null;
        mVerticalWidgetCustomizationPref = null;
        mNextAlarmWidgetCustomizationPref = null;
    }

}
