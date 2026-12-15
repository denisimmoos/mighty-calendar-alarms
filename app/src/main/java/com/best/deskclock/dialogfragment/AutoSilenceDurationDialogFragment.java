// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.dialogfragment;

import static com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences;
import static com.best.deskclock.settings.PreferencesDefaultValues.DEFAULT_AUTO_SILENCE_DURATION;
import static com.best.deskclock.settings.PreferencesDefaultValues.DEFAULT_TIMER_AUTO_SILENCE_DURATION;
import static com.best.deskclock.settings.PreferencesDefaultValues.TIMEOUT_END_OF_RINGTONE;
import static com.best.deskclock.settings.PreferencesDefaultValues.TIMEOUT_NEVER;
import static com.best.deskclock.settings.PreferencesKeys.KEY_TIMER_AUTO_SILENCE_DURATION;

import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.KeyEvent;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentManager;

import com.best.deskclock.R;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.databinding.AlarmAutoSilenceDurationDialogBinding;
import com.best.deskclock.uicomponents.CustomDialog;
import com.best.deskclock.utils.ThemeUtils;
import com.best.deskclock.utils.Utils;


/**
 * DialogFragment to set the auto silence duration for alarms.
 * <ul>
 *  <li>For alarms, the duration is configured in minutes.</li>
 *  <li>For timers, the duration is configured in minutes and seconds, and stored as total seconds.</li>
 * </ul>
 */
public class AutoSilenceDurationDialogFragment extends DialogFragment {

    /**
     * The tag that identifies instances of AutoSilenceDurationDialogFragment in the fragment manager.
     */
    private static final String TAG = "set_auto_silence_duration_dialog";

    private static final String AUTO_SILENCE_DURATION = "auto_silence_duration_";
    private static final String ARG_PREF_KEY = AUTO_SILENCE_DURATION + "arg_pref_key";
    private static final String ARG_EDIT_AUTO_SILENCE_MINUTES = AUTO_SILENCE_DURATION + "arg_edit_auto_silence_minutes";
    private static final String ARG_EDIT_AUTO_SILENCE_SECONDS = AUTO_SILENCE_DURATION + "arg_edit_auto_silence_seconds";
    private static final String ARG_END_OF_RINGTONE = AUTO_SILENCE_DURATION + "arg_end_of_ringtone";
    private static final String ARG_NEVER = AUTO_SILENCE_DURATION + "arg_never";
    public static final String RESULT_PREF_KEY = AUTO_SILENCE_DURATION + "result_pref_key";
    public static final String REQUEST_KEY = AUTO_SILENCE_DURATION + "request_key";
    public static final String AUTO_SILENCE_DURATION_VALUE = AUTO_SILENCE_DURATION + "value";

    private AlarmAutoSilenceDurationDialogBinding mBinding;
    private String mPrefKey;
    private Button mOkButton;
    private Button mDefaultButton;
    private Typeface mTypeFace;
    private MinutesSecondsFields mFields;
    private final TextWatcher mTextWatcher = new TextChangeListener();
    private InputMethodManager mInput;
    private boolean isUpdatingCheckboxes = false;

    /**
     * Creates a new instance of {@link AutoSilenceDurationDialogFragment} for use
     * in the settings screen, where the auto silence duration is configured independently
     * of a specific alarm or for timers.
     *
     * @param key                 The shared preference key used to identify the setting.
     * @param autoSilenceDuration The auto silence duration, in seconds for timers or in minutes for alarms.
     */
    public static AutoSilenceDurationDialogFragment newInstance(String key, int autoSilenceDuration) {

        Bundle args = new Bundle();

        boolean isNever = autoSilenceDuration == TIMEOUT_NEVER;
        boolean isEndOfRingtone = autoSilenceDuration == TIMEOUT_END_OF_RINGTONE;

        int minutes = 0;
        int seconds = 0;

        if (!isNever && !isEndOfRingtone) {
            minutes = autoSilenceDuration / 60;
            seconds = autoSilenceDuration % 60;
        }

        args.putString(ARG_PREF_KEY, key);
        args.putInt(ARG_EDIT_AUTO_SILENCE_MINUTES, minutes);
        args.putInt(ARG_EDIT_AUTO_SILENCE_SECONDS, seconds);
        args.putBoolean(ARG_END_OF_RINGTONE, isEndOfRingtone);
        args.putBoolean(ARG_NEVER, isNever);

        AutoSilenceDurationDialogFragment frag = new AutoSilenceDurationDialogFragment();
        frag.setArguments(args);
        return frag;
    }

