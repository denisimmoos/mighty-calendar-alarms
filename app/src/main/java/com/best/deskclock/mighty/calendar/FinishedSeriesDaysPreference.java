// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.content.Context;
import android.util.AttributeSet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.best.deskclock.R;

/**
 * Settings slider for how many days finished series stay in "Edit an existing series", from 0
 * (none) to 365 days.
 */
public class FinishedSeriesDaysPreference extends IntSliderPreference {

    public FinishedSeriesDaysPreference(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected int min() {
        return FinishedSeries.MIN_DAYS;
    }

    @Override
    protected int max() {
        return FinishedSeries.MAX_DAYS;
    }

    @Override
    protected int step() {
        return 1;
    }

    @Override
    protected int defaultValue() {
        return FinishedSeries.DEFAULT_DAYS;
    }

    @Override
    protected int load() {
        return FinishedSeries.getDays(getContext());
    }

    @Override
    protected void store(int value) {
        FinishedSeries.setDays(getContext(), value);
    }

    @Override
    protected String describe(int value) {
        return FinishedSeries.describe(getContext(), value);
    }

    @Override
    protected int lessDescription() {
        return R.string.finished_series_shorter;
    }

    @Override
    protected int moreDescription() {
        return R.string.finished_series_longer;
    }
}
