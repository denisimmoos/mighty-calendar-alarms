// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.settings;

import static android.Manifest.permission.POST_NOTIFICATIONS;
import static android.content.Intent.FLAG_ACTIVITY_NEW_TASK;
import static android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS;
import static android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS;
import static android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS;
import static android.provider.Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT;
import static android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS;
import static android.provider.Settings.EXTRA_APP_PACKAGE;
import static com.best.deskclock.settings.PreferencesKeys.KEY_CALENDAR_PERMISSION;
import static com.best.deskclock.settings.PreferencesKeys.KEY_CONTACTS_PERMISSION;
import static com.best.deskclock.settings.PreferencesKeys.KEY_LOCATION_PERMISSION;
import static com.best.deskclock.settings.PreferencesKeys.KEY_OVERLAY_PERMISSION;
import static com.best.deskclock.settings.PreferencesKeys.KEY_TASKER_PERMISSION;
import static com.best.deskclock.settings.PreferencesKeys.KEY_FOCUS_PERMISSION;
import static com.best.deskclock.settings.PreferencesKeys.KEY_ENABLE_FOREGROUND_SERVICE;
import static com.best.deskclock.settings.PreferencesKeys.KEY_ESSENTIAL_PERMISSIONS_GRANTED;
import static com.best.deskclock.settings.PreferencesKeys.KEY_EXACT_ALARM_PERMISSION;
import static com.best.deskclock.settings.PreferencesKeys.KEY_FULL_SCREEN_NOTIFICATION_PERMISSION;
import static com.best.deskclock.settings.PreferencesKeys.KEY_IGNORE_BATTERY_OPTIMIZATIONS;
import static com.best.deskclock.settings.PreferencesKeys.KEY_NOTIFICATION_PERMISSION;
import static com.best.deskclock.settings.PreferencesKeys.KEY_SHOW_LOCKSCREEN_PERMISSION;

import android.annotation.SuppressLint;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;

import androidx.annotation.NonNull;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.content.ContextCompat;
import androidx.core.view.HapticFeedbackConstantsCompat;
import androidx.preference.Preference;
import androidx.preference.SwitchPreferenceCompat;

import com.best.deskclock.R;
import com.best.deskclock.base.KeepAliveService;
import com.best.deskclock.mighty.calendar.CalendarAlarmStatus;
import com.best.deskclock.mighty.calendar.CalendarAlarmWorker;
import com.best.deskclock.mighty.calendar.CalendarFocus;
import com.best.deskclock.mighty.calendar.CalendarWifi;
import com.best.deskclock.mighty.calendar.DeviceCalendars;
import com.best.deskclock.settings.custompreference.PermissionsManagementPreference;
import com.best.deskclock.uicomponents.CollapsingToolbarBaseActivity;
import com.best.deskclock.uicomponents.CustomDialog;
import com.best.deskclock.utils.DeviceUtils;
import com.best.deskclock.utils.NotificationUtils;
import com.best.deskclock.utils.PermissionUtils;
import com.best.deskclock.utils.SdkUtils;
import com.best.deskclock.utils.Utils;
import com.best.deskclock.mighty.tasklist.CalendarTaskList;
import com.best.deskclock.mighty.tasklist.TaskListContacts;
import com.best.deskclock.mighty.tasker.TaskerBridge;
import com.best.deskclock.provider.CalendarProfile;

import java.util.List;

/**
 * Manage the permissions required to ensure the application runs properly.
 */
public class PermissionsManagementActivity extends CollapsingToolbarBaseActivity {

    @Override
    protected String getActivityTitle() {
        // Already defined in the fragment.
        return null;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (savedInstanceState == null) {
            getSupportFragmentManager().beginTransaction()
                .replace(R.id.content_frame, new PermissionsManagementFragment())
                .disallowAddToBackStack()
                .commit();
        }
    }

