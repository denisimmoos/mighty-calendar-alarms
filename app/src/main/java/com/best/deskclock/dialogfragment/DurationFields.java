// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.dialogfragment;

import android.content.res.ColorStateList;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;

import com.google.android.material.textfield.TextInputLayout;

import java.util.function.Supplier;

/**
 * Shared look and handling of the number fields in the duration dialogs (auto silence, crescendo,
 * timer time, notification reminder, new timer duration).
 */
final class DurationFields {

    /** Delay before the keyboard opens, so the dialog is on screen first. */
    private static final long KEYBOARD_DELAY_MS = 200;

    private DurationFields() {
    }

    /** Colours the frame and the hint of a field, red for a value out of range. */
    static void tint(@NonNull TextInputLayout field, @ColorInt int color) {
        field.setBoxStrokeColor(color);
        field.setHintTextColor(ColorStateList.valueOf(color));
    }

    /** The field's text, or "" when it has none. */
    @NonNull
    static String text(@NonNull EditText field) {
        return field.getText() != null ? field.getText().toString() : "";
    }

    /** Selects the whole value each time the field gets the focus, so typing replaces it. */
    static void selectAllOnFocus(@NonNull EditText field) {
        field.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) {
                field.selectAll();
            }
        });
    }

    /**
     * Focuses the field and opens the keyboard shortly after. The input method is read when the
     * keyboard opens, because the dialog drops it once its view is gone.
     */
    static void showKeyboardSoon(@NonNull EditText field, @NonNull Supplier<InputMethodManager> input) {
        field.requestFocus();
        field.postDelayed(() -> {
            final InputMethodManager manager = input.get();
            if (manager != null) {
                manager.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT);
            }
        }, KEYBOARD_DELAY_MS);
    }

    /** A text watcher that only reacts while the text changes. */
    abstract static class TextChangeWatcher implements TextWatcher {
        @Override
        public void beforeTextChanged(CharSequence text, int start, int count, int after) {
        }

        @Override
        public void afterTextChanged(Editable editable) {
        }
    }

    /** Stops the callbacks of the fields once the dialog's view is gone. */
    static void release(@NonNull TextWatcher watcher, @NonNull EditText... fields) {
        for (EditText field : fields) {
            field.setOnEditorActionListener(null);
            field.removeTextChangedListener(watcher);
            field.setOnFocusChangeListener(null);
        }
    }
}
