// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.uicomponents;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat;

import com.best.deskclock.R;

import java.util.function.IntConsumer;

/** "Move up" and "Move down" for a screen reader, in lists that are sorted by dragging. */
public final class MoveActions {

    private MoveActions() {
    }

    /**
     * Offers the moves that are possible from {@code position}, and takes back the others.
     *
     * @param move gets -1 to move up and 1 to move down
     */
    public static void bind(@NonNull View view, int position, int count, @NonNull IntConsumer move) {
        bind(view, R.id.action_move_up, R.string.action_move_up, position > 0 && position < count, move, -1);
        bind(view, R.id.action_move_down, R.string.action_move_down, position >= 0 && position < count - 1, move, 1);
    }

    private static void bind(View view, int id, @StringRes int label, boolean possible, IntConsumer move, int by) {
        if (!possible) {
            ViewCompat.removeAccessibilityAction(view, id);
            return;
        }
        ViewCompat.replaceAccessibilityAction(view, new AccessibilityActionCompat(id, null),
            view.getContext().getString(label), (v, arguments) -> {
                move.accept(by);
                return true;
            });
    }
}
