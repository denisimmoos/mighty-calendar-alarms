// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.dialogfragment;

import static com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences;
import static com.best.deskclock.settings.PreferencesDefaultValues.DEFAULT_VIBRATION_PATTERN;

import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Vibrator;
import android.view.View;
import android.widget.RadioButton;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentManager;

import com.best.deskclock.R;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.databinding.VibrationPatternDialogBinding;
import com.best.deskclock.mighty.calendar.CalendarVibration;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.uicomponents.CustomDialog;
import com.best.deskclock.utils.ThemeUtils;

/**
 * The one vibration pattern picker of the app, used by Settings &gt; Alarms &gt; Vibration pattern
 * and by the profile editor. Each tap on a pattern vibrates it once right away; OK keeps it.
 */
public class VibrationPatternDialogFragment extends DialogFragment {

    private static final String TAG = "vibration_pattern_dialog";

    private static final String ARG_PREF_KEY = "arg_pref_key";
    private static final String ARG_WITH_APP_PATTERN = "arg_with_app_pattern";
    private static final String ARG_STRENGTH = "arg_strength";
    public static final String REQUEST_KEY = "vibration_request_key";
    public static final String RESULT_PATTERN_KEY = "result_pattern_key";
    public static final String RESULT_PREF_KEY = "result_pref_key";
    private static final String VIBRATION_PATTERN = "vibration_pattern";

    private String mPrefKey;
    private String mSelectedPatternKey;

    /**
     * Picker for the settings screen.
     *
     * @param key              the preference key, sent back with the result
     * @param vibrationPattern the pattern to preselect
     */
    public static VibrationPatternDialogFragment newInstance(String key, String vibrationPattern) {
        final Bundle args = new Bundle();
        args.putString(ARG_PREF_KEY, key);
        args.putString(VIBRATION_PATTERN, vibrationPattern);
        final VibrationPatternDialogFragment frag = new VibrationPatternDialogFragment();
        frag.setArguments(args);
        return frag;
    }

    /**
     * Picker for a calendar profile: it also offers "As in Settings (pattern)", sent back as an
     * empty key, and the feedback vibrates at the profile's strength.
     *
     * @param vibrationPattern the profile's pattern, empty for the one in Settings
     * @param strengthPercent  the profile's vibration strength
     */
    public static VibrationPatternDialogFragment newProfileInstance(String vibrationPattern, int strengthPercent) {
        final Bundle args = new Bundle();
        args.putString(VIBRATION_PATTERN, vibrationPattern == null ? "" : vibrationPattern);
        args.putBoolean(ARG_WITH_APP_PATTERN, true);
        args.putInt(ARG_STRENGTH, strengthPercent);
        final VibrationPatternDialogFragment frag = new VibrationPatternDialogFragment();
        frag.setArguments(args);
        return frag;
    }

    /**
     * Displays {@link VibrationPatternDialogFragment}.
     */
    public static void show(FragmentManager manager, VibrationPatternDialogFragment fragment) {
        com.best.deskclock.utils.Utils.showDialogFragment(manager, fragment, TAG);
    }

    /**
     * @return the name of a pattern key as the picker shows it, the first entry for an unknown one
     */
    public static String patternName(Context context, @Nullable String key) {
        final String[] values = context.getResources().getStringArray(R.array.vibration_pattern_values);
        final String[] names = context.getResources().getStringArray(R.array.vibration_pattern_entries);
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(key)) {
                return names[i];
            }
        }
        return names[0];
    }

    /**
     * @return "As in Settings (pattern)": the name of the empty key of a profile
     */
    public static String appPatternName(Context context) {
        return context.getString(R.string.calendar_alarm_vibration_pattern_app,
            patternName(context, SettingsDAO.getVibrationPattern(getDefaultSharedPreferences(context))));
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(VIBRATION_PATTERN, mSelectedPatternKey);
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        final Context context = requireContext();
        final SharedPreferences prefs = getDefaultSharedPreferences(context);
        final Typeface typeface = ThemeUtils.loadFont(SettingsDAO.getGeneralFont(prefs));
        final Bundle args = requireArguments();

        mPrefKey = args.getString(ARG_PREF_KEY, null);
        final boolean withAppPattern = args.getBoolean(ARG_WITH_APP_PATTERN, false);
        final int strength = args.getInt(ARG_STRENGTH, CalendarProfile.MAX_VIBRATION_STRENGTH);

        mSelectedPatternKey = args.getString(VIBRATION_PATTERN, DEFAULT_VIBRATION_PATTERN);
        if (savedInstanceState != null) {
            mSelectedPatternKey = savedInstanceState.getString(VIBRATION_PATTERN, mSelectedPatternKey);
        }

        final VibrationPatternDialogBinding binding = VibrationPatternDialogBinding.inflate(getLayoutInflater());

        final RadioButton[] buttons = {
            binding.vibrationPatternAppButton,
            binding.vibrationPatternDefaultButton, binding.vibrationPatternSoftButton, binding.vibrationPatternStrongButton,
            binding.vibrationPatternHeartbeatButton, binding.vibrationPatternEscalatingButton, binding.vibrationPatternTickTockButton
        };
        final String[] values = context.getResources().getStringArray(R.array.vibration_pattern_values);

        binding.vibrationPatternAppButton.setVisibility(withAppPattern ? View.VISIBLE : View.GONE);
        binding.vibrationPatternAppButton.setText(appPatternName(context));
        for (int i = 0; i < buttons.length; i++) {
            // The first button is "As in Settings", the empty key.
            buttons[i].setTag(i == 0 ? "" : values[i - 1]);
            buttons[i].setTypeface(typeface);
            if (buttons[i].getTag().equals(mSelectedPatternKey) && (i > 0 || withAppPattern)) {
                buttons[i].setChecked(true);
            }
        }

        // Each tap vibrates the picked pattern once as feedback.
        binding.vibrationRadioGroup.setOnCheckedChangeListener((group, checkedId) -> {
            final RadioButton rb = group.findViewById(checkedId);
            if (rb != null) {
                mSelectedPatternKey = (String) rb.getTag();
                ThemeUtils.cancelRadioButtonDrawableAnimations(group);
                CalendarVibration.previewPattern(context, mSelectedPatternKey.isEmpty()
                    ? SettingsDAO.getVibrationPattern(prefs) : mSelectedPatternKey, strength);
            }
        });

        return CustomDialog.create(
            context,
            null,
            mPrefKey != null ? null : AppCompatResources.getDrawable(context, R.drawable.ic_earthquake),
            getString(R.string.vibration_pattern_title),
            null,
            binding.getRoot(),
            getString(android.R.string.ok),
            (d, w) -> savePattern(mSelectedPatternKey),
            getString(android.R.string.cancel),
            null,
            null,
            null,
            null,
            CustomDialog.SoftInputMode.NONE
        );
    }

    @Override
    public void onStop() {
        super.onStop();
        final Vibrator vibrator = requireContext().getSystemService(Vibrator.class);
        if (vibrator != null) {
            vibrator.cancel();
        }
    }

    /**
     * Sends the picked pattern as a fragment result.
     */
    private void savePattern(String patternKey) {
        final Bundle result = new Bundle();
        result.putString(RESULT_PATTERN_KEY, patternKey);
        if (mPrefKey != null) {
            result.putString(RESULT_PREF_KEY, mPrefKey);
        }
        getParentFragmentManager().setFragmentResult(REQUEST_KEY, result);
    }

}