    /**
     * Creates a new instance of {@link AutoSilenceDurationDialogFragment} for use
     * in the alarm editing panel, where the auto silence duration is configured for a specific alarm.
     *
     * @param autoSilenceDuration The silence duration in minutes.
     */
    public static AutoSilenceDurationDialogFragment newInstance(int autoSilenceDuration) {

        final Bundle args = new Bundle();

        boolean isNever = autoSilenceDuration == TIMEOUT_NEVER;
        boolean isEndOfRingtone = autoSilenceDuration == TIMEOUT_END_OF_RINGTONE;

        int minutes = 0;
        int seconds = 0;

        if (!isNever && !isEndOfRingtone) {
            minutes = autoSilenceDuration / 60;
            seconds = autoSilenceDuration % 60;
        }

        args.putInt(ARG_EDIT_AUTO_SILENCE_MINUTES, minutes);
        args.putInt(ARG_EDIT_AUTO_SILENCE_SECONDS, seconds);
        args.putBoolean(ARG_END_OF_RINGTONE, isEndOfRingtone);
        args.putBoolean(ARG_NEVER, isNever);

        final AutoSilenceDurationDialogFragment fragment = new AutoSilenceDurationDialogFragment();
        fragment.setArguments(args);
        return fragment;
    }

    /**
     * Displays {@link AutoSilenceDurationDialogFragment}.
     */
    public static void show(FragmentManager manager, AutoSilenceDurationDialogFragment fragment) {
        Utils.showDialogFragment(manager, fragment, TAG);
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        // As long as this dialog exists, save its state.
        String minutesStr = mBinding.editMinutes.getText() != null ? mBinding.editMinutes.getText().toString() : "";
        String secondsStr = mBinding.editSeconds.getText() != null ? mBinding.editSeconds.getText().toString() : "";

        int minutes = minutesStr.isEmpty() ? 0 : Integer.parseInt(minutesStr);
        int seconds = secondsStr.isEmpty() ? 0 : Integer.parseInt(secondsStr);

        outState.putInt(ARG_EDIT_AUTO_SILENCE_MINUTES, minutes);
        outState.putInt(ARG_EDIT_AUTO_SILENCE_SECONDS, seconds);

        outState.putBoolean(ARG_END_OF_RINGTONE, mBinding.endOfRingtoneCheckbox.isChecked());
        outState.putBoolean(ARG_NEVER, mBinding.autoSilenceNeverCheckbox.isChecked());
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        SharedPreferences prefs = getDefaultSharedPreferences(requireContext());
        mTypeFace = ThemeUtils.loadFont(SettingsDAO.getGeneralFont(prefs));

        final Bundle args = requireArguments();

        mPrefKey = args.getString(ARG_PREF_KEY, null);
        int editMinutes = args.getInt(ARG_EDIT_AUTO_SILENCE_MINUTES, 0);
        int editSeconds = args.getInt(ARG_EDIT_AUTO_SILENCE_SECONDS, 0);
        boolean isEndOfRingtone = args.getBoolean(ARG_END_OF_RINGTONE, false);
        boolean isNever = args.getBoolean(ARG_NEVER, false);

        if (savedInstanceState != null) {
            editMinutes = savedInstanceState.getInt(ARG_EDIT_AUTO_SILENCE_MINUTES, editMinutes);
            editSeconds = savedInstanceState.getInt(ARG_EDIT_AUTO_SILENCE_SECONDS, editSeconds);
            isEndOfRingtone = savedInstanceState.getBoolean(ARG_END_OF_RINGTONE, isEndOfRingtone);
            isNever = savedInstanceState.getBoolean(ARG_NEVER, isNever);
        }

        mInput = (InputMethodManager) requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);

