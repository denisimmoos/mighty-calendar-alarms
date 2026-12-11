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
 * Settings slider for how many deleted profiles are kept, from 1 to 100. The same slider row as
 * the alarm log's keep time.
 */
public class DeletedProfilesKeepPreference extends Preference {

    private SettingsPreferenceSliderLayoutBinding mBinding;

    public DeletedProfilesKeepPreference(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    public void onAttached() {
        super.onAttached();
        setSummary(DeletedProfiles.describeKeep(getContext(), DeletedProfiles.getKeep(getContext())));
    }

    /** Shows the saved number again, for example after a change was cancelled. */
    public void refresh() {
        setSummary(DeletedProfiles.describeKeep(getContext(), DeletedProfiles.getKeep(getContext())));
        notifyChanged();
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
        slider.setValueTo(Math.max(slider.getValueTo(), DeletedProfiles.MAX_KEEP));
        slider.setValue(DeletedProfiles.getKeep(getContext()));
        slider.setValueTo(DeletedProfiles.MAX_KEEP);
        slider.setValueFrom(DeletedProfiles.MIN_KEEP);
        slider.setStepSize(1);
        // 99 steps would draw a row of dots.
        slider.setTickVisibilityMode(TickVisibilityMode.TICK_VISIBILITY_HIDDEN);

        mBinding.sliderMinusIcon.setImageDrawable(AppCompatResources.getDrawable(getContext(), R.drawable.ic_slider_remove));
        mBinding.sliderPlusIcon.setImageDrawable(AppCompatResources.getDrawable(getContext(), R.drawable.ic_slider_add));
        mBinding.sliderMinusIcon.setContentDescription(getContext().getString(R.string.deleted_profiles_keep_fewer));
        mBinding.sliderPlusIcon.setContentDescription(getContext().getString(R.string.deleted_profiles_keep_more));
        mBinding.sliderMinusIcon.setOnClickListener(v -> step(-1));
        mBinding.sliderPlusIcon.setOnClickListener(v -> step(1));

        mBinding.resetSliderValue.setTypeface(ThemeUtils.boldTypeface(
            SettingsDAO.getGeneralFont(DeskClockApplication.getDefaultSharedPreferences(getContext()))));
        mBinding.resetSliderValue.setOnClickListener(v -> {
            slider.setValue(DeletedProfiles.DEFAULT_KEEP);
            save(DeletedProfiles.DEFAULT_KEEP);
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
        final int count = DeletedProfiles.clampKeep((int) mBinding.slider.getValue() + delta);
        mBinding.slider.setValue(count);
        save(count);
    }

    private void save(int count) {
        DeletedProfiles.setKeep(getContext(), count);
        setSummary(DeletedProfiles.describeKeep(getContext(), count));
        showValue(count);
        if (mOnChanged != null) {
            mOnChanged.run();
        }
    }

    /** Runs after a new number was saved, to remove the oldest deleted profiles over it. */
    public void setOnChanged(@Nullable Runnable onChanged) {
        mOnChanged = onChanged;
    }

    private Runnable mOnChanged;

    /** While dragging: the value line and the buttons follow without rebinding the row. */
    private void showValue(int count) {
        mBinding.summary.setText(DeletedProfiles.describeKeep(getContext(), count));
        updateButtons(count);
    }

    private void updateButtons(int count) {
        final Context context = getContext();
        ThemeUtils.updateSliderButtonEnabledState(context, mBinding.sliderMinusIcon,
            count > DeletedProfiles.MIN_KEEP);
        ThemeUtils.updateSliderButtonEnabledState(context, mBinding.sliderPlusIcon,
            count < DeletedProfiles.MAX_KEEP);

        final boolean canReset = count != DeletedProfiles.DEFAULT_KEEP;
        mBinding.resetSliderValue.setEnabled(canReset);
        final int color = canReset
            ? MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, Color.BLACK)
            : ContextCompat.getColor(context, R.color.colorDisabled);
        mBinding.resetSliderValue.setTextColor(color);
        TextViewCompat.setCompoundDrawableTintList(mBinding.resetSliderValue, ColorStateList.valueOf(color));
    }
}