    public static class PermissionsManagementFragment extends ScreenFragment
        implements Preference.OnPreferenceChangeListener, Preference.OnPreferenceClickListener {

        private static final String KEY_SHOW_FOREGROUND_SERVICE_DIALOG = "show_foreground_service_dialog";
        private static final String KEY_SHOW_NOTIF_RATIONALE = "show_notif_rationale";
        private static final String KEY_PENDING_REVOCATION_PREF = "pending_revocation_pref";
        /** Remembers that the calendar permission was asked for once, to tell "never asked" from "don't ask again". */
        private static final String KEY_CALENDAR_PERMISSION_ASKED =
            CalendarAlarmStatus.KEY_CALENDAR_PERMISSION_ASKED;

        /** Remembers that the location permission was asked for once, like the calendar one. */
        private static final String KEY_LOCATION_PERMISSION_ASKED = "key_location_permission_asked";
        private static final String KEY_TASKER_PERMISSION_ASKED = "key_tasker_permission_asked";

        private boolean mShowForegroundServiceDialog = false;
        private boolean mShowNotificationRationaleDialog = false;
        private String mPendingRevocationPrefKey = null;

        private static final String[] DYNAMIC_PERMISSION_KEYS = {
            KEY_IGNORE_BATTERY_OPTIMIZATIONS,
            KEY_NOTIFICATION_PERMISSION,
            KEY_CALENDAR_PERMISSION,
            KEY_LOCATION_PERMISSION,
            KEY_OVERLAY_PERMISSION,
            KEY_TASKER_PERMISSION,
            KEY_FOCUS_PERMISSION,
            KEY_CONTACTS_PERMISSION,
            KEY_FULL_SCREEN_NOTIFICATION_PERMISSION,
            KEY_EXACT_ALARM_PERMISSION
        };

        PermissionsManagementPreference mIgnoreBatteryOptimizationsPref;
        PermissionsManagementPreference mNotificationPermissionPref;
        PermissionsManagementPreference mCalendarPermissionPref;
        PermissionsManagementPreference mLocationPermissionPref;
        PermissionsManagementPreference mOverlayPermissionPref;
        PermissionsManagementPreference mTaskerPermissionPref;
        PermissionsManagementPreference mFocusPermissionPref;
        PermissionsManagementPreference mContactsPermissionPref;
        PermissionsManagementPreference mFullScreenNotificationPref;
        PermissionsManagementPreference mExactAlarmPref;
        PermissionsManagementPreference mShowLockScreenPref;
        SwitchPreferenceCompat mEnableForegroundServicePref;

        @Override
        protected String getFragmentTitle() {
            return getString(R.string.permission_management_settings);
        }

        @Override
        public void onCreate(Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);

            addPreferencesFromResource(R.xml.settings_permissions_management);

            mIgnoreBatteryOptimizationsPref = findPreference(KEY_IGNORE_BATTERY_OPTIMIZATIONS);
            mNotificationPermissionPref = findPreference(KEY_NOTIFICATION_PERMISSION);
            mCalendarPermissionPref = findPreference(KEY_CALENDAR_PERMISSION);
            mLocationPermissionPref = findPreference(KEY_LOCATION_PERMISSION);
            mOverlayPermissionPref = findPreference(KEY_OVERLAY_PERMISSION);
            mTaskerPermissionPref = findPreference(KEY_TASKER_PERMISSION);
            mFocusPermissionPref = findPreference(KEY_FOCUS_PERMISSION);
            mContactsPermissionPref = findPreference(KEY_CONTACTS_PERMISSION);
            mFullScreenNotificationPref = findPreference(KEY_FULL_SCREEN_NOTIFICATION_PERMISSION);
            mExactAlarmPref = findPreference(KEY_EXACT_ALARM_PERMISSION);
            mShowLockScreenPref = findPreference(KEY_SHOW_LOCKSCREEN_PERMISSION);
            mEnableForegroundServicePref = findPreference(KEY_ENABLE_FOREGROUND_SERVICE);

            if (savedInstanceState != null) {
                mShowForegroundServiceDialog = savedInstanceState.getBoolean(KEY_SHOW_FOREGROUND_SERVICE_DIALOG, false);
                mShowNotificationRationaleDialog = savedInstanceState.getBoolean(KEY_SHOW_NOTIF_RATIONALE, false);
                mPendingRevocationPrefKey = savedInstanceState.getString(KEY_PENDING_REVOCATION_PREF);
            }

            setupPreferences();
        }