        mBinding = AlarmAutoSilenceDurationDialogBinding.inflate(getLayoutInflater());

        mFields = new MinutesSecondsFields(mBinding.textInputLayoutMinutes, mBinding.editMinutes,
            mBinding.textInputLayoutSeconds, mBinding.editSeconds);

        mBinding.endOfRingtoneCheckbox.setTypeface(mTypeFace);
        mBinding.autoSilenceNeverCheckbox.setTypeface(mTypeFace);

        mBinding.endOfRingtoneCheckbox.setChecked(isEndOfRingtone);
        mBinding.autoSilenceNeverCheckbox.setChecked(isNever);

        mBinding.editMinutes.setText(String.valueOf(editMinutes));
        mBinding.editMinutes.setTypeface(mTypeFace);

        updateInputSate();

        mBinding.editMinutes.selectAll();
        mBinding.editMinutes.requestFocus();
        mBinding.editMinutes.setOnEditorActionListener(new ImeDoneListener());
        mBinding.editMinutes.addTextChangedListener(mTextWatcher);
        DurationFields.selectAllOnFocus(mBinding.editMinutes);

        mBinding.editSeconds.setTypeface(mTypeFace);

        if (!isNever && !isEndOfRingtone) {
            mBinding.editSeconds.setText(String.valueOf(editSeconds));
        }
        mBinding.editSeconds.selectAll();
        mBinding.editSeconds.setInputType(InputType.TYPE_CLASS_NUMBER);
        mBinding.editSeconds.setOnEditorActionListener(new ImeDoneListener());
        mBinding.editSeconds.addTextChangedListener(mTextWatcher);
        DurationFields.selectAllOnFocus(mBinding.editSeconds);

