/*
 * Copyright (C) 2016 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.controller;

import static com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.drawable.Icon;
import android.provider.AlarmClock;

import androidx.annotation.StringRes;
import androidx.annotation.WorkerThread;

import com.best.deskclock.DeskClock;
import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.data.Stopwatch;
import com.best.deskclock.data.StopwatchListener;
import com.best.deskclock.events.Events;
import com.best.deskclock.events.ShortcutEventTracker;
import com.best.deskclock.mighty.calendar.AlarmSeriesActivity;
import com.best.deskclock.mighty.calendar.MorningAgendaActivity;
import com.best.deskclock.mighty.calendar.CalendarProfileEditActivity;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.stopwatch.StopwatchService;
import com.best.deskclock.uidata.UiDataModel;
import com.best.deskclock.utils.DeviceUtils;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.Utils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

class ShortcutController {

    private final ComponentName mComponentName;
    private static final String SHORTCUT_TODAY = "shortcut_today_alarms";

    private final ShortcutManager mShortcutManager;

    ShortcutController() {
        Context appContext = DeskClockApplication.getAppContext();
        mComponentName = new ComponentName(appContext, DeskClock.class);
        mShortcutManager = appContext.getSystemService(ShortcutManager.class);
        Controller.getController().addEventTracker(new ShortcutEventTracker());
        DataModel.getDataModel().addStopwatchListener(new StopwatchWatcher());
    }

    void updateShortcuts() {
        Context appContext = Utils.getLocalizedContext(DeskClockApplication.getAppContext());

        if (!DeviceUtils.isUserUnlocked(appContext)) {
            return;
        }

        SharedPreferences prefs = getDefaultSharedPreferences(appContext);

        // The shortcuts are built here, where the data models may be read; ShortcutManager does
        // disk and binder work and runs in the background.
        final List<ShortcutInfo> dynamicShortcuts = new ArrayList<>();
        final List<String> disabledShortcutIds = new ArrayList<>();

        // The Calendar tab is always there, so this shortcut is too.
        dynamicShortcuts.add(createNewProfileShortcut());
        dynamicShortcuts.add(createTodayShortcut());
        dynamicShortcuts.add(createNewSeriesShortcut());

        if (SettingsDAO.isTimerTabVisible(prefs)) {
            dynamicShortcuts.add(createNewTimerShortcut());
        } else {
            disabledShortcutIds.add(UiDataModel.getUiDataModel().getShortcutId(R.string.category_timer, R.string.action_create));
        }

        if (SettingsDAO.isStopwatchTabVisible(prefs)) {
            dynamicShortcuts.add(createStopwatchShortcut());
        } else {
            disabledShortcutIds.add(UiDataModel.getUiDataModel().getShortcutId(R.string.category_stopwatch, R.string.action_start));
            disabledShortcutIds.add(UiDataModel.getUiDataModel().getShortcutId(R.string.category_stopwatch, R.string.action_pause));
        }

        final String disabledMessage = appContext.getString(R.string.shortcut_disabled);
        AppExecutors.getDiskIO().execute(() -> applyShortcuts(dynamicShortcuts, disabledShortcutIds, disabledMessage));
    }

    @WorkerThread
    private void applyShortcuts(List<ShortcutInfo> dynamicShortcuts, List<String> disabledShortcutIds,
                                String disabledMessage) {
        try {
            if (!mShortcutManager.setDynamicShortcuts(dynamicShortcuts)) {
                LogUtils.w("ShortcutController: Android refused the shortcuts for now (rate limit)");
            }

            if (!disabledShortcutIds.isEmpty()) {
                mShortcutManager.disableShortcuts(disabledShortcutIds, disabledMessage);
            }

            List<String> enabledShortcutIds = new ArrayList<>();
            for (ShortcutInfo info : dynamicShortcuts) {
                enabledShortcutIds.add(info.getId());
            }

            mShortcutManager.enableShortcuts(enabledShortcutIds);
        } catch (IllegalStateException e) {
            LogUtils.wtf(e);
        }
    }

    /**
     * Opens the editor for a new calendar profile, on top of the app so Back returns to it.
     */
    private ShortcutInfo createNewProfileShortcut() {
        Context appContext = Utils.getLocalizedContext(DeskClockApplication.getAppContext());

        final Intent main = new Intent(Intent.ACTION_MAIN)
            .setClass(appContext, DeskClock.class)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        final Intent edit = CalendarProfileEditActivity.createIntent(appContext, CalendarProfile.INVALID_ID)
            .setAction(Intent.ACTION_VIEW);
        final String shortcutId = UiDataModel.getUiDataModel().getShortcutId(R.string.category_alarm, R.string.action_create);

        return new ShortcutInfo.Builder(appContext, shortcutId)
            .setIcon(Icon.createWithResource(appContext, R.drawable.shortcut_new_profile))
            .setActivity(mComponentName)
            .setShortLabel(appContext.getString(R.string.shortcut_new_profile_short))
            .setLongLabel(appContext.getString(R.string.shortcut_new_profile_long))
            .setIntents(new Intent[]{main, edit})
            .setRank(0)
            .build();
    }

    /** Shows today's calendar alarms in a window (Settings > Morning agenda). */
    private ShortcutInfo createTodayShortcut() {
        Context appContext = Utils.getLocalizedContext(DeskClockApplication.getAppContext());

        final Intent today = MorningAgendaActivity.createIntent(appContext).setAction(Intent.ACTION_VIEW);
        return new ShortcutInfo.Builder(appContext, SHORTCUT_TODAY)
            .setIcon(Icon.createWithResource(appContext, R.drawable.shortcut_today))
            .setActivity(mComponentName)
            .setShortLabel(appContext.getString(R.string.shortcut_today_short))
            .setLongLabel(appContext.getString(R.string.shortcut_today_long))
            .setIntent(today)
            .setRank(1)
            .build();
    }

    /**
     * Opens the alarm series screen, on top of the app so Back returns to it. The screen itself
     * decides whether Create adds a new profile or uses one that already rings for the title.
     */
    private ShortcutInfo createNewSeriesShortcut() {
        Context appContext = Utils.getLocalizedContext(DeskClockApplication.getAppContext());

        final Intent main = new Intent(Intent.ACTION_MAIN)
            .setClass(appContext, DeskClock.class)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        final Intent series = AlarmSeriesActivity.createIntent(appContext)
            .setAction(Intent.ACTION_VIEW)
            .putExtra(Events.EXTRA_EVENT_LABEL, R.string.label_shortcut);
        final String shortcutId = UiDataModel.getUiDataModel().getShortcutId(R.string.category_alarm, R.string.action_create_series);

        return new ShortcutInfo.Builder(appContext, shortcutId)
            .setIcon(Icon.createWithResource(appContext, R.drawable.shortcut_new_series))
            .setActivity(mComponentName)
            .setShortLabel(appContext.getString(R.string.shortcut_new_series_short))
            .setLongLabel(appContext.getString(R.string.shortcut_new_series_long))
            .setIntents(new Intent[]{main, series})
            .setRank(2)
            .build();
    }

    private ShortcutInfo createNewTimerShortcut() {
        Context appContext = Utils.getLocalizedContext(DeskClockApplication.getAppContext());

        final Intent intent = new Intent(AlarmClock.ACTION_SET_TIMER)
            .setClass(appContext, HandleApiCalls.class)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(Events.EXTRA_EVENT_LABEL, R.string.label_shortcut);
        final String setTimerShortcut = UiDataModel.getUiDataModel().getShortcutId(R.string.category_timer, R.string.action_create);

        return new ShortcutInfo.Builder(appContext, setTimerShortcut)
            .setIcon(Icon.createWithResource(appContext, R.drawable.shortcut_new_timer))
            .setActivity(mComponentName)
            .setShortLabel(appContext.getString(R.string.shortcut_new_timer_short))
            .setLongLabel(appContext.getString(R.string.shortcut_new_timer_long))
            .setIntent(intent)
            .setRank(3)
            .build();
    }

    private ShortcutInfo createStopwatchShortcut() {
        Context appContext = Utils.getLocalizedContext(DeskClockApplication.getAppContext());

        final @StringRes int action = DataModel.getDataModel().getStopwatch().isRunning()
            ? R.string.action_pause
            : R.string.action_start;
        final String shortcutId = UiDataModel.getUiDataModel().getShortcutId(R.string.category_stopwatch, action);
        final ShortcutInfo.Builder shortcut = new ShortcutInfo.Builder(appContext, shortcutId)
            .setIcon(Icon.createWithResource(appContext, R.drawable.shortcut_stopwatch))
            .setActivity(mComponentName)
            .setRank(4);
        final Intent intent;

        if (DataModel.getDataModel().getStopwatch().isRunning()) {
            intent = new Intent(StopwatchService.ACTION_PAUSE_STOPWATCH).putExtra(Events.EXTRA_EVENT_LABEL, R.string.label_shortcut);
            shortcut.setShortLabel(appContext.getString(R.string.shortcut_pause_stopwatch_short)).setLongLabel(appContext.getString(R.string.shortcut_pause_stopwatch_long));
        } else {
            intent = new Intent(StopwatchService.ACTION_START_STOPWATCH).putExtra(Events.EXTRA_EVENT_LABEL, R.string.label_shortcut);
            shortcut.setShortLabel(appContext.getString(R.string.shortcut_start_stopwatch_short)).setLongLabel(appContext.getString(R.string.shortcut_start_stopwatch_long));
        }

        intent.setClass(appContext, HandleShortcuts.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

        return shortcut.setIntent(intent).build();
    }

    @WorkerThread
    private void updateShortcut(ShortcutInfo shortcut) {
        try {
            mShortcutManager.updateShortcuts(Collections.singletonList(shortcut));
        } catch (IllegalStateException e) {
            LogUtils.wtf(e);
        }
    }

    private class StopwatchWatcher implements StopwatchListener {
        @Override
        public void stopwatchUpdated(Stopwatch before, Stopwatch after) {
            Context context = DeskClockApplication.getAppContext();

            if (!DeviceUtils.isUserUnlocked(context)) {
                return;
            }

            final ShortcutInfo shortcut = createStopwatchShortcut();
            AppExecutors.getDiskIO().execute(() -> updateShortcut(shortcut));
        }

    }
}
