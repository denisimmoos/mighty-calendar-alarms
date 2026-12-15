// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.content.Context;
import android.util.AttributeSet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.best.deskclock.R;

/**
 * Settings slider for how many deleted profiles are kept, from 1 to 100. The same slider row as
 * the alarm log's keep time.
 */
public class DeletedProfilesKeepPreference extends IntSliderPreference {

    public DeletedProfilesKeepPreference(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected int min() {
        return DeletedProfiles.MIN_KEEP;
    }

    @Override
    protected int max() {
        return DeletedProfiles.MAX_KEEP;
    }

    @Override
    protected int step() {
        return 1;
    }

    @Override
    protected int defaultValue() {
        return DeletedProfiles.DEFAULT_KEEP;
    }

    @Override
    protected int load() {
        return DeletedProfiles.getKeep(getContext());
    }

    @Override
    protected void store(int value) {
        DeletedProfiles.setKeep(getContext(), value);
    }

    @Override
    protected String describe(int value) {
        return DeletedProfiles.describeKeep(getContext(), value);
    }

    @Override
    protected int lessDescription() {
        return R.string.deleted_profiles_keep_fewer;
    }

    @Override
    protected int moreDescription() {
        return R.string.deleted_profiles_keep_more;
    }
}