        mBinding.endOfRingtoneCheckbox.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isUpdatingCheckboxes) {
                return;
            }

            isUpdatingCheckboxes = true;

            if (isChecked && mBinding.autoSilenceNeverCheckbox.isChecked()) {
                mBinding.autoSilenceNeverCheckbox.setChecked(false);
            }

            updateInputSate();
            maybeRequestMinutesFocus();
            isUpdatingCheckboxes = false;
        });

        mBinding.autoSilenceNeverCheckbox.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isUpdatingCheckboxes) {
                return;
            }

            isUpdatingCheckboxes = true;

            if (isChecked && mBinding.endOfRingtoneCheckbox.isChecked()) {
                mBinding.endOfRingtoneCheckbox.setChecked(false);
            }

            updateInputSate();
            maybeRequestMinutesFocus();
            isUpdatingCheckboxes = false;
        });

        return CustomDialog.create(
            requireContext(),
            null,
            mPrefKey != null ? null : AppCompatResources.getDrawable(requireContext(), R.drawable.ic_ringtone_off),
            getString(R.string.auto_silence_title),
            null,
            mBinding.getRoot(),
            getString(android.R.string.ok),
            (d, w) -> setAutoSilenceDurationInSeconds(),
            getString(android.R.string.cancel),
            null,
            getString(R.string.label_default),
            (d, w) -> applyAutoSilenceDurationInSeconds(isForTimer()
                ? DEFAULT_TIMER_AUTO_SILENCE_DURATION
                : DEFAULT_AUTO_SILENCE_DURATION),
            alertDialog -> {
                mOkButton = alertDialog.getButton(AlertDialog.BUTTON_POSITIVE);
                mDefaultButton = alertDialog.getButton(AlertDialog.BUTTON_NEUTRAL);

                String inputMinutesText = mBinding.editMinutes.getText() != null ? mBinding.editMinutes.getText().toString() : "";
                String inputSecondsText = mBinding.editSeconds.getText() != null ? mBinding.editSeconds.getText().toString() : "";

                mOkButton.setEnabled(!MinutesSecondsFields.isInvalid(inputMinutesText, inputSecondsText));
                mDefaultButton.setEnabled(isNotDefaultAutoSilenceDuration(inputMinutesText, inputSecondsText));
            },
            CustomDialog.SoftInputMode.SHOW_KEYBOARD
        );
    }

    @Override
    public void onResume() {
        super.onResume();

        if (!mBinding.endOfRingtoneCheckbox.isChecked() && !mBinding.autoSilenceNeverCheckbox.isChecked()) {
            DurationFields.showKeyboardSoon(mBinding.editMinutes, () -> mInput);
        }
    }

    @Override
    public void onDestroyView() {
        // Stop callbacks from the IME since there is no view to process them.
        DurationFields.release(mTextWatcher, mBinding.editMinutes, mBinding.editSeconds);

        mBinding.endOfRingtoneCheckbox.setOnCheckedChangeListener(null);
        mBinding.autoSilenceNeverCheckbox.setOnCheckedChangeListener(null);

        mInput = null;

        mBinding = null;

        mOkButton = null;
        mDefaultButton = null;

        mTypeFace = null;

        super.onDestroyView();
    }

    /**
     * Updates the enabled state, visibility, and helper text of the input fields
     * based on the state of the "End of Ringtone" and "Never" checkboxes.
     *
     * <p>If either checkbox is checked, the inputs are disabled and their helper texts are cleared.
     * Otherwise, the inputs are enabled and appropriate helper texts are shown.
     * Additionally, seconds input visibility is toggled depending on whether this dialog is for a timer.</p>
     */
    private void updateInputSate() {
        boolean disable = mBinding.endOfRingtoneCheckbox.isChecked() || mBinding.autoSilenceNeverCheckbox.isChecked();
        mFields.applyOff(requireContext(), mTypeFace, disable, new ImeDoneListener());
    }

    /**
     * Requests focus for the minutes input field and shows the keyboard
     * if neither the "End of Ringtone" nor the "Never" checkboxes are selected.
     *
     * <p>This method ensures that the user can immediately start typing a duration
     * when the dialog is in manual entry mode.</p>
     */
    private void maybeRequestMinutesFocus() {
        if (!mBinding.endOfRingtoneCheckbox.isChecked() && !mBinding.autoSilenceNeverCheckbox.isChecked()) {
            mBinding.editMinutes.requestFocus();
            mInput.showSoftInput(mBinding.editMinutes, InputMethodManager.SHOW_IMPLICIT);
        }
    }

    /**
     * Set the auto silence duration in seconds for alarms or timers.
     */
    private void setAutoSilenceDurationInSeconds() {
        int minutes = 0;
        int seconds = 0;
        int autoSilenceDurationInSeconds;

        if (mBinding.endOfRingtoneCheckbox.isChecked()) {
            autoSilenceDurationInSeconds = TIMEOUT_END_OF_RINGTONE;
        } else if (mBinding.autoSilenceNeverCheckbox.isChecked()) {
            autoSilenceDurationInSeconds = TIMEOUT_NEVER;
        } else {
            String minutesText = mBinding.editMinutes.getText() != null ? mBinding.editMinutes.getText().toString() : "";
            String secondsText = mBinding.editSeconds.getText() != null ? mBinding.editSeconds.getText().toString() : "";

            if (!minutesText.isEmpty()) {
                minutes = Integer.parseInt(minutesText);
            }

            if (!secondsText.isEmpty()) {
                seconds = Integer.parseInt(secondsText);
            }

            if (minutes == 0 && seconds == 0) {
                mBinding.autoSilenceNeverCheckbox.setChecked(true);
                autoSilenceDurationInSeconds = TIMEOUT_NEVER;
            } else {
                autoSilenceDurationInSeconds = minutes * 60 + seconds;
            }
        }

        applyAutoSilenceDurationInSeconds(autoSilenceDurationInSeconds);
    }

    /**
     * Apply the auto silence duration in seconds for alarms or timers.
     */
    private void applyAutoSilenceDurationInSeconds(int autoSilenceDurationInSeconds) {
        Bundle result = new Bundle();
        result.putInt(AUTO_SILENCE_DURATION_VALUE, autoSilenceDurationInSeconds);

        if (mPrefKey != null) {
            result.putString(RESULT_PREF_KEY, requireArguments().getString(ARG_PREF_KEY));
        }

        getParentFragmentManager().setFragmentResult(REQUEST_KEY, result);
    }


    /**
     * Update the dialog icon, title, and OK button for invalid entries.
     * The outline color of the edit box and the hint color are also changed.
     */
    private void updateDialogForInvalidInput() {
        mFields.showInvalid(requireContext(), (AlertDialog) requireDialog(), mPrefKey != null, mOkButton);
    }

    /**
     * Update the dialog icon, title, and OK button for valid entries.
     * The dialog default button is enabled if the typed value is not the default value.
     * The outline color of the edit box and the hint color are also changed.
     */
    private void updateDialogForValidInput() {
        MinutesSecondsFields.showTitle((AlertDialog) requireDialog(), mPrefKey != null
            ? null
            : AppCompatResources.getDrawable(requireContext(), R.drawable.ic_ringtone_off), getString(R.string.auto_silence_title));

        mFields.showValid(requireContext(), !mBinding.endOfRingtoneCheckbox.isChecked()
            && !mBinding.autoSilenceNeverCheckbox.isChecked());

        if (mOkButton != null) {
            mOkButton.setEnabled(true);
        }

        if (mDefaultButton != null) {
            String minutesText = mBinding.editMinutes.getText() != null ? mBinding.editMinutes.getText().toString() : "";
            String secondsText = mBinding.editSeconds.getText() != null ? mBinding.editSeconds.getText().toString() : "";
            mDefaultButton.setEnabled(isNotDefaultAutoSilenceDuration(minutesText, secondsText));
        }
    }

    /**
     * @return {@code true} if the alarm snooze duration or the timer snooze duration is not the default value;
     * {@code false} otherwise.
     */
    private boolean isNotDefaultAutoSilenceDuration(String minutesText, String secondsText) {
        int minutes = minutesText.isEmpty() ? 0 : Integer.parseInt(minutesText);
        int seconds = secondsText.isEmpty() ? 0 : Integer.parseInt(secondsText);

        int snoozeDuration = minutes * 60 + seconds;

        return isForTimer()
            ? snoozeDuration != DEFAULT_TIMER_AUTO_SILENCE_DURATION
            : snoozeDuration != DEFAULT_AUTO_SILENCE_DURATION;
    }

    /**
     * @return {@code true} if the dialog is for timers; {@code false} if it is for alarms.
     */
    private boolean isForTimer() {
        String prefKey = requireArguments().getString(ARG_PREF_KEY);
        return KEY_TIMER_AUTO_SILENCE_DURATION.equals(prefKey);
    }

    /**
     * Alters the UI to indicate when input is valid or invalid.
     */
    private class TextChangeListener extends DurationFields.TextChangeWatcher {

        @Override
        public void onTextChanged(CharSequence charSequence, int start, int before, int count) {
            if (mBinding.endOfRingtoneCheckbox.isChecked() || mBinding.autoSilenceNeverCheckbox.isChecked()) {
                updateDialogForValidInput();
                return;
            }

            mFields.onTyped(AutoSilenceDurationDialogFragment.this::updateDialogForInvalidInput,
                AutoSilenceDurationDialogFragment.this::updateDialogForValidInput, mInput, new ImeDoneListener());
        }
    }

    /**
     * Handles completing the new auto silence duration from the IME keyboard.
     */
    private class ImeDoneListener implements TextView.OnEditorActionListener {

        @Override
        public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
            return mFields.onDoneKey(actionId,
                AutoSilenceDurationDialogFragment.this::updateDialogForInvalidInput, () -> {
                setAutoSilenceDurationInSeconds();
                dismiss();
            });
        }
    }

}
