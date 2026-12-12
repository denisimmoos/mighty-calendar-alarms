/*
 * Copyright (C) 2015 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.settings;

import static com.best.deskclock.settings.PreferencesKeys.*;

import android.content.Context;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.SpannableStringBuilder;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.preference.Preference;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.mighty.calendar.CalendarAlarmLog;
import com.best.deskclock.mighty.calendar.CalendarSyncInterval;
import com.best.deskclock.mighty.calendar.DefaultCalendar;
import com.best.deskclock.mighty.calendar.FinishedSeries;
import com.best.deskclock.uicomponents.CollapsingToolbarBaseActivity;
import com.best.deskclock.utils.BackupAndRestoreUtils;
import com.best.deskclock.utils.PermissionUtils;
import com.best.deskclock.utils.SdkUtils;
import com.best.deskclock.utils.Utils;

/**
 * Application settings
 */
public final class SettingsActivity extends CollapsingToolbarBaseActivity {

    private static final String KEY_APPBAR_EXPANDED = "key_appbar_expanded";
    private boolean mIsAppBarExpanded = true;

    @Override
    protected String getActivityTitle() {
        // Already defined in the fragment.
        return null;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        mBaseBinding.appBar.addOnOffsetChangedListener((appBarLayout, verticalOffset) -> {
            // verticalOffset == 0 when extended, negative when collapsed
            mIsAppBarExpanded = (verticalOffset == 0);
        });

        if (savedInstanceState == null) {
            getSupportFragmentManager().beginTransaction()
                .replace(R.id.content_frame, new SettingsFragment())
                .disallowAddToBackStack()
                .commit();
            if (getIntent().getBooleanExtra(EXTRA_OPEN_QUIET_TIME, false)) {
                // From the note on the Calendar tab; Back leads to the main settings.
                getSupportFragmentManager().beginTransaction()
                    .replace(R.id.content_frame, new QuietTimeSettingsFragment())
                    .addToBackStack(null)
                    .commit();
            } else if (getIntent().getBooleanExtra(EXTRA_OPEN_TASK_LISTS, false)) {
                // From the profile editor's task list picker; Back leads to the main settings.
                getSupportFragmentManager().beginTransaction()
                    .replace(R.id.content_frame, new TaskListsFragment())
                    .addToBackStack(null)
                    .commit();
            } else if (getIntent().getBooleanExtra(EXTRA_OPEN_BACKUP, false)) {
                // From the notice that automatic backups fail; Back leads to the main settings.
                getSupportFragmentManager().beginTransaction()
                    .replace(R.id.content_frame, new BackupRestoreFragment())
                    .addToBackStack(null)
                    .commit();
            }
        }
    }

