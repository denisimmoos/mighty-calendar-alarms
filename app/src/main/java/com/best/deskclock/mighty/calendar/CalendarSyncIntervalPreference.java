// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.util.AttributeSet;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.content.ContextCompat;
import androidx.core.widget.TextViewCompat;
import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import com.best.deskclock.R;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.databinding.SettingsPreferenceCalendarSyncLayoutBinding;
import com.best.deskclock.utils.ThemeUtils;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.slider.Slider;

/**
 * Settings slider for how often the app asks Android to fetch calendar changes made elsewhere
 * (for example by others in a shared calendar), from 5 minutes to 24 hours in 5-minute steps.
 * Shows a battery warning and when such frequent syncing is needed.
 */
public class CalendarSyncIntervalPreference extends Preference {

    private SettingsPreferenceCalendarSyncLayoutBinding mBinding;

    public CalendarSyncIntervalPreference(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setLayoutResource(R.layout.settings_preference_calendar_sync_layout);
    }

    @Override
    public void onBindViewHolder(@NonNull PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        if (holder.itemView.isInEditMode()) {
            return;
        }
        mBinding = SettingsPreferenceCalendarSyncLayoutBinding.bind(holder.itemView);
        holder.itemView.setClickable(false);

        final Slider slider = mBinding.slider;
        slider.clearOnChangeListeners();
        slider.clearOnSliderTouchListeners();
        // Widen first, so a recycled slider's old value never falls outside the bounds.
        slider.setValueFrom(0);
        slider.setValueTo(CalendarSyncInterval.MAX_MINUTES);
        slider.setStepSize(0);
        slider.setValue(CalendarSyncInterval.getMinutes(getContext()));
        slider.setValueFrom(CalendarSyncInterval.MIN_MINUTES);
        slider.setStepSize(CalendarSyncInterval.STEP_MINUTES);
        // 287 steps would draw a row of dots.
        slider.setTickVisible(false);

        mBinding.sliderMinusIcon.setImageDrawable(AppCompatResources.getDrawable(getContext(), R.drawable.ic_slider_remove));
        mBinding.sliderPlusIcon.setImageDrawable(AppCompatResources.getDrawable(getContext(), R.drawable.ic_slider_add));
        mBinding.sliderMinusIcon.setContentDescription(getContext().getString(R.string.calendar_sync_interval_shorter));
        mBinding.sliderPlusIcon.setContentDescription(getContext().getString(R.string.calendar_sync_interval_longer));
        mBinding.sliderMinusIcon.setOnClickListener(v -> step(-CalendarSyncInterval.STEP_MINUTES));
        mBinding.sliderPlusIcon.setOnClickListener(v -> step(CalendarSyncInterval.STEP_MINUTES));

        mBinding.resetSliderValue.setTypeface(ThemeUtils.boldTypeface(
            SettingsDAO.getGeneralFont(com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences(getContext()))));
        mBinding.resetSliderValue.setOnClickListener(v -> {
            slider.setValue(CalendarSyncInterval.DEFAULT_MINUTES);
            save(CalendarSyncInterval.DEFAULT_MINUTES);
        });

        slider.addOnChangeListener((s, value, fromUser) -> {
            if (fromUser) {
                updateTexts((int) value);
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

        updateTexts((int) slider.getValue());
    }

    private void step(int delta) {
        final int minutes = CalendarSyncInterval.clamp((int) mBinding.slider.getValue() + delta);
        mBinding.slider.setValue(minutes);
        save(minutes);
    }

    private void save(int minutes) {
        CalendarSyncInterval.setMinutes(getContext(), minutes);
        updateTexts(minutes);
    }

    private void updateTexts(int minutes) {
        final Context context = getContext();
        final TextView summary = mBinding.getRoot().findViewById(android.R.id.summary);
        summary.setText(CalendarSyncInterval.describe(context, minutes));
        // The preference has no summary of its own, so Android hides this line: show it.
        summary.setVisibility(android.view.View.VISIBLE);
        mBinding.syncWarning.setText(context.getString(minutes < CalendarSyncInterval.SHORT_MINUTES
            ? R.string.calendar_sync_interval_warning_short
            : R.string.calendar_sync_interval_warning));
        mBinding.syncInfo.setText(R.string.calendar_sync_interval_info);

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
