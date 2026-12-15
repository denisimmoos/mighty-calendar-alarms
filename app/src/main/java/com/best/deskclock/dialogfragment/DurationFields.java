// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.dialogfragment;

import android.content.res.ColorStateList;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;

import com.google.android.material.textfield.TextInputLayout;

/**
 * Shared look of the number fields in the duration dialogs (auto silence, crescendo, timer
 * time, notification reminder, new timer duration).
 */
final class DurationFields {

    private DurationFields() {
    }

    /** Colours the frame and the hint of a field, red for a value out of range. */
    static void tint(@NonNull TextInputLayout field, @ColorInt int color) {
        field.setBoxStrokeColor(color);
        field.setHintTextColor(ColorStateList.valueOf(color));
    }
}
