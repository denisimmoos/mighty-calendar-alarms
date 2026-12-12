/*
 * Copyright (C) 2007 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.alarms;

import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;

import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.mighty.calendar.CalendarAlarmTimes;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.utils.LogUtils;

import java.util.Calendar;

/**
 * Dismisses or snoozes an alarm when the system's power-off alarm app reports that the user did so
 * while the phone was off. The manifest protects it with that app's permission, so no other app
 * can change the state of an alarm.
 */
public class PowerOffAlarmReceiver extends BroadcastReceiver {

    static final String ACTION_UPDATE_ALARM_STATUS = "org.codeaurora.poweroffalarm.action.UPDATE_ALARM";

    private static final int SNOOZE_STATUS = 2;
    private static final int DISMISS_STATUS = 3;

    private static final String STATUS = "status";
    private static final String TIME = "time";
    private static final String SNOOZE_TIME = "snooze_time";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (!ACTION_UPDATE_ALARM_STATUS.equals(intent.getAction())) {
            return;
        }
        LogUtils.i("PowerOffAlarmReceiver " + intent.getAction());

        final long alarmTime = intent.getLongExtra(TIME, 0L);
        final int alarmStatus = intent.getIntExtra(STATUS, 0);
        if (alarmTime != 0) {
            final ContentResolver cr = context.getContentResolver();
            AlarmInstance alarmInstance = null;
            for (AlarmInstance instance : AlarmInstance.getInstances(cr, null)) {
                if (instance.getAlarmTime().getTimeInMillis() == alarmTime) {
                    alarmInstance = instance;
                    break;
                }
            }

            if (alarmInstance != null) {
                if (alarmStatus == DISMISS_STATUS) {
                    AlarmStateManager.setDismissState(context, alarmInstance);
                } else if (alarmStatus == SNOOZE_STATUS) {
                    final long snoozeTime = intent.getLongExtra(SNOOZE_TIME, 0L);
                    if (snoozeTime > System.currentTimeMillis()) {
                        AlarmNotifications.clearNotification(context, alarmInstance);
                        final Calendar c = Calendar.getInstance();
                        c.setTimeInMillis(snoozeTime);
                        alarmInstance.setAlarmTime(c);
                        alarmInstance.mAlarmState = AlarmInstance.SNOOZE_STATE;
                        alarmInstance.updateInstance(cr);
                        CalendarAlarmTimes.setRealTime(context, alarmInstance);
                    }
                }
            }
        }

        final PendingResult result = goAsync();
        AppExecutors.getDiskIO().execute(() -> {
            try {
                AlarmStateManager.fixAlarmInstances(context);
            } finally {
                result.finish();
            }
        });
    }
}