    @Override
    protected void onPostCreate(Bundle savedInstanceState) {
        super.onPostCreate(savedInstanceState);

        if (savedInstanceState != null && savedInstanceState.containsKey(KEY_APPBAR_EXPANDED)) {
            final boolean shouldExpand = savedInstanceState.getBoolean(KEY_APPBAR_EXPANDED);
            mBaseBinding.appBar.setExpanded(shouldExpand, false);
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(KEY_APPBAR_EXPANDED, mIsAppBarExpanded);
    }

    /** Opens Settings > Quiet time right away. */
    public static final String EXTRA_OPEN_QUIET_TIME = "open_quiet_time";
    public static final String EXTRA_OPEN_BACKUP = "open_backup";
    public static final String EXTRA_OPEN_TASK_LISTS = "open_task_lists";

    public static class SettingsFragment extends ScreenFragment implements Preference.OnPreferenceClickListener {

        Preference mInterfaceCustomizationPref;
        Preference mClockSettingsPref;
        Preference mAlarmSettingsPref;
        Preference mCalendarsPref;
        Preference mAlarmLogPref;
        Preference mDeletedProfilesPref;
        Preference mTaskListsPref;
        Preference mTimerSettingsPref;
        Preference mStopwatchSettingsPref;
        Preference mWidgetsSettings;
        Preference mWifiSettingsPref;
        Preference mQuietTimePref;
        Preference mMorningAgendaPref;
        Preference mPermissionsManagement;
        Preference mPermissionMessage;
        Preference mBackupRestorePref;

        private AlertDialog mRestartDialog;

        @Override
        protected String getFragmentTitle() {
            return getString(Utils.getStringResByBuildType(
                R.string.settings, R.string.setting_debug_title, R.string.setting_nightly_title));
        }

        @Override
        public void onCreate(Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);

            addPreferencesFromResource(R.xml.settings);

            mInterfaceCustomizationPref = findPreference(KEY_INTERFACE_CUSTOMIZATION);
            mClockSettingsPref = findPreference(KEY_CLOCK_SETTINGS);
            mAlarmSettingsPref = findPreference(KEY_ALARM_SETTINGS);
            mCalendarsPref = findPreference(KEY_CALENDARS_SETTINGS);
            mAlarmLogPref = findPreference(KEY_ALARM_LOG_SETTINGS);
            mDeletedProfilesPref = findPreference(KEY_DELETED_PROFILES_SETTINGS);
            mTaskListsPref = findPreference(KEY_TASK_LISTS_SETTINGS);
            mTimerSettingsPref = findPreference(KEY_TIMER_SETTINGS);
            mStopwatchSettingsPref = findPreference(KEY_STOPWATCH_SETTINGS);
            mWidgetsSettings = findPreference(KEY_WIDGETS_SETTINGS);
            mWifiSettingsPref = findPreference(KEY_WIFI_SETTINGS);
            mQuietTimePref = findPreference(KEY_QUIET_TIME_SETTINGS);
            mMorningAgendaPref = findPreference(KEY_MORNING_AGENDA_SETTINGS);
            mPermissionsManagement = findPreference(KEY_PERMISSIONS_MANAGEMENT);
            mPermissionMessage = findPreference(KEY_PERMISSION_MESSAGE);
            mBackupRestorePref = findPreference(KEY_BACKUP_RESTORE_PREFERENCES);

            setupPreferences();

            updateSettingsVisibility();

            requireActivity().getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
                @Override
                public void handleOnBackPressed() {
                    requireActivity().finish();
                    if (SettingsDAO.isFadeTransitionsEnabled(mPrefs)) {
                        if (SdkUtils.isAtLeastAndroid14()) {
                            requireActivity().overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, R.anim.fade_in, R.anim.fade_out);
                        } else {
                            requireActivity().overridePendingTransition(R.anim.fade_in, R.anim.fade_out);
                        }
                    } else {
                        if (SdkUtils.isAtLeastAndroid14()) {
                            requireActivity().overrideActivityTransition(
                                OVERRIDE_TRANSITION_CLOSE, R.anim.activity_slide_from_left, R.anim.activity_slide_to_right);
                        } else {
                            requireActivity().overridePendingTransition(R.anim.activity_slide_from_left, R.anim.activity_slide_to_right);
                        }
                    }
                }
            });
        }

        @Override
        public void onResume() {
            super.onResume();

            if (BackupAndRestoreUtils.appNeedsRestart && (mRestartDialog == null || !mRestartDialog.isShowing())) {
                mRestartDialog = restartAppDialog(requireContext().getApplicationContext(), false);
                mRestartDialog.show();
            }

            updateSettingsVisibility();

            displayWarningIfEssentialPermissionAreNotGranted();
        }

        @Override
        public void onDestroyView() {
            if (mRestartDialog != null && mRestartDialog.isShowing()) {
                mRestartDialog.dismiss();
                mRestartDialog = null;
            }

            super.onDestroyView();
        }

        @Override
        public void onDestroy() {
            nullifyPreferenceListeners(mInterfaceCustomizationPref, mClockSettingsPref, mAlarmSettingsPref, mCalendarsPref, mAlarmLogPref, mDeletedProfilesPref, mTaskListsPref,
                mTimerSettingsPref,
                mStopwatchSettingsPref, mWidgetsSettings, mWifiSettingsPref, mQuietTimePref, mMorningAgendaPref, mPermissionsManagement, mPermissionMessage,
                mBackupRestorePref);

            nullifyAllPrefs();

            super.onDestroy();
        }

        @Override
        public boolean onPreferenceClick(@NonNull Preference pref) {
            switch (pref.getKey()) {
                case KEY_INTERFACE_CUSTOMIZATION -> animateAndShowFragment(new InterfaceCustomizationFragment());

                case KEY_CLOCK_SETTINGS -> animateAndShowFragment(new ClockSettingsFragment());

                case KEY_ALARM_SETTINGS -> animateAndShowFragment(new AlarmSettingsFragment());

                case KEY_TIMER_SETTINGS -> animateAndShowFragment(new TimerSettingsFragment());

                case KEY_STOPWATCH_SETTINGS -> animateAndShowFragment(new StopwatchSettingsFragment());

                case KEY_ALARM_LOG_SETTINGS -> animateAndShowFragment(new AlarmLogFragment());

                case KEY_DELETED_PROFILES_SETTINGS -> animateAndShowFragment(new DeletedProfilesFragment());

                case KEY_TASK_LISTS_SETTINGS -> animateAndShowFragment(new TaskListsFragment());

                case KEY_CALENDARS_SETTINGS -> animateAndShowFragment(new CalendarsSettingsFragment());

                case KEY_WIDGETS_SETTINGS -> animateAndShowFragment(new WidgetSettingsFragment());

                case KEY_WIFI_SETTINGS -> animateAndShowFragment(new WifiSettingsFragment());

                case KEY_QUIET_TIME_SETTINGS -> animateAndShowFragment(new QuietTimeSettingsFragment());

                case KEY_MORNING_AGENDA_SETTINGS -> animateAndShowFragment(new MorningAgendaSettingsFragment());

                case KEY_PERMISSION_MESSAGE, KEY_PERMISSIONS_MANAGEMENT ->
                    animateAndShowFragment(new PermissionsManagementActivity.PermissionsManagementFragment());

                case KEY_BACKUP_RESTORE_PREFERENCES -> animateAndShowFragment(new BackupRestoreFragment());
            }

            return true;
        }

        private void setupPreferences() {
            mPermissionMessage.setVisible(PermissionUtils.areEssentialPermissionsNotGranted(requireContext()));

            mInterfaceCustomizationPref.setOnPreferenceClickListener(this);

            mClockSettingsPref.setOnPreferenceClickListener(this);

            mAlarmSettingsPref.setOnPreferenceClickListener(this);

            mCalendarsPref.setOnPreferenceClickListener(this);

            mAlarmLogPref.setOnPreferenceClickListener(this);

            mDeletedProfilesPref.setOnPreferenceClickListener(this);

            mTaskListsPref.setOnPreferenceClickListener(this);

            mTimerSettingsPref.setOnPreferenceClickListener(this);

            mStopwatchSettingsPref.setOnPreferenceClickListener(this);

            mWidgetsSettings.setOnPreferenceClickListener(this);

            mWifiSettingsPref.setOnPreferenceClickListener(this);

            mQuietTimePref.setOnPreferenceClickListener(this);
            mMorningAgendaPref.setOnPreferenceClickListener(this);

            mPermissionsManagement.setOnPreferenceClickListener(this);

            mBackupRestorePref.setOnPreferenceClickListener(this);
        }

        private void updateSettingsVisibility() {
            mClockSettingsPref.setVisible(SettingsDAO.isClockTabVisible(mPrefs));
            mTimerSettingsPref.setVisible(SettingsDAO.isTimerTabVisible(mPrefs));
            mStopwatchSettingsPref.setVisible(SettingsDAO.isStopwatchTabVisible(mPrefs));
            // Shows the chosen interval, also after coming back from its screen.
            mCalendarsPref.setSummary(getString(R.string.calendars_summary,
                CalendarSyncInterval.describeLength(requireContext(),
                    CalendarSyncInterval.getMinutes(requireContext())),
                DefaultCalendar.describeName(requireContext()),
                FinishedSeries.describe(requireContext(),
                    FinishedSeries.getDays(requireContext()))));
            mAlarmLogPref.setSummary(CalendarAlarmLog.describeKeep(
                requireContext(), CalendarAlarmLog.getKeepDays(requireContext())));
            final android.content.Context appContext = requireContext().getApplicationContext();
            com.best.deskclock.base.AppExecutors.getDiskIO().execute(() -> {
                final int count = com.best.deskclock.provider.CalendarProfile
                    .getDeletedProfiles(appContext.getContentResolver()).size();
                com.best.deskclock.base.AppExecutors.getMainThread().post(() -> {
                    if (mDeletedProfilesPref != null) {
                        mDeletedProfilesPref.setSummary(count == 0
                            ? appContext.getString(R.string.deleted_profiles_summary_none)
                            : appContext.getResources().getQuantityString(R.plurals.deleted_profiles_summary, count, count));
                    }
                });
            });
        }

        private void displayWarningIfEssentialPermissionAreNotGranted() {
            if (PermissionUtils.areEssentialPermissionsNotGranted(requireContext())) {
                mPermissionMessage.setVisible(true);
                final SpannableStringBuilder builderPermissionMessage = new SpannableStringBuilder();
                final String messagePermission = requireContext().getString(R.string.settings_permission_message);
                final Spannable spannableMessagePermission = new SpannableString(messagePermission);
                spannableMessagePermission.setSpan(new ForegroundColorSpan(ContextCompat.getColor(requireContext(), R.color.colorAlert)),
                    0, messagePermission.length(), 0);
                spannableMessagePermission.setSpan(new StyleSpan(Typeface.BOLD), 0, messagePermission.length(), 0);
                builderPermissionMessage.append(spannableMessagePermission);
                mPermissionMessage.setTitle(builderPermissionMessage);
                mPermissionMessage.setOnPreferenceClickListener(this);
            } else {
                mPermissionMessage.setVisible(false);
            }
        }

        private void nullifyAllPrefs() {
            mInterfaceCustomizationPref = null;
            mClockSettingsPref = null;
            mAlarmSettingsPref = null;
            mCalendarsPref = null;
            mAlarmLogPref = null;
            mDeletedProfilesPref = null;
            mTaskListsPref = null;
            mTimerSettingsPref = null;
            mStopwatchSettingsPref = null;
            mWidgetsSettings = null;
            mWifiSettingsPref = null;
            mQuietTimePref = null;
            mMorningAgendaPref = null;
            mPermissionsManagement = null;
            mPermissionMessage = null;
            mBackupRestorePref = null;
        }
    }

}
