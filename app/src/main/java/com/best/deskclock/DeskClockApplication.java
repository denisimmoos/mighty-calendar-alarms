/*
 * Copyright (C) 2015 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock;

import static com.best.deskclock.settings.PreferencesDefaultValues.DARK_THEME;
import static com.best.deskclock.settings.PreferencesDefaultValues.DEFAULT_FLIP_ACTION;
import static com.best.deskclock.settings.PreferencesDefaultValues.LIGHT_THEME;
import static com.best.deskclock.settings.PreferencesDefaultValues.SYSTEM_THEME;
import static com.best.deskclock.settings.PreferencesDefaultValues.BLUE_ACCENT_COLOR;
import static com.best.deskclock.settings.PreferencesDefaultValues.ORANGE_ACCENT_COLOR;
import static com.best.deskclock.settings.PreferencesKeys.KEY_ACCENT_COLOR;
import static com.best.deskclock.settings.PreferencesKeys.KEY_FLIP_ACTION;
import static com.best.deskclock.settings.PreferencesKeys.KEY_NIGHT_ACCENT_COLOR;
import static com.best.deskclock.settings.PreferencesKeys.KEY_DEBUG_ORANGE_ACCENT_APPLIED;
import static com.best.deskclock.settings.PreferencesKeys.KEY_FLIP_SNOOZE_DEFAULT_APPLIED;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.preference.PreferenceManager;

import com.best.deskclock.alarms.AlarmStateManager;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.controller.Controller;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.events.LogEventTracker;
import com.best.deskclock.mighty.backup.BackupWorker;
import com.best.deskclock.mighty.calendar.CalendarAlarmWorker;
import com.best.deskclock.mighty.backup.JsonBackupManager;
import com.best.deskclock.mighty.calendar.NextAlarmWifiRefresher;
import com.best.deskclock.uidata.UiDataModel;
import com.best.deskclock.utils.DeviceUtils;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.NotificationUtils;
import com.best.deskclock.utils.SdkUtils;

import java.io.File;
import java.util.Objects;

public class DeskClockApplication extends Application implements Application.ActivityLifecycleCallbacks {

    private static DeskClockApplication sInstance;

    private int mStartedActivities = 0;
    private boolean mIsChangingConfiguration = false;

    @Override
    public void onCreate() {
        super.onCreate();

        sInstance = this;

        migrateFlipActionDefaultToSnooze();
        migrateDebugAccentToOrange(getDefaultSharedPreferences(this), BuildConfig.IS_DEBUG_BUILD);
        // Renamed settings and leftovers of removed features.
        com.best.deskclock.mighty.backup.PreferenceCleanup.cleanUp(getDefaultSharedPreferences(this));

        String theme = SettingsDAO.getTheme(getDefaultSharedPreferences(this));
        applySystemNightMode(theme);

        DataModel.getDataModel().init();
        UiDataModel.getUiDataModel().init();
        Controller.getController().init();
        Controller.getController().addEventTracker(new LogEventTracker());
        Controller.getController().updateShortcuts();
        // Minute and 5-minute signals of the 60-minute timer, also with the screen off.
        com.best.deskclock.timer.TimerSignals.start(this);

        if (SdkUtils.isAtLeastAndroid8()) {
            NotificationUtils.updateNotificationChannels(this);
        }

        registerActivityLifecycleCallbacks(this);

        initMightyFeatures();
    }

    /**
     * Schedules background work for the Mighty fork features (scheduled JSON backup and
     * calendar alarm scanning) that needs to happen once per process start.
     */
    private void initMightyFeatures() {
        try {
            if (JsonBackupManager.isScheduleEnabled(this)) {
                BackupWorker.schedulePeriodic(this, JsonBackupManager.getIntervalHours(this));
            }
            CalendarAlarmWorker.ensureScheduled(this);
            rescheduleAlarmsAfterForceStop();
            // The next alarm shown in the widgets follows the Wi-Fi of profiles with a Wi-Fi condition.
            NextAlarmWifiRefresher.start(this);
        } catch (Exception e) {
            LogUtils.e("DeskClockApplication: failed to schedule Mighty background work", e);
        }
    }

    /**
     * Android 8 to 14 delete all of the app's alarms on "Force stop" and don't tell the app when it
     * runs again; Android 15 and newer send BOOT_COMPLETED then. So on these versions the waiting
     * alarm instances are set again in the background at every process start (cheap, and safe to
     * repeat). Waits for the unlocked storage: before that, the database can't be read.
     */
    private void rescheduleAlarmsAfterForceStop() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM
            || !DeviceUtils.isUserUnlocked(this)) {
            return;
        }
        final Context context = getApplicationContext();
        AppExecutors.getDiskIO().execute(() -> {
            try {
                AlarmStateManager.rescheduleWaitingInstances(context);
            } catch (Exception e) {
                LogUtils.e("DeskClockApplication: failed to set the waiting alarms again", e);
            }
        });
    }

    @Override
    public void onActivityStarted(@NonNull Activity activity) {
        if (mStartedActivities == 0 && !mIsChangingConfiguration) {
            DataModel.getDataModel().setApplicationInForeground(true);
        }

        mIsChangingConfiguration = false;
        mStartedActivities++;
    }

    @Override
    public void onActivityStopped(@NonNull Activity activity) {
        mStartedActivities--;

        if (mStartedActivities == 0) {
            if (!activity.isChangingConfigurations()) {
                DataModel.getDataModel().setApplicationInForeground(false);
            } else {
                mIsChangingConfiguration = true;
            }
        }
    }

    @Override public void onActivityCreated(@NonNull Activity activity, Bundle savedInstanceState) {}
    @Override public void onActivityResumed(@NonNull Activity activity) {}
    @Override public void onActivityPaused(@NonNull Activity activity) {}
    @Override public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle outState) {}
    @Override public void onActivityDestroyed(@NonNull Activity activity) {}

    /**
     * Existing installs kept the previous default "nothing" for flip. Upgrade once to snooze
     * when the preference is still unset or still "0"; leave dismiss/disable choices alone.
     */
    private void migrateFlipActionDefaultToSnooze() {
        SharedPreferences prefs = getDefaultSharedPreferences(this);
        if (prefs.getBoolean(KEY_FLIP_SNOOZE_DEFAULT_APPLIED, false)) {
            return;
        }

        SharedPreferences.Editor editor = prefs.edit();
        final String current = prefs.getString(KEY_FLIP_ACTION, null);
        if (current == null || "0".equals(current)) {
            editor.putString(KEY_FLIP_ACTION, DEFAULT_FLIP_ACTION);
        }
        editor.putBoolean(KEY_FLIP_SNOOZE_DEFAULT_APPLIED, true).apply();
    }

    /**
     * Debug builds default to Orange so they can be told apart from the release app. Data that
     * was created by an older debug build still holds Blue ("11"), the old default, because the
     * settings screen stores its default when it is shown. Switch that over once; a colour the
     * user picks afterwards is kept.
     */
    public static void migrateDebugAccentToOrange(SharedPreferences prefs, boolean isDebugBuild) {
        if (!isDebugBuild) {
            return;
        }
        if (prefs.getBoolean(KEY_DEBUG_ORANGE_ACCENT_APPLIED, false)) {
            return;
        }
        SharedPreferences.Editor editor = prefs.edit();
        for (String key : new String[]{KEY_ACCENT_COLOR, KEY_NIGHT_ACCENT_COLOR}) {
            if (BLUE_ACCENT_COLOR.equals(prefs.getString(key, null))) {
                editor.putString(key, ORANGE_ACCENT_COLOR);
            }
        }
        editor.putBoolean(KEY_DEBUG_ORANGE_ACCENT_APPLIED, true).apply();
    }

    private void applySystemNightMode(String theme) {
        switch (theme) {
            case SYSTEM_THEME -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
            case LIGHT_THEME -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO);
            case DARK_THEME -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES);
        }
    }

    public static Context getAppContext() {
        return sInstance;
    }

    /** Names of the small preference files already moved to device storage in this process. */
    private static final java.util.Set<String> sMovedPreferences =
        java.util.Collections.synchronizedSet(new java.util.HashSet<>());

    /**
     * Returns a named {@link SharedPreferences} file in the device protected storage, the storage
     * Android allows before the phone is unlocked for the first time after a restart. Alarms ring
     * then too, so everything they read must live there: the normal storage throws until the
     * first unlock. A file kept in the normal storage by an older version is moved over once,
     * as soon as the phone is unlocked.
     */
    public static SharedPreferences getDeviceSharedPreferences(Context context, String name) {
        final Context appContext = context.getApplicationContext();
        if (!SdkUtils.isAtLeastAndroid7()) {
            return appContext.getSharedPreferences(name, Context.MODE_PRIVATE);
        }
        final Context storageContext = appContext.createDeviceProtectedStorageContext();
        if (!sMovedPreferences.contains(name)) {
            try {
                if (com.best.deskclock.utils.DeviceUtils.isUserUnlocked(appContext)) {
                    final File target = new File(storageContext.getDataDir(), "shared_prefs/" + name + ".xml");
                    if (!target.exists()) {
                        final File source = new File(appContext.getDataDir(), "shared_prefs/" + name + ".xml");
                        if (source.exists() && !storageContext.moveSharedPreferencesFrom(appContext, name)) {
                            LogUtils.w("Could not move preferences " + name + " to device storage");
                        }
                    }
                    sMovedPreferences.add(name);
                }
            } catch (RuntimeException e) {
                LogUtils.w("Could not move preferences " + name + " to device storage: " + e);
            }
        }
        return storageContext.getSharedPreferences(name, Context.MODE_PRIVATE);
    }

    /**
     * Returns the default {@link SharedPreferences} instance from the underlying storage context.
     */
    public static SharedPreferences getDefaultSharedPreferences(Context context) {
        final Context appContext = context.getApplicationContext();
        final Context storageContext;

        if (SdkUtils.isAtLeastAndroid7()) {
            // All N devices have split storage areas. Migrate the existing preferences into the new
            // device encrypted storage area if that has not yet occurred.
            storageContext = appContext.createDeviceProtectedStorageContext();
            final String name = appContext.getPackageName() + "_preferences";
            final String prefsFilename = storageContext.getDataDir() + "/shared_prefs/" + name + ".xml";
            final File prefs = new File(Objects.requireNonNull(Uri.parse(prefsFilename).getPath()));

            if (!prefs.exists()) {
                if (!storageContext.moveSharedPreferencesFrom(appContext, name)) {
                    LogUtils.wtf("Failed to migrate shared preferences");
                }
            }
        } else {
            storageContext = appContext;
        }

        return PreferenceManager.getDefaultSharedPreferences(storageContext);
    }

}
