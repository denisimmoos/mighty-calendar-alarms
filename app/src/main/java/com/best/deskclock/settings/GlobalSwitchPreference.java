// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.settings;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.PreferenceViewHolder;
import androidx.preference.SwitchPreferenceCompat;

/**
 * A switch row that also reacts to a long press (on the whole row, the switch included), like the
 * switch and the bell of a profile card: Settings > Quiet time.
 */
public class GlobalSwitchPreference extends SwitchPreferenceCompat {

    @Nullable
    private Runnable mOnLongPress;

    public GlobalSwitchPreference(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    /** Runs on a long press of the row or the switch. */
    public void setOnLongPress(@Nullable Runnable onLongPress) {
        mOnLongPress = onLongPress;
        notifyChanged();
    }

    @Override
    public void onBindViewHolder(@NonNull PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        final View.OnLongClickListener listener = mOnLongPress == null ? null : v -> {
            mOnLongPress.run();
            return true;
        };
        holder.itemView.setOnLongClickListener(listener);
        holder.itemView.setLongClickable(listener != null);
        // The switch itself takes no touches, so a tap or long press on it reaches the row.
    }
}
