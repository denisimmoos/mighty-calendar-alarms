// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.util.AttributeSet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.content.ContextCompat;
import androidx.core.widget.TextViewCompat;
import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.databinding.SettingsPreferenceSliderLayoutBinding;
import com.best.deskclock.utils.ThemeUtils;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.slider.Slider;
import com.google.android.material.slider.TickVisibilityMode;

/**
 * Settings slider for how often the app asks Android to fetch calendar changes made elsewhere
 * (for example by others in a shared calendar), from 5 minutes to 24 hours in 5-minute steps.
 * Uses the app's usual slider row; the battery hint below it gets stronger for short intervals.
 */
public class CalendarSyncIntervalPreference extends Preference {

    /** The battery hint on the same screen, updated with the slider. */
    static final String KEY_BATTERY_HINT = "key_calendar_sync_battery_hint";

    private SettingsPreferenceSliderLayoutBinding mBinding;

    public CalendarSyncIntervalPreference(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    public void onAttached() {
        super.onAttached();
        final int minutes = CalendarSyncInterval.getMinutes(getContext());
        setSummary(CalendarSyncInterval.describe(getContext(), minutes));
        updateBatteryHint(minutes);
    }

    @Override
    public void onBindViewHolder(@NonNull PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        if (holder.itemView.isInEditMode()) {
            return;
        }
        mBinding = SettingsPreferenceSliderLayoutBinding.bind(holder.itemView);
        holder.itemView.setClickable(false);

        final Slider slider = mBinding.slider;
        slider.clearOnChangeListeners();
        slider.clearOnSliderTouchListeners();
        // Widen first, so a recycled slider's old value never falls outside the bounds.
        slider.setStepSize(0);
        slider.setValueFrom(0);
        slider.setValueTo(Math.max(slider.getValueTo(), CalendarSyncInterval.MAX_MINUTES));
        slider.setValue(CalendarSyncInterval.getMinutes(getContext()));
        slider.setValueTo(CalendarSyncInterval.MAX_MINUTES);
        slider.setValueFrom(CalendarSyncInterval.MIN_MINUTES);
        slider.setStepSize(CalendarSyncInterval.STEP_MINUTES);
        // 287 steps would draw a row of dots.
        slider.setTickVisibilityMode(TickVisibilityMode.TICK_VISIBILITY_HIDDEN);

        mBinding.sliderMinusIcon.setImageDrawable(AppCompatResources.getDrawable(getContext(), R.drawable.ic_slider_remove));
        mBinding.sliderPlusIcon.setImageDrawable(AppCompatResources.getDrawable(getContext(), R.drawable.ic_slider_add));
        mBinding.sliderMinusIcon.setContentDescription(getContext().getString(R.string.calendar_sync_interval_shorter));
        mBinding.sliderPlusIcon.setContentDescription(getContext().getString(R.string.calendar_sync_interval_longer));
        mBinding.sliderMinusIcon.setOnClickListener(v -> step(-CalendarSyncInterval.STEP_MINUTES));
        mBinding.sliderPlusIcon.setOnClickListener(v -> step(CalendarSyncInterval.STEP_MINUTES));

        mBinding.resetSliderValue.setTypeface(ThemeUtils.boldTypeface(
            SettingsDAO.getGeneralFont(DeskClockApplication.getDefaultSharedPreferences(getContext()))));
        mBinding.resetSliderValue.setOnClickListener(v -> {
            slider.setValue(CalendarSyncInterval.DEFAULT_MINUTES);
            save(CalendarSyncInterval.DEFAULT_MINUTES);
        });

        slider.addOnChangeListener((s, value, fromUser) -> {
            if (fromUser) {
                showValue((int) value);
            }
        });
        slider.addOnSliderTouchListener(new Slider.OnSliderTouchListener() {
            @Override
            public void onStartTrackingTouch(@NonNull Slider s) {
            }

            @Override
            public void onStopTrackingTouch(@NonNull Slider s) {
                save((int) s.getValue());
            }
        });

        updateButtons((int) slider.getValue());
    }

    private void step(int delta) {
        final int minutes = CalendarSyncInterval.clamp((int) mBinding.slider.getValue() + delta);
        mBinding.slider.setValue(minutes);
        save(minutes);
    }

    private void save(int minutes) {
        CalendarSyncInterval.setMinutes(getContext(), minutes);
        setSummary(CalendarSyncInterval.describe(getContext(), minutes));
        showValue(minutes);
        updateBatteryHint(minutes);
    }

    /** While dragging: the value line and the buttons follow without rebinding the row. */
    private void showValue(int minutes) {
        mBinding.summary.setText(CalendarSyncInterval.describe(getContext(), minutes));
        updateButtons(minutes);
    }

    private void updateBatteryHint(int minutes) {
        final Preference hint = findPreferenceInHierarchy(KEY_BATTERY_HINT);
        if (hint != null) {
            hint.setSummary(minutes < CalendarSyncInterval.SHORT_MINUTES
                ? R.string.calendar_sync_interval_warning_short
                : R.string.calendar_sync_interval_warning);
        }
    }

    private void updateButtons(int minutes) {
        final Context context = getContext();
        ThemeUtils.updateSliderButtonEnabledState(context, mBinding.sliderMinusIcon,
            minutes > CalendarSyncInterval.MIN_MINUTES);
        ThemeUtils.updateSliderButtonEnabledState(context, mBinding.sliderPlusIcon,
            minutes < CalendarSyncInterval.MAX_MINUTES);

        final boolean canReset = minutes != CalendarSyncInterval.DEFAULT_MINUTES;
        mBinding.resetSliderValue.setEnabled(canReset);
        final int color = canReset
            ? MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, Color.BLACK)
            : ContextCompat.getColor(context, R.color.colorDisabled);
        mBinding.resetSliderValue.setTextColor(color);
        TextViewCompat.setCompoundDrawableTintList(mBinding.resetSliderValue, ColorStateList.valueOf(color));
    }
}
