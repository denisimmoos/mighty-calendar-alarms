// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.content.Context;
import android.util.AttributeSet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.best.deskclock.R;

/**
 * Settings slider for how long a Wi-Fi network counts as in range after it was last seen.
 */
public class WifiSeenMinutesPreference extends IntSliderPreference {

    public WifiSeenMinutesPreference(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected int min() {
        return WifiSeenWindow.MIN_MINUTES;
    }

    @Override
    protected int max() {
        return WifiSeenWindow.MAX_MINUTES;
    }

    @Override
    protected int step() {
        return WifiSeenWindow.STEP_MINUTES;
    }

    @Override
    protected int defaultValue() {
        return WifiSeenWindow.DEFAULT_MINUTES;
    }

    @Override
    protected int load() {
        return WifiSeenWindow.getMinutes(getContext());
    }

    @Override
    protected void store(int value) {
        WifiSeenWindow.setMinutes(getContext(), value);
    }

    @Override
    protected String describe(int value) {
        return WifiSeenWindow.describe(getContext(), value);
    }

    @Override
    protected int lessDescription() {
        return R.string.wifi_seen_shorter;
    }

    @Override
    protected int moreDescription() {
        return R.string.wifi_seen_longer;
    }
}
