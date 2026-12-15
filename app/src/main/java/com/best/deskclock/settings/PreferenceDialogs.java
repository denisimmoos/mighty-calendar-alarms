// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.settings;

import android.content.Context;
import android.content.DialogInterface;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;

import com.best.deskclock.uicomponents.CustomDialog;

/** Shared by the list, multi-select and color dialogs of the settings screens. */
final class PreferenceDialogs {

    private PreferenceDialogs() {
    }

    /**
     * Finds the row a dialog belongs to again, for example after the screen was rebuilt while it
     * was open: its key is in the dialog's arguments, the row on the settings screen around it.
     *
     * @return the row, or {@code null} if it isn't there or has another type
     */
    @Nullable
    static <T extends Preference> T findRow(@NonNull DialogFragment dialog, @NonNull String keyArg,
            @NonNull Class<T> type) {
        final String key = dialog.requireArguments().getString(keyArg);
        final Fragment parent = dialog.getParentFragment();
        if (!(parent instanceof PreferenceFragmentCompat screen) || key == null) {
            return null;
        }
        final Preference row = screen.findPreference(key);
        return type.isInstance(row) ? type.cast(row) : null;
    }

    /**
     * A list dialog: title, the options view and Cancel; with {@code okText} also an OK button
     * that runs {@code onOk}.
     */
    @NonNull
    static AlertDialog listDialog(@NonNull Context context, @Nullable CharSequence title,
            @NonNull View options, @Nullable CharSequence okText,
            @Nullable DialogInterface.OnClickListener onOk) {
        return CustomDialog.create(context, null, null, title, null, options, okText, onOk,
            context.getString(android.R.string.cancel), null, null, null, null,
            CustomDialog.SoftInputMode.NONE);
    }
}
