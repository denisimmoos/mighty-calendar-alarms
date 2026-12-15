// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.dialogfragment;

import static androidx.core.util.TypedValueCompat.dpToPx;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.InputType;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.content.ContextCompat;

import com.best.deskclock.R;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.textfield.TextInputLayout;

/**
 * The minutes and seconds fields shared by the auto silence, volume crescendo and "add time"
 * dialogs: up to 60 minutes and 59 seconds, and 60 minutes locks the seconds at 0. Each dialog
 * keeps its own title, buttons and result.
 */
final class MinutesSecondsFields {

    private static final int MAX_MINUTES = 60;
    private static final int MAX_SECONDS = 59;

    private final TextInputLayout mMinutesLayout;
    private final EditText mMinutes;
    private final TextInputLayout mSecondsLayout;
    private final EditText mSeconds;

    MinutesSecondsFields(@NonNull TextInputLayout minutesLayout, @NonNull EditText minutes,
                         @NonNull TextInputLayout secondsLayout, @NonNull EditText seconds) {
        mMinutesLayout = minutesLayout;
        mMinutes = minutes;
        mSecondsLayout = secondsLayout;
        mSeconds = seconds;
    }

    /** @return {@code true} if the minutes are outside 0..60 or the seconds outside 0..59. */
    static boolean isInvalid(String minutesText, String secondsText) {
        return isOutOfRange(minutesText, MAX_MINUTES) || isOutOfRange(secondsText, MAX_SECONDS);
    }

    private static boolean isOutOfRange(String text, int max) {
        if (text.isEmpty()) {
            return false;
        }
        final int value = Integer.parseInt(text);
        return value < 0 || value > max;
    }

    /** @return {@code true} if the typed minutes or seconds are out of range. */
    boolean isInvalid() {
        return isInvalid(DurationFields.text(mMinutes), DurationFields.text(mSeconds));
    }

    /**
     * Shows the error title, colours the field that is out of range red, locks the other one and
     * turns OK off.
     */
    void showInvalid(@NonNull Context context, @NonNull AlertDialog dialog, boolean padTitleIcon,
                     Button okButton) {
        final TextView titleText = dialog.findViewById(R.id.dialog_title);
        if (titleText != null) {
            titleText.setCompoundDrawablesWithIntrinsicBounds(AppCompatResources.getDrawable(
                context, R.drawable.ic_error), null, null, null);
            if (padTitleIcon) {
                titleText.setCompoundDrawablePadding((int) dpToPx(18, context.getResources().getDisplayMetrics()));
            }
            titleText.setText(context.getString(R.string.timer_time_warning_box_title));
        }
        final boolean minutesInvalid = isOutOfRange(DurationFields.text(mMinutes), MAX_MINUTES);
        final boolean secondsInvalid = isOutOfRange(DurationFields.text(mSeconds), MAX_SECONDS);
        final int invalidColor = ContextCompat.getColor(context, R.color.md_theme_error);
        final int validColor = primary(context);
        DurationFields.tint(mMinutesLayout, minutesInvalid ? invalidColor : validColor);
        mMinutesLayout.setEnabled(!secondsInvalid);
        DurationFields.tint(mSecondsLayout, secondsInvalid ? invalidColor : validColor);
        mSecondsLayout.setEnabled(!minutesInvalid);
        if (okButton != null) {
            okButton.setEnabled(false);
        }
    }

    /** Puts the dialog's own icon (none in the settings screen) and title back after an error. */
    static void showTitle(@NonNull AlertDialog dialog, @Nullable Drawable icon, @NonNull String title) {
        final TextView titleText = dialog.findViewById(R.id.dialog_title);
        if (titleText != null) {
            titleText.setCompoundDrawablesWithIntrinsicBounds(icon, null, null, null);
            titleText.setText(title);
        }
    }

    /** Colours both fields back and makes them editable unless the dialog's "off" choice is set. */
    void showValid(@NonNull Context context, boolean editable) {
        final int validColor = primary(context);
        DurationFields.tint(mMinutesLayout, validColor);
        mMinutesLayout.setEnabled(editable);
        DurationFields.tint(mSecondsLayout, validColor);
        mSecondsLayout.setEnabled(editable);
    }

