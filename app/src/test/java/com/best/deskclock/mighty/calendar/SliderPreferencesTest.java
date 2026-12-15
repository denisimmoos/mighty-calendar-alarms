// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;

import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;
import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.databinding.SettingsPreferenceSliderLayoutBinding;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.function.IntSupplier;

/**
 * Pins what every settings slider row does: bounds, step, the stored value, the minus/plus
 * buttons, the reset to the default, the summary and the "changed" callback. Written before the
 * slider rows were merged into one base class (#95), so the merge keeps all of it.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class SliderPreferencesTest {

    private Context mContext;

    @Before
    public void setUp() {
        mContext = new ContextThemeWrapper(ApplicationProvider.getApplicationContext(), R.style.Theme_DeskClock);
    }

    @Test
    public void alarmLogKeepDays() {
        check(new CalendarAlarmLogKeepPreference(mContext, null),
            CalendarAlarmLog.MIN_KEEP_DAYS, CalendarAlarmLog.MAX_KEEP_DAYS, 1, CalendarAlarmLog.DEFAULT_KEEP_DAYS,
            () -> CalendarAlarmLog.getKeepDays(mContext),
            v -> CalendarAlarmLog.setKeepDays(mContext, v),
            v -> CalendarAlarmLog.describeDays(mContext, v),
            R.string.alarm_log_keep_shorter, R.string.alarm_log_keep_longer, true);
    }

    @Test
    public void deletedProfilesKeep() {
        check(new DeletedProfilesKeepPreference(mContext, null),
            DeletedProfiles.MIN_KEEP, DeletedProfiles.MAX_KEEP, 1, DeletedProfiles.DEFAULT_KEEP,
            () -> DeletedProfiles.getKeep(mContext),
            v -> DeletedProfiles.setKeep(mContext, v),
            v -> DeletedProfiles.describeKeep(mContext, v),
            R.string.deleted_profiles_keep_fewer, R.string.deleted_profiles_keep_more, true);
    }

    @Test
    public void calendarSyncInterval() {
        check(new CalendarSyncIntervalPreference(mContext, null),
            CalendarSyncInterval.MIN_MINUTES, CalendarSyncInterval.MAX_MINUTES, CalendarSyncInterval.STEP_MINUTES,
            CalendarSyncInterval.DEFAULT_MINUTES,
            () -> CalendarSyncInterval.getMinutes(mContext),
            v -> CalendarSyncInterval.setMinutes(mContext, v),
            v -> CalendarSyncInterval.describe(mContext, v),
            R.string.calendar_sync_interval_shorter, R.string.calendar_sync_interval_longer, false);
    }

    @Test
    public void finishedSeriesDays() {
        check(new FinishedSeriesDaysPreference(mContext, null),
            FinishedSeries.MIN_DAYS, FinishedSeries.MAX_DAYS, 1, FinishedSeries.DEFAULT_DAYS,
            () -> FinishedSeries.getDays(mContext),
            v -> FinishedSeries.setDays(mContext, v),
            v -> FinishedSeries.describe(mContext, v),
            R.string.finished_series_shorter, R.string.finished_series_longer, true);
    }

    @Test
    public void wifiSeenMinutes() {
        check(new WifiSeenMinutesPreference(mContext, null),
            WifiSeenWindow.MIN_MINUTES, WifiSeenWindow.MAX_MINUTES, WifiSeenWindow.STEP_MINUTES,
            WifiSeenWindow.DEFAULT_MINUTES,
            () -> WifiSeenWindow.getMinutes(mContext),
            v -> WifiSeenWindow.setMinutes(mContext, v),
            v -> WifiSeenWindow.describe(mContext, v),
            R.string.wifi_seen_shorter, R.string.wifi_seen_longer, true);
    }

    @Test
    public void deletedProfilesRefreshShowsTheSavedNumber() {
        final DeletedProfilesKeepPreference pref = new DeletedProfilesKeepPreference(mContext, null);
        DeletedProfiles.setKeep(mContext, 7);
        pref.refresh();
        assertEquals(DeletedProfiles.describeKeep(mContext, 7), pref.getSummary().toString());
    }

    private interface IntSetter {
        void set(int value);
    }

    private interface Describer {
        String describe(int value);
    }

    private void check(Preference pref, int min, int max, int step, int def, IntSupplier load, IntSetter store,
                       Describer describe, int lessText, int moreText, boolean hasCallback) {
        final int[] changed = {0};
        if (hasCallback) {
            setOnChanged(pref, () -> changed[0]++);
        }

        // Start one step above the minimum.
        store.set(min + step);
        final SettingsPreferenceSliderLayoutBinding b = bind(pref);

        assertEquals(min, (int) b.slider.getValueFrom());
        assertEquals(max, (int) b.slider.getValueTo());
        assertEquals(step, (int) b.slider.getStepSize());
        assertEquals(min + step, (int) b.slider.getValue());
        assertEquals(mContext.getString(lessText), b.sliderMinusIcon.getContentDescription());
        assertEquals(mContext.getString(moreText), b.sliderPlusIcon.getContentDescription());
        assertTrue(b.resetSliderValue.isEnabled());

        // Minus: down to the minimum, stored, summary follows, minus is off there.
        b.sliderMinusIcon.performClick();
        assertEquals(min, load.getAsInt());
        assertEquals(min, (int) b.slider.getValue());
        assertEquals(describe.describe(min), pref.getSummary().toString());
        assertEquals(describe.describe(min), ((TextView) b.summary).getText().toString());
        assertFalse(b.sliderMinusIcon.isEnabled());
        assertTrue(b.sliderPlusIcon.isEnabled());

        // Minus again at the minimum stays there.
        b.sliderMinusIcon.performClick();
        assertEquals(min, load.getAsInt());

        // Plus: one step up.
        b.sliderPlusIcon.performClick();
        assertEquals(min + step, load.getAsInt());

        // Reset: back to the default, reset is off then.
        b.resetSliderValue.performClick();
        assertEquals(def, load.getAsInt());
        assertEquals(def, (int) b.slider.getValue());
        assertEquals(describe.describe(def), pref.getSummary().toString());
        assertFalse(b.resetSliderValue.isEnabled());

        // At the maximum, plus is off and stays there.
        store.set(max);
        final SettingsPreferenceSliderLayoutBinding top = bind(pref);
        assertEquals(max, (int) top.slider.getValue());
        assertFalse(top.sliderPlusIcon.isEnabled());
        top.sliderPlusIcon.performClick();
        assertEquals(max, load.getAsInt());

        if (hasCallback) {
            // minus, minus at min, plus, reset, plus at max
            assertEquals(5, changed[0]);
        }
    }

    private static void setOnChanged(Preference pref, Runnable r) {
        if (pref instanceof CalendarAlarmLogKeepPreference p) {
            p.setOnChanged(r);
        } else if (pref instanceof DeletedProfilesKeepPreference p) {
            p.setOnChanged(r);
        } else if (pref instanceof IntSliderPreference p) {
            p.setOnChanged(r);
        }
    }

    private SettingsPreferenceSliderLayoutBinding bind(Preference pref) {
        final View row = LayoutInflater.from(mContext).inflate(R.layout.settings_preference_slider_layout, null);
        pref.onBindViewHolder(PreferenceViewHolder.createInstanceForTests(row));
        return SettingsPreferenceSliderLayoutBinding.bind(row);
    }
}