        @Override
        public void onSaveInstanceState(@NonNull Bundle outState) {
            super.onSaveInstanceState(outState);

            outState.putBoolean(KEY_SHOW_FOREGROUND_SERVICE_DIALOG, mShowForegroundServiceDialog);
            outState.putBoolean(KEY_SHOW_NOTIF_RATIONALE, mShowNotificationRationaleDialog);
            outState.putString(KEY_PENDING_REVOCATION_PREF, mPendingRevocationPrefKey);
        }

        @Override
        public void onResume() {
            super.onResume();

            if (mShowForegroundServiceDialog && (mActiveDialog == null || !mActiveDialog.isShowing())) {
                showForegroundServiceDialog();
            } else if (mShowNotificationRationaleDialog && (mActiveDialog == null || !mActiveDialog.isShowing())) {
                showNotificationRationaleDialog();
            } else if (mPendingRevocationPrefKey != null && (mActiveDialog == null || !mActiveDialog.isShowing())) {

                switch (mPendingRevocationPrefKey) {
                    case KEY_NOTIFICATION_PERMISSION ->
                        displayRevocationDialog(KEY_NOTIFICATION_PERMISSION, getNotificationSettingsIntent());
                    case KEY_IGNORE_BATTERY_OPTIMIZATIONS ->
                        displayRevocationDialog(KEY_IGNORE_BATTERY_OPTIMIZATIONS, getIgnoreBatteryOptimizationsIntentRevoke());
                    case KEY_FULL_SCREEN_NOTIFICATION_PERMISSION ->
                        displayRevocationDialog(KEY_FULL_SCREEN_NOTIFICATION_PERMISSION, getFullScreenNotificationsIntent());
                    case KEY_EXACT_ALARM_PERMISSION ->
                        displayRevocationDialog(KEY_EXACT_ALARM_PERMISSION, getExactAlarmIntent());
                    case KEY_CALENDAR_PERMISSION ->
                        displayRevocationDialog(KEY_CALENDAR_PERMISSION, getAppDetailsIntent());
                    case KEY_LOCATION_PERMISSION ->
                        displayRevocationDialog(KEY_LOCATION_PERMISSION, getAppDetailsIntent());
                    case KEY_OVERLAY_PERMISSION ->
                        displayRevocationDialog(KEY_OVERLAY_PERMISSION,
                            CalendarTaskList.createOverlaySettingsIntent(requireContext()));
                    case KEY_TASKER_PERMISSION ->
                        displayRevocationDialog(KEY_TASKER_PERMISSION, getAppDetailsIntent());
                    case KEY_FOCUS_PERMISSION ->
                        displayRevocationDialog(KEY_FOCUS_PERMISSION, CalendarFocus.createAccessIntent());
                    case KEY_CONTACTS_PERMISSION ->
                        displayRevocationDialog(KEY_CONTACTS_PERMISSION, getAppDetailsIntent());
                }
            }

            updateEssentialPermissionsPref();

            updateLocationPrefVisibility();
            updateOptionalPrefsVisibility();

            for (String key : DYNAMIC_PERMISSION_KEYS) {
                updateSinglePreference(key);
            }

            if (DeviceCalendars.hasPermission(requireContext())) {
                // Access may have just been given: set the calendar alarms right away.
                CalendarAlarmWorker.ensureScheduled(requireContext());
                CalendarAlarmWorker.syncNow(requireContext());
            }
        }

        @Override
        public void onDestroy() {
            nullifyPreferenceListeners(mIgnoreBatteryOptimizationsPref, mNotificationPermissionPref,
                mCalendarPermissionPref, mLocationPermissionPref, mOverlayPermissionPref,
                mTaskerPermissionPref, mFocusPermissionPref, mContactsPermissionPref, mFullScreenNotificationPref,
                mExactAlarmPref, mShowLockScreenPref, mEnableForegroundServicePref);

            nullifyAllPrefs();

            super.onDestroy();
        }

