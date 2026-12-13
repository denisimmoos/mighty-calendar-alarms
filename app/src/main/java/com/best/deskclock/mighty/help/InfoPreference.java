// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.help;

import android.content.Context;
import android.util.AttributeSet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.Preference;

/**
 * A "Good to know" row: shows the first paragraph of its summary, a tap opens or closes the rest.
 */
public class InfoPreference extends Preference {

    private CharSequence mFull;
    private boolean mExpanded;

    public InfoPreference(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        mFull = super.getSummary();
        render();
    }

    @Override
    public void setSummary(@Nullable CharSequence summary) {
        mFull = summary;
        mExpanded = false;
        render();
    }

    /** The whole text, also the part that is hidden. */
    @Nullable
    public CharSequence getFullSummary() {
        return mFull;
    }

    public boolean isExpanded() {
        return mExpanded;
    }

    @Override
    protected void onClick() {
        if (InfoText.hasMore(mFull)) {
            mExpanded = !mExpanded;
            render();
        }
    }

    private void render() {
        setSelectable(InfoText.hasMore(mFull));
        super.setSummary(InfoText.build(getContext(), mFull, mExpanded));
    }
}
