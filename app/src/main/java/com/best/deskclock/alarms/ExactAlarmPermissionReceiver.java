// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.alarms;

import android.app.AlarmManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.PermissionUtils;

/**
 * Android 12/12L: turning "Alarms & reminders" off deletes all of the app's alarms. When it is
 * allowed again, Android sends this broadcast; the waiting alarm instances are set again, as
 * after a restart.
 */
public class ExactAlarmPermissionReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (!AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED.equals(intent.getAction())
            || !PermissionUtils.canScheduleExactAlarms(context)) {
            return;
        }
        LogUtils.i("Exact alarm access granted: setting the waiting alarms again");
        // A running timer lost its expiry alarm too (#97); its PendingIntent stays, so no lookup.
        DataModel.getDataModel().rearmTimers();
        final PendingResult result = goAsync();
        final Context appContext = context.getApplicationContext();
        AppExecutors.getDiskIO().execute(() -> {
            try {
                AlarmStateManager.rescheduleWaitingInstances(appContext);
            } finally {
                result.finish();
            }
        });
    }
}