    /**
     * Locks and empties both fields while the dialog's "off" choice is set; otherwise shows the
     * limits below them and applies the 60-minute rule.
     */
    void applyOff(@NonNull Context context, Typeface typeface, boolean off,
                  @NonNull TextView.OnEditorActionListener doneListener) {
        mMinutesLayout.setTypeface(typeface);
        mSecondsLayout.setTypeface(typeface);
        mMinutesLayout.setEnabled(!off);
        mSecondsLayout.setEnabled(!off);
        if (off) {
            mMinutesLayout.setHelperText(null);
            mSecondsLayout.setHelperText(null);
            mMinutes.setText("");
            mSeconds.setText("");
            return;
        }
        mMinutesLayout.setHelperText(context.getString(R.string.timer_button_time_minutes_warning_box_text));
        mSecondsLayout.setHelperText(context.getString(R.string.timer_button_time_seconds_warning_box_text));
        final TextView minutesHelper = mMinutesLayout.findViewById(com.google.android.material.R.id.textinput_helper_text);
        minutesHelper.setTypeface(typeface);
        final TextView secondsHelper = mSecondsLayout.findViewById(com.google.android.material.R.id.textinput_helper_text);
        secondsHelper.setTypeface(typeface);
        if (String.valueOf(MAX_MINUTES).equals(DurationFields.text(mMinutes))) {
            mMinutes.setImeOptions(EditorInfo.IME_ACTION_DONE);
            mMinutes.setOnEditorActionListener(doneListener);
            mSecondsLayout.setEnabled(false);
        } else {
            mMinutes.setImeOptions(EditorInfo.IME_ACTION_NEXT);
            mSecondsLayout.setEnabled(true);
        }
        mMinutes.setInputType(InputType.TYPE_CLASS_NUMBER);
    }

    /** Reacts to typing: shows the error state, or the valid state and the 60-minute rule. */
    void onTyped(@NonNull Runnable showInvalid, @NonNull Runnable showValid,
                 @NonNull InputMethodManager input, @NonNull TextView.OnEditorActionListener doneListener) {
        if (isInvalid()) {
            showInvalid.run();
            return;
        }
        showValid.run();
        applySixtyMinutesRule(input, doneListener);
    }

    /**
     * Handles the keyboard's Done key: shows the error state, or saves and closes.
     *
     * @return {@code true} if the key was the Done key.
     */
    boolean onDoneKey(int actionId, @NonNull Runnable showInvalid, @NonNull Runnable saveAndClose) {
        if (actionId != EditorInfo.IME_ACTION_DONE) {
            return false;
        }
        if (isInvalid()) {
            showInvalid.run();
        } else {
            saveAndClose.run();
        }
        return true;
    }

    /**
     * After a valid entry: 60 minutes finishes with the keyboard's Done key and sets the seconds
     * to 0; fewer minutes go on to the seconds.
     */
    void applySixtyMinutesRule(@NonNull InputMethodManager input,
                               @NonNull TextView.OnEditorActionListener doneListener) {
        final String minutesText = DurationFields.text(mMinutes);
        final int minutes = minutesText.isEmpty() ? 0 : Integer.parseInt(minutesText);
        if (minutes == MAX_MINUTES) {
            mMinutes.setImeOptions(EditorInfo.IME_ACTION_DONE);
            mMinutes.setOnEditorActionListener(doneListener);
            mSecondsLayout.setEnabled(false);
            if (!"0".equals(DurationFields.text(mSeconds))) {
                mSeconds.setText("0");
            }
        } else {
            mMinutes.setImeOptions(EditorInfo.IME_ACTION_NEXT);
            mSecondsLayout.setEnabled(true);
        }
        mMinutes.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.restartInput(mMinutes);
    }

    private static int primary(Context context) {
        return MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, Color.BLACK);
    }
}
