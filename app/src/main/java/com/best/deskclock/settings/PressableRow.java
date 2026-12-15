// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.settings;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.PreferenceViewHolder;

import com.best.deskclock.R;

import java.util.function.Consumer;

/** The rows of Settings > Task lists and Settings > Deleted profiles: long press and tap. */
final class PressableRow {

    private PressableRow() {
    }

    /**
     * A long press hands the row's card to {@code onPress} (to show the bubbles there), a tap runs
     * {@code onTap}. Without {@code onPress} (the placeholder of an empty list) the row reacts to
     * neither.
     *
     * @return whether the row reacts to presses
     */
    static boolean bind(@NonNull PreferenceViewHolder holder, @Nullable Consumer<View> onPress,
            @Nullable Runnable onTap) {
        if (onPress == null) {
            holder.itemView.setOnLongClickListener(null);
            holder.itemView.setLongClickable(false);
            return false;
        }
        final View card = holder.itemView.findViewById(R.id.pref_card_view);
        final View anchor = card == null ? holder.itemView : card;
        holder.itemView.setOnLongClickListener(v -> {
            onPress.accept(anchor);
            return true;
        });
        if (onTap != null) {
            holder.itemView.setOnClickListener(v -> onTap.run());
        }
        return true;
    }
}