        @Override
        public boolean onPreferenceChange(Preference pref, Object newValue) {
            if (pref.getKey().equals(KEY_ENABLE_FOREGROUND_SERVICE)) {
                if ((boolean) newValue) {
                    showForegroundServiceDialog();
                    return false;
                } else {
                    Utils.stopService(requireContext(), KeepAliveService.class);
                }

                Utils.performHapticFeedback(getView(), HapticFeedbackConstantsCompat.VIRTUAL_KEY);
            }

            return true;
        }

        @Override
        public boolean onPreferenceClick(@NonNull Preference pref) {
            final Context context = getActivity();
            if (context == null) {
                return false;
            }

            switch (pref.getKey()) {
                case KEY_IGNORE_BATTERY_OPTIMIZATIONS -> launchIgnoreBatteryOptimizationsSettings();
                case KEY_NOTIFICATION_PERMISSION -> grantOrRevokeNotificationsPermission();
                case KEY_CALENDAR_PERMISSION -> grantOrRevokeCalendarPermission();
                case KEY_LOCATION_PERMISSION -> grantOrRevokeLocationPermission();
                case KEY_OVERLAY_PERMISSION -> grantOrRevokeOverlayPermission();
                case KEY_TASKER_PERMISSION -> grantOrRevokeTaskerPermission();
                case KEY_FOCUS_PERMISSION -> grantOrRevokeFocusAccess();
                case KEY_CONTACTS_PERMISSION -> grantOrRevokeContactsPermission();
                case KEY_FULL_SCREEN_NOTIFICATION_PERMISSION -> grantOrRevokeFullScreenNotificationsPermission();
                case KEY_EXACT_ALARM_PERMISSION -> grantOrRevokeExactAlarmPermission();
                case KEY_SHOW_LOCKSCREEN_PERMISSION -> grantShowOnLockScreenPermissionXiaomi();
            }

            return true;
        }

        private void setupPreferences() {
            mIgnoreBatteryOptimizationsPref.setOnPreferenceClickListener(this);

            mNotificationPermissionPref.setOnPreferenceClickListener(this);

            mCalendarPermissionPref.setOnPreferenceClickListener(this);

            mLocationPermissionPref.setOnPreferenceClickListener(this);
            updateLocationPrefVisibility();

            mOverlayPermissionPref.setOnPreferenceClickListener(this);
            mTaskerPermissionPref.setOnPreferenceClickListener(this);
            mFocusPermissionPref.setOnPreferenceClickListener(this);
            mContactsPermissionPref.setOnPreferenceClickListener(this);
            updateOptionalPrefsVisibility();

            mFullScreenNotificationPref.setVisible(SdkUtils.isAtLeastAndroid14());
            mFullScreenNotificationPref.setOnPreferenceClickListener(this);

            // Only Android 12 and 12L let the user turn off "Alarms & reminders".
            mExactAlarmPref.setVisible(PermissionUtils.isExactAlarmPermissionRevocable());
            mExactAlarmPref.setOnPreferenceClickListener(this);

            mShowLockScreenPref.setVisible(DeviceUtils.isMiui());
            mShowLockScreenPref.setOnPreferenceClickListener(this);

            mEnableForegroundServicePref.setOnPreferenceChangeListener(this);

            PermissionUtils.grantPowerOffAlarmPermission(requireActivity());
        }

        private void showForegroundServiceDialog() {
            mShowForegroundServiceDialog = true;

            mActiveDialog = CustomDialog.create(
                requireContext(),
                null,
                AppCompatResources.getDrawable(requireContext(), R.drawable.ic_notifications),
                getString(R.string.foreground_service_title),
                getString(R.string.foreground_service_dialog_message),
                null,
                getString(android.R.string.ok),
                (d, w) -> {
                    mPrefs.edit().putBoolean(KEY_ENABLE_FOREGROUND_SERVICE, true).apply();
                    mEnableForegroundServicePref.setChecked(true);
                    ContextCompat.startForegroundService(requireContext(), new Intent(requireContext(), KeepAliveService.class));
                },
                getString(android.R.string.cancel),
                null,
                null,
                null,
                (alertDialog -> alertDialog.setOnDismissListener(d -> mShowForegroundServiceDialog = false)),
                CustomDialog.SoftInputMode.NONE
            );

            mActiveDialog.show();
        }

