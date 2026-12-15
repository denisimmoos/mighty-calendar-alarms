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
 * A settings row with a slider for a whole number, minus/plus buttons and a reset to the
 * default, like the alarm log's keep time. Subclasses say where the value is stored.
 */
public abstract class IntSliderPreference extends Preference {

    private SettingsPreferenceSliderLayoutBinding mBinding;
    private Runnable mOnChanged;

    protected IntSliderPreference(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    protected abstract int min();

    protected abstract int max();

    protected abstract int step();

    protected abstract int defaultValue();

    protected abstract int load();

    protected abstract void store(int value);

    /** @return the value as shown under the title */
    protected abstract String describe(int value);

    protected abstract int lessDescription();

    protected abstract int moreDescription();

    /** @return the value after a minus/plus tap, kept within the bounds */
    protected int clamp(int value) {
        return Math.max(min(), Math.min(max(), value));
    }

    /** Runs after a new value was stored and shown, before the "changed" callback. */
    protected void onSaved(int value) {
    }

    @Override
    public void onAttached() {
        super.onAttached();
        setSummary(describe(load()));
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
        slider.setValueFrom(Math.min(slider.getValueFrom(), min()));
        slider.setValueTo(Math.max(slider.getValueTo(), max()));
        slider.setValue(load());
        slider.setValueTo(max());
        slider.setValueFrom(min());
        slider.setStepSize(step());
        // Many steps would draw a row of dots.
        slider.setTickVisibilityMode(TickVisibilityMode.TICK_VISIBILITY_HIDDEN);

        mBinding.sliderMinusIcon.setImageDrawable(AppCompatResources.getDrawable(getContext(), R.drawable.ic_slider_remove));
        mBinding.sliderPlusIcon.setImageDrawable(AppCompatResources.getDrawable(getContext(), R.drawable.ic_slider_add));
        mBinding.sliderMinusIcon.setContentDescription(getContext().getString(lessDescription()));
        mBinding.sliderPlusIcon.setContentDescription(getContext().getString(moreDescription()));
        mBinding.sliderMinusIcon.setOnClickListener(v -> stepBy(-step()));
        mBinding.sliderPlusIcon.setOnClickListener(v -> stepBy(step()));

        mBinding.resetSliderValue.setTypeface(ThemeUtils.boldTypeface(
            SettingsDAO.getGeneralFont(DeskClockApplication.getDefaultSharedPreferences(getContext()))));
        mBinding.resetSliderValue.setOnClickListener(v -> {
            slider.setValue(defaultValue());
            save(defaultValue());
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

    private void stepBy(int delta) {
        final int value = clamp((int) mBinding.slider.getValue() + delta);
        mBinding.slider.setValue(value);
        save(value);
    }

    private void save(int value) {
        store(value);
        setSummary(describe(value));
        showValue(value);
        onSaved(value);
        if (mOnChanged != null) {
            mOnChanged.run();
        }
    }

    /** Runs after a new value was saved. */
    public void setOnChanged(@Nullable Runnable onChanged) {
        mOnChanged = onChanged;
    }

    /** While dragging: the value line and the buttons follow without rebinding the row. */
    private void showValue(int value) {
        mBinding.summary.setText(describe(value));
        updateButtons(value);
    }

    private void updateButtons(int value) {
        final Context context = getContext();
        ThemeUtils.updateSliderButtonEnabledState(context, mBinding.sliderMinusIcon, value > min());
        ThemeUtils.updateSliderButtonEnabledState(context, mBinding.sliderPlusIcon, value < max());

        final boolean canReset = value != defaultValue();
        mBinding.resetSliderValue.setEnabled(canReset);
        final int color = canReset
            ? MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, Color.BLACK)
            : ContextCompat.getColor(context, R.color.colorDisabled);
        mBinding.resetSliderValue.setTextColor(color);
        TextViewCompat.setCompoundDrawableTintList(mBinding.resetSliderValue, ColorStateList.valueOf(color));
    }
}
