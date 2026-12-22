/*
 * Copyright (C) 2015 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock;

import static com.best.deskclock.settings.PreferencesDefaultValues.DARK_THEME;
import static com.best.deskclock.settings.PreferencesDefaultValues.LIGHT_THEME;
import static com.best.deskclock.settings.PreferencesDefaultValues.SYSTEM_THEME;
import static com.best.deskclock.settings.PreferencesDefaultValues.BLUE_ACCENT_COLOR;
import static com.best.deskclock.settings.PreferencesDefaultValues.ORANGE_ACCENT_COLOR;
import static com.best.deskclock.settings.PreferencesKeys.KEY_ACCENT_COLOR;
import static com.best.deskclock.settings.PreferencesKeys.KEY_NIGHT_ACCENT_COLOR;
import static com.best.deskclock.settings.PreferencesKeys.KEY_DEBUG_ORANGE_ACCENT_APPLIED;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.preference.PreferenceManager;

import com.best.deskclock.alarms.AlarmStateManager;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.controller.Controller;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.events.LogEventTracker;
import com.best.deskclock.mighty.backup.BackupWorker;
import com.best.deskclock.mighty.backup.PreferenceCleanup;
import com.best.deskclock.mighty.calendar.CalendarAlarmWorker;
import com.best.deskclock.mighty.backup.JsonBackupManager;
import com.best.deskclock.mighty.calendar.MorningAgenda;
import com.best.deskclock.mighty.calendar.NextAlarmWifiRefresher;
import com.best.deskclock.timer.TimerSignals;
import com.best.deskclock.uidata.UiDataModel;
import com.best.deskclock.utils.DeviceUtils;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.NotificationUtils;
import com.best.deskclock.utils.RingingScreens;
import com.best.deskclock.utils.SdkUtils;
import com.best.deskclock.widgets.BaseDigitalAppWidgetProvider;

import java.io.File;
import java.util.Collections;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.function.ObjIntConsumer;

public class DeskClockApplication extends Application implements Application.ActivityLifecycleCallbacks {

    private static DeskClockApplication sInstance;

    private int mStartedActivities = 0;
    private boolean mIsChangingConfiguration = false;

    @Override
    public void onCreate() {
        super.onCreate();

        sInstance = this;

        migrateDebugAccentToOrange(getDefaultSharedPreferences(this), BuildConfig.IS_DEBUG_BUILD);
        // Renamed settings and leftovers of removed features.
        PreferenceCleanup.cleanUp(getDefaultSharedPreferences(this));
        LogUtils.deleteLogFileIfOff(this);

        String theme = SettingsDAO.getTheme(getDefaultSharedPreferences(this));
        applySystemNightMode(theme);

        DataModel.getDataModel().init();
        UiDataModel.getUiDataModel().init();
        Controller.getController().init();
        Controller.getController().addEventTracker(new LogEventTracker());
        // Minute and 5-minute signals of the 60-minute timer, also with the screen off.
        TimerSignals.start(this);

        updateAfterChange(this);

        registerActivityLifecycleCallbacks(this);

        initMightyFeatures();
    }

    /**
     * Schedules background work for the Mighty fork features (calendar alarm scanning, morning
     * agenda) that needs to happen once per process start.
     */
    private void initMightyFeatures() {
        try {
            CalendarAlarmWorker.ensureScheduled(this);
            // Settings > Morning agenda and the Today widget's refresh at midnight.
            MorningAgenda.schedule(this);
            // The widgets' refresh at the end of the statistics' "Off until" (#113).
            com.best.deskclock.mighty.calendar.WidgetStats.schedule(this);
            // Task lists closed before they were done come back (#114); its wake-up is gone after a restart.
            com.best.deskclock.mighty.tasklist.TaskListBringBack.schedule(this);
            rescheduleAlarmsAfterForceStop();
            // The next alarm shown in the widgets follows the Wi-Fi of profiles with a Wi-Fi condition.
            NextAlarmWifiRefresher.start(this);
        } catch (Exception e) {
            LogUtils.e("DeskClockApplication: failed to schedule Mighty background work", e);
        }
    }

    /** Device storage, not a setting: not in the JSON backup (Android's backup restores it). */
    private static final String APP_START_PREFS = "app_start";
    private static final String KEY_LAST_START = "last_start";

    /** Sets the periodic backup work; a test replaces it to make it fail (#107). */
    @VisibleForTesting
    public static ObjIntConsumer<Context> sScheduleBackup = BackupWorker::schedulePeriodic;

    /**
     * Sets the shortcuts, the notification channels and the scheduled backup again, but only
     * after an update or a change of language (#103): the process starts many times a day, and
     * these keep their state in Android between starts. The settings screens set the backup work
     * when its setting changes; {@code DeskClock.onStart} and {@code AlarmInitReceiver} (new
     * language) keep setting the shortcuts.
     *
     * @return {@code true} if it set them
     */
    @VisibleForTesting
    public static boolean updateAfterChange(Context context) {
        final SharedPreferences prefs = getDeviceSharedPreferences(context, APP_START_PREFS);
        final String stamp = appStartStamp(context);
        if (stamp.equals(prefs.getString(KEY_LAST_START, null))) {
            return false;
        }
        Controller.getController().updateShortcuts();
        NotificationUtils.updateNotificationChannels(context);
        BaseDigitalAppWidgetProvider.cancelOldDayChangeCallback(context);
        boolean backupScheduled = true;
        try {
            if (JsonBackupManager.isScheduleEnabled(context)) {
                sScheduleBackup.accept(context, JsonBackupManager.getIntervalHours(context));
            }
        } catch (Exception e) {
            // Keep the old stamp, so the next start tries again (#107).
            backupScheduled = false;
            LogUtils.e("DeskClockApplication: failed to schedule the backup", e);
        }
        // Before the first unlock the shortcuts can't be set: try again at the next start.
        if (backupScheduled && DeviceUtils.isUserUnlocked(context)) {
            prefs.edit().putString(KEY_LAST_START, stamp).apply();
        }
        return true;
    }

    /**
     * Makes the next start run {@link #updateAfterChange} again. Called after a restore: an
     * Android restore brings back the stamp (device preferences are in the backup) but not the
     * backup work, which can't be set during the restore (#103).
     */
    public static void forgetAppStart(Context context) {
        getDeviceSharedPreferences(context, APP_START_PREFS).edit().remove(KEY_LAST_START).apply();
    }

    /**
     * The version, the time of its install (a new debug build can keep the version code) and the
     * languages of the system and the app.
     */
    private static String appStartStamp(Context context) {
        long installed = 0;
        try {
            installed = context.getPackageManager()
                .getPackageInfo(context.getPackageName(), 0).lastUpdateTime;
        } catch (PackageManager.NameNotFoundException ignored) {
            // Can't happen for the app itself; the version code still tells an update.
        }
        return BuildConfig.VERSION_CODE + "|" + installed
            + "|" + context.getResources().getConfiguration().getLocales().toLanguageTags()
            + "|" + AppCompatDelegate.getApplicationLocales().toLanguageTags();
    }

    /**
     * Android 8 to 14 delete all of the app's alarms on "Force stop" and don't tell the app when it
     * runs again; Android 15 and newer send BOOT_COMPLETED then. So on these versions the waiting
     * alarm instances are set again in the background at a process start, but only if the app's
     * marker alarm is gone, so they really were deleted (#88): the process starts many times a day.
     * Waits for the unlocked storage: before that, the database can't be read.
     */
    private void rescheduleAlarmsAfterForceStop() {
        if (SdkUtils.isAtLeastAndroid15()
            || !DeviceUtils.isUserUnlocked(this)) {
            return;
        }
        // A running timer lost its expiry alarm too (#97). Only with a running timer it sets
        // that alarm again, on the main thread.
        DataModel.getDataModel().rearmTimersIfLost();
        final Context context = getApplicationContext();
        AppExecutors.getDiskIO().execute(() -> {
            try {
                if (!AlarmStateManager.wereAlarmsLost(context)) {
                    return;
                }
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
        // An alarm or timer that rings now may open its screen at once (#106).
        RingingScreens.onAppShown();
    }

    @Override
    public void onActivityStopped(@NonNull Activity activity) {
        mStartedActivities--;

        if (mStartedActivities == 0) {
            if (!activity.isChangingConfigurations()) {
                DataModel.getDataModel().setApplicationInForeground(false);
                // The ringing screen opens again when the app comes back to the front (#102).
                RingingScreens.onAppHidden();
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
    private static final Set<String> sMovedPreferences =
        Collections.synchronizedSet(new HashSet<>());

    /**
     * Returns a named {@link SharedPreferences} file in the device protected storage, the storage
     * Android allows before the phone is unlocked for the first time after a restart. Alarms ring
     * then too, so everything they read must live there: the normal storage throws until the
     * first unlock. A file kept in the normal storage by an older version is moved over once,
     * as soon as the phone is unlocked.
     */
    public static SharedPreferences getDeviceSharedPreferences(Context context, String name) {
        final Context appContext = context.getApplicationContext();
        final Context storageContext = appContext.createDeviceProtectedStorageContext();
        if (!sMovedPreferences.contains(name)) {
            try {
                if (DeviceUtils.isUserUnlocked(appContext)) {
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

        return PreferenceManager.getDefaultSharedPreferences(storageContext);
    }

}