        /**
         * Grant or revoke Ignore Battery Optimizations permission.
         */
        private void launchIgnoreBatteryOptimizationsSettings() {
            @SuppressLint("BatteryLife") final Intent intentGrant =
                new Intent().setAction(ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).setData(
                    Uri.fromParts("package", requireContext().getPackageName(), null));

            if (PermissionUtils.isIgnoringBatteryOptimizations(requireContext())) {
                displayRevocationDialog(KEY_IGNORE_BATTERY_OPTIMIZATIONS, getIgnoreBatteryOptimizationsIntentRevoke());
            } else {
                startActivity(intentGrant);
            }
        }

        private Intent getIgnoreBatteryOptimizationsIntentRevoke() {
            return new Intent(ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(FLAG_ACTIVITY_NEW_TASK);
        }

        /**
         * Grant or revoke Notifications permission.
         */
        private void grantOrRevokeNotificationsPermission() {
            if (PermissionUtils.areNotificationsEnabled(requireContext())) {
                displayRevocationDialog(KEY_NOTIFICATION_PERMISSION, getNotificationSettingsIntent());
            } else if (PermissionUtils.isNotificationPermissionGranted(requireContext())) {
                // Allowed, but the category of ringing alarms is off: open that category.
                startActivity(getRingingChannelSettingsIntent());
            } else if (shouldShowRequestPermissionRationale(POST_NOTIFICATIONS)) {
                showNotificationRationaleDialog();
            } else {
                if (SdkUtils.isAtLeastAndroid13()) {
                    requireActivity().requestPermissions(new String[]{POST_NOTIFICATIONS}, 0);
                } else {
                    startActivity(getNotificationSettingsIntent());
                }
            }
        }

        /**
         * Grant or revoke the calendar permission, which calendar alarms need.
         */
        private void grantOrRevokeCalendarPermission() {
            final Context context = requireContext();
            if (DeviceCalendars.hasPermission(context)) {
                displayRevocationDialog(KEY_CALENDAR_PERMISSION, getAppDetailsIntent());
            } else if (mPrefs.getBoolean(KEY_CALENDAR_PERMISSION_ASKED, false)
                && !shouldShowRequestPermissionRationale(android.Manifest.permission.READ_CALENDAR)) {
                // Android no longer shows the request ("don't ask again"); it can only be given
                // in the app's system settings.
                startActivity(getAppDetailsIntent());
            } else {
                mPrefs.edit().putBoolean(KEY_CALENDAR_PERMISSION_ASKED, true).apply();
                requireActivity().requestPermissions(new String[]{android.Manifest.permission.READ_CALENDAR}, 0);
            }
        }

        /**
         * Shows the location entry only when it matters: a profile uses the Wi-Fi condition, or
         * location was already given (so it can be taken back here too).
         */
        private void updateLocationPrefVisibility() {
            final Context context = requireContext();
            mLocationPermissionPref.setVisible(isLocationPermissionNeeded(context)
                || CalendarWifi.hasForegroundPermission(context));
        }

        /**
         * @return {@code true} if at least one calendar profile only rings near a chosen Wi-Fi.
         */
        public static boolean isLocationPermissionNeeded(Context context) {
            for (CalendarProfile profile
                : CalendarProfile.getProfiles(context.getContentResolver())) {
                if (profile.wifiCheck) {
                    return true;
                }
            }
            return false;
        }

        /**
         * Grant or revoke the location permission, which the Wi-Fi condition of calendar profiles
         * needs. Android 10 and newer also need "Allow all the time", because the check runs when
         * an alarm is about to ring, with the app in the background.
         */
        private void grantOrRevokeLocationPermission() {
            final Context context = requireContext();
            if (CalendarWifi.hasBackgroundPermission(context)) {
                displayRevocationDialog(KEY_LOCATION_PERMISSION, getAppDetailsIntent());
            } else if (!CalendarWifi.hasForegroundPermission(context)) {
                if (mPrefs.getBoolean(KEY_LOCATION_PERMISSION_ASKED, false)
                    && !shouldShowRequestPermissionRationale(android.Manifest.permission.ACCESS_FINE_LOCATION)) {
                    // "Don't ask again": it can only be given in the app's system settings.
                    startActivity(getAppDetailsIntent());
                } else {
                    mPrefs.edit().putBoolean(KEY_LOCATION_PERMISSION_ASKED, true).apply();
                    requireActivity().requestPermissions(new String[]{
                        android.Manifest.permission.ACCESS_FINE_LOCATION,
                        android.Manifest.permission.ACCESS_COARSE_LOCATION}, 0);
                }
            } else {
                // Location is allowed while the app is open, but not all the time.
                mActiveDialog = CustomDialog.create(
                    context,
                    null,
                    AppCompatResources.getDrawable(context, R.drawable.ic_calendar_wifi),
                    getString(R.string.calendar_alarm_wifi_background_title),
                    getString(R.string.calendar_alarm_wifi_background_message),
                    null,
                    getString(android.R.string.ok),
                    (d, w) -> {
                        if (SdkUtils.isAtLeastAndroid11()) {
                            // Android 11 and newer only offer "Allow all the time" in the app's settings.
                            startActivity(getAppDetailsIntent());
                        } else if (SdkUtils.isAtLeastAndroid10()) {
                            // Android 10 has "all the time" as its own permission; before it,
                            // location while open already includes the background.
                            requireActivity().requestPermissions(new String[]{
                                android.Manifest.permission.ACCESS_BACKGROUND_LOCATION}, 0);
                        }
                    },
                    getString(android.R.string.cancel),
                    null,
                    null,
                    null,
                    null,
                    CustomDialog.SoftInputMode.NONE
                );
                mActiveDialog.show();
            }
        }

        /**
         * Shows "Display over other apps" only when a profile shows a task list or notifications
         * are off, "Run Tasker
         * tasks" only when a profile runs a Tasker task, and "Read contacts" only when a task list
         * has a picked contact; each also while it is allowed, so it can be taken back here.
         */
        private void updateOptionalPrefsVisibility() {
            final Context context = requireContext();
            boolean taskLists = false;
            boolean tasker = false;
            final List<CalendarProfile> profiles = CalendarProfile.getProfiles(context.getContentResolver());
            for (CalendarProfile profile : profiles) {
                taskLists |= profile.taskListEnabled || profile.taskListOffUntil > 0;
                tasker |= profile.taskerEnabled;
            }
            // Also while notifications are off: it then opens the ringing screens (#102).
            mOverlayPermissionPref.setVisible(taskLists || Settings.canDrawOverlays(context)
                || !PermissionUtils.areNotificationsEnabled(context));
            mTaskerPermissionPref.setVisible(tasker || TaskerBridge.hasPermission(context));
            mFocusPermissionPref.setVisible(CalendarFocus.isUsed(profiles) || CalendarFocus.hasAccess(context));
            mContactsPermissionPref.setVisible(TaskListContacts.anyPicked(context)
                || TaskListContacts.hasPermission(context));
        }

        /**
         * Asked like any permission; after "Don't ask again" it opens the app's settings. Only
         * Add contact uses it, to put the picked contact's email address into the task.
         */
        private void grantOrRevokeContactsPermission() {
            if (TaskListContacts.hasPermission(requireContext())) {
                displayRevocationDialog(KEY_CONTACTS_PERMISSION, getAppDetailsIntent());
            } else if (mPrefs.getBoolean(TaskListContacts.KEY_PERMISSION_ASKED, false)
                && !shouldShowRequestPermissionRationale(android.Manifest.permission.READ_CONTACTS)) {
                startActivity(getAppDetailsIntent());
            } else {
                mPrefs.edit().putBoolean(TaskListContacts.KEY_PERMISSION_ASKED, true).apply();
                requireActivity().requestPermissions(new String[]{android.Manifest.permission.READ_CONTACTS}, 0);
            }
        }

        /** Do Not Disturb access is only given in Android's settings (#112). */
        private void grantOrRevokeFocusAccess() {
            final Intent intent = CalendarFocus.createAccessIntent();
            if (CalendarFocus.hasAccess(requireContext())) {
                displayRevocationDialog(KEY_FOCUS_PERMISSION, intent);
            } else {
                startActivity(intent);
            }
        }

        /** "Display over other apps" is only given in Android's settings page of the app. */
        private void grantOrRevokeOverlayPermission() {
            final Intent intent = CalendarTaskList.createOverlaySettingsIntent(requireContext());
            if (Settings.canDrawOverlays(requireContext())) {
                displayRevocationDialog(KEY_OVERLAY_PERMISSION, intent);
            } else {
                startActivity(intent);
            }
        }

        /**
         * Asked like any permission. Android only knows it while Tasker is installed, so without
         * Tasker this opens Tasker's website; after "Don't ask again" it opens the app's settings.
         */
        private void grantOrRevokeTaskerPermission() {
            final Context context = requireContext();
            if (TaskerBridge.hasPermission(context)) {
                displayRevocationDialog(KEY_TASKER_PERMISSION, getAppDetailsIntent());
            } else if (!TaskerBridge.isInstalled(context)) {
                try {
                    startActivity(TaskerBridge.createWebsiteIntent());
                } catch (ActivityNotFoundException ignored) {
                    // No browser: nothing to open.
                }
            } else if (mPrefs.getBoolean(KEY_TASKER_PERMISSION_ASKED, false)
                && !shouldShowRequestPermissionRationale(TaskerBridge.PERMISSION_RUN_TASKS)) {
                startActivity(getAppDetailsIntent());
            } else {
                mPrefs.edit().putBoolean(KEY_TASKER_PERMISSION_ASKED, true).apply();
                requireActivity().requestPermissions(new String[]{TaskerBridge.PERMISSION_RUN_TASKS}, 0);
            }
        }

        private Intent getAppDetailsIntent() {
            return new Intent(ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(Uri.fromParts("package", requireContext().getPackageName(), null))
                .addFlags(FLAG_ACTIVITY_NEW_TASK);
        }

        private void showNotificationRationaleDialog() {
            mShowNotificationRationaleDialog = true;

            mActiveDialog = CustomDialog.create(
                requireContext(),
                null,
                AppCompatResources.getDrawable(requireContext(), R.drawable.ic_notifications),
                getString(R.string.notifications_dialog_title),
                getString(R.string.notifications_dialog_text),
                null,
                getString(android.R.string.ok),
                (d, w) -> startActivity(getNotificationSettingsIntent()),
                getString(android.R.string.cancel),
                null,
                null,
                null,
                (alertDialog -> alertDialog.setOnDismissListener(d -> mShowNotificationRationaleDialog = false)),
                CustomDialog.SoftInputMode.NONE
            );

            mActiveDialog.show();
        }

        private Intent getRingingChannelSettingsIntent() {
            return new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(EXTRA_APP_PACKAGE, requireContext().getPackageName())
                .putExtra(Settings.EXTRA_CHANNEL_ID, NotificationUtils.FIRING_NOTIFICATION_CHANNEL_ID)
                .addFlags(FLAG_ACTIVITY_NEW_TASK);
        }

        private Intent getNotificationSettingsIntent() {
            return new Intent(ACTION_APP_NOTIFICATION_SETTINGS).putExtra(EXTRA_APP_PACKAGE, requireContext().getPackageName())
                .addFlags(FLAG_ACTIVITY_NEW_TASK);
        }

        /**
         * Grant or revoke Full Screen Notifications permission.
         */
        private void grantOrRevokeFullScreenNotificationsPermission() {
            if (!PermissionUtils.areFullScreenNotificationsEnabled(requireContext())) {
                startActivity(getFullScreenNotificationsIntent());
            } else {
                displayRevocationDialog(KEY_FULL_SCREEN_NOTIFICATION_PERMISSION, getFullScreenNotificationsIntent());
            }
        }

        /**
         * Grant or revoke "Alarms & reminders" (Android 12 and 12L only).
         */
        private void grantOrRevokeExactAlarmPermission() {
            if (!PermissionUtils.canScheduleExactAlarms(requireContext())) {
                startActivity(getExactAlarmIntent());
            } else {
                displayRevocationDialog(KEY_EXACT_ALARM_PERMISSION, getExactAlarmIntent());
            }
        }

        // Only reached on Android 12 and 12L, where "Alarms & reminders" can be switched off.
        @SuppressLint("InlinedApi")
        private Intent getExactAlarmIntent() {
            return new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                .setData(Uri.fromParts("package", requireContext().getPackageName(), null))
                .addFlags(FLAG_ACTIVITY_NEW_TASK);
        }

        private Intent getFullScreenNotificationsIntent() {
            if (SdkUtils.isAtLeastAndroid14()) {
                return new Intent(ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT)
                    .setData(Uri.fromParts("package", requireContext().getPackageName(), null))
                    .addFlags(FLAG_ACTIVITY_NEW_TASK);
            }

            return null;
        }

        /**
         * Grant the "Show On Lock Screen" permission for Xiaomi devices.
         */
        private void grantShowOnLockScreenPermissionXiaomi() {
            if (!DeviceUtils.isMiui()) {
                return;
            }

            Intent intent = new Intent("miui.intent.action.APP_PERM_EDITOR");
            intent.setClassName("com.miui.securitycenter",
                "com.miui.permcenter.permissions.PermissionsEditorActivity");
            intent.putExtra("extra_pkgname", requireContext().getPackageName());
            try {
                startActivity(intent);
            } catch (ActivityNotFoundException e) {
                Intent fallbackIntent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                fallbackIntent.setData(Uri.parse("package:" + requireContext().getPackageName()));
                startActivity(fallbackIntent);
            }
        }

        /**
         * Display dialog when user wants to revoke permission.
         */
        private void displayRevocationDialog(String prefKey, Intent intent) {
            mPendingRevocationPrefKey = prefKey;

            mActiveDialog = CustomDialog.create(
                requireContext(),
                null,
                AppCompatResources.getDrawable(requireContext(), R.drawable.ic_key_off),
                getString(R.string.permission_dialog_revoke_title),
                getString(R.string.revoke_permission_dialog_message),
                null,
                getString(android.R.string.ok),
                (d, w) -> startActivity(intent),
                getString(android.R.string.cancel),
                null,
                null,
                null,
                (alertDialog -> alertDialog.setOnDismissListener(d -> mPendingRevocationPrefKey = null)),
                CustomDialog.SoftInputMode.NONE
            );

            mActiveDialog.show();
        }

        /**
         * Updates the shared preference indicating whether essential permissions are granted.
         * Checks the current permission status and saves the result to SharedPreferences.
         */
        private void updateEssentialPermissionsPref() {
            boolean granted = !PermissionUtils.areEssentialPermissionsNotGranted(requireContext());
            mPrefs.edit().putBoolean(KEY_ESSENTIAL_PERMISSIONS_GRANTED, granted).apply();
        }

        private void updateSinglePreference(String key) {
            Preference preference = findPreference(key);

            if (preference instanceof PermissionsManagementPreference permissionsManagementPref) {
                permissionsManagementPref.refreshState();
            }
        }

        private void nullifyAllPrefs() {
            mIgnoreBatteryOptimizationsPref = null;
            mNotificationPermissionPref = null;
            mCalendarPermissionPref = null;
            mLocationPermissionPref = null;
            mOverlayPermissionPref = null;
            mTaskerPermissionPref = null;
            mFocusPermissionPref = null;
            mContactsPermissionPref = null;
            mFullScreenNotificationPref = null;
            mExactAlarmPref = null;
            mShowLockScreenPref = null;
            mEnableForegroundServicePref = null;
        }

    }

}
