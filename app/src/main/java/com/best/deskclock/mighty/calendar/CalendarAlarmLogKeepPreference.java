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
 * Settings slider for how many days the alarm log keeps its entries, from 1 to 365 days.
 * Uses the app's usual slider row, like the calendar sync interval.
 */
public class CalendarAlarmLogKeepPreference extends Preference {

    private SettingsPreferenceSliderLayoutBinding mBinding;

    public CalendarAlarmLogKeepPreference(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    public void onAttached() {
        super.onAttached();
        setSummary(CalendarAlarmLog.describeDays(getContext(), CalendarAlarmLog.getKeepDays(getContext())));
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
        slider.setValueTo(Math.max(slider.getValueTo(), CalendarAlarmLog.MAX_KEEP_DAYS));
        slider.setValue(CalendarAlarmLog.getKeepDays(getContext()));
        slider.setValueTo(CalendarAlarmLog.MAX_KEEP_DAYS);
        slider.setValueFrom(CalendarAlarmLog.MIN_KEEP_DAYS);
        slider.setStepSize(1);
        // 364 steps would draw a row of dots.
        slider.setTickVisibilityMode(TickVisibilityMode.TICK_VISIBILITY_HIDDEN);

        mBinding.sliderMinusIcon.setImageDrawable(AppCompatResources.getDrawable(getContext(), R.drawable.ic_slider_remove));
        mBinding.sliderPlusIcon.setImageDrawable(AppCompatResources.getDrawable(getContext(), R.drawable.ic_slider_add));
        mBinding.sliderMinusIcon.setContentDescription(getContext().getString(R.string.alarm_log_keep_shorter));
        mBinding.sliderPlusIcon.setContentDescription(getContext().getString(R.string.alarm_log_keep_longer));
        mBinding.sliderMinusIcon.setOnClickListener(v -> step(-1));
        mBinding.sliderPlusIcon.setOnClickListener(v -> step(1));

        mBinding.resetSliderValue.setTypeface(ThemeUtils.boldTypeface(
            SettingsDAO.getGeneralFont(DeskClockApplication.getDefaultSharedPreferences(getContext()))));
        mBinding.resetSliderValue.setOnClickListener(v -> {
            slider.setValue(CalendarAlarmLog.DEFAULT_KEEP_DAYS);
            save(CalendarAlarmLog.DEFAULT_KEEP_DAYS);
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
        final int days = CalendarAlarmLog.clampKeepDays((int) mBinding.slider.getValue() + delta);
        mBinding.slider.setValue(days);
        save(days);
    }

    private void save(int days) {
        CalendarAlarmLog.setKeepDays(getContext(), days);
        setSummary(CalendarAlarmLog.describeDays(getContext(), days));
        showValue(days);
        if (mOnChanged != null) {
            mOnChanged.run();
        }
    }

    /** Runs after a new keep time was saved, for example to show the shorter list. */
    public void setOnChanged(@Nullable Runnable onChanged) {
        mOnChanged = onChanged;
    }

    private Runnable mOnChanged;

    /** While dragging: the value line and the buttons follow without rebinding the row. */
    private void showValue(int days) {
        mBinding.summary.setText(CalendarAlarmLog.describeDays(getContext(), days));
        updateButtons(days);
    }

    private void updateButtons(int days) {
        final Context context = getContext();
        ThemeUtils.updateSliderButtonEnabledState(context, mBinding.sliderMinusIcon,
            days > CalendarAlarmLog.MIN_KEEP_DAYS);
        ThemeUtils.updateSliderButtonEnabledState(context, mBinding.sliderPlusIcon,
            days < CalendarAlarmLog.MAX_KEEP_DAYS);

        final boolean canReset = days != CalendarAlarmLog.DEFAULT_KEEP_DAYS;
        mBinding.resetSliderValue.setEnabled(canReset);
        final int color = canReset
            ? MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, Color.BLACK)
            : ContextCompat.getColor(context, R.color.colorDisabled);
        mBinding.resetSliderValue.setTextColor(color);
        TextViewCompat.setCompoundDrawableTintList(mBinding.resetSliderValue, ColorStateList.valueOf(color));
    }
}
