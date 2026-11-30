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

/**
 * Settings slider for how many days finished series stay in "Edit an existing series", from 0
 * (none) to 365 days. The same row as the alarm log's keep time.
 */
public class FinishedSeriesDaysPreference extends Preference {

    private SettingsPreferenceSliderLayoutBinding mBinding;

    public FinishedSeriesDaysPreference(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    public void onAttached() {
        super.onAttached();
        setSummary(FinishedSeries.describe(getContext(), FinishedSeries.getDays(getContext())));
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
        slider.setValueTo(Math.max(slider.getValueTo(), FinishedSeries.MAX_DAYS));
        slider.setValue(FinishedSeries.getDays(getContext()));
        slider.setValueTo(FinishedSeries.MAX_DAYS);
        slider.setValueFrom(FinishedSeries.MIN_DAYS);
        slider.setStepSize(1);
        // 365 steps would draw a row of dots.
        slider.setTickVisible(false);

        mBinding.sliderMinusIcon.setImageDrawable(AppCompatResources.getDrawable(getContext(), R.drawable.ic_slider_remove));
        mBinding.sliderPlusIcon.setImageDrawable(AppCompatResources.getDrawable(getContext(), R.drawable.ic_slider_add));
        mBinding.sliderMinusIcon.setContentDescription(getContext().getString(R.string.finished_series_shorter));
        mBinding.sliderPlusIcon.setContentDescription(getContext().getString(R.string.finished_series_longer));
        mBinding.sliderMinusIcon.setOnClickListener(v -> step(-1));
        mBinding.sliderPlusIcon.setOnClickListener(v -> step(1));

        mBinding.resetSliderValue.setTypeface(ThemeUtils.boldTypeface(
            SettingsDAO.getGeneralFont(DeskClockApplication.getDefaultSharedPreferences(getContext()))));
        mBinding.resetSliderValue.setOnClickListener(v -> {
            slider.setValue(FinishedSeries.DEFAULT_DAYS);
            save(FinishedSeries.DEFAULT_DAYS);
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
        final int days = FinishedSeries.clamp((int) mBinding.slider.getValue() + delta);
        mBinding.slider.setValue(days);
        save(days);
    }

    private void save(int days) {
        FinishedSeries.setDays(getContext(), days);
        setSummary(FinishedSeries.describe(getContext(), days));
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
        mBinding.summary.setText(FinishedSeries.describe(getContext(), days));
        updateButtons(days);
    }

    private void updateButtons(int days) {
        final Context context = getContext();
        ThemeUtils.updateSliderButtonEnabledState(context, mBinding.sliderMinusIcon,
            days > FinishedSeries.MIN_DAYS);
        ThemeUtils.updateSliderButtonEnabledState(context, mBinding.sliderPlusIcon,
            days < FinishedSeries.MAX_DAYS);

        final boolean canReset = days != FinishedSeries.DEFAULT_DAYS;
        mBinding.resetSliderValue.setEnabled(canReset);
        final int color = canReset
            ? MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, Color.BLACK)
            : ContextCompat.getColor(context, R.color.colorDisabled);
        mBinding.resetSliderValue.setTextColor(color);
        TextViewCompat.setCompoundDrawableTintList(mBinding.resetSliderValue, ColorStateList.valueOf(color));
    }
}
