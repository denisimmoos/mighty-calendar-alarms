// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.widgets;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.WidgetUtils;

/**
 * This class is responsible for handling the daily update of app widgets at midnight
 * and more mainly the widgets that display the date.
 *
 */
public class DailyWidgetUpdateReceiver extends BroadcastReceiver {

    private static final LogUtils.Logger LOGGER = new LogUtils.Logger("WidgetUpdateReceiver");

    @Override
    public void onReceive(Context context, Intent intent) {
        LOGGER.i("onReceive:" + intent);

        // Reschedule the alarm for the next day at midnight
        WidgetUtils.scheduleDailyWidgetUpdate(context, DailyWidgetUpdateReceiver.class);

        // The date, and "Today" or "Tomorrow" of the next alarm, on all widgets that show them.
        final PendingResult result = goAsync();
        WidgetUtils.updateDigitalWidgets(context, result == null ? null : result::finish);
    }

}
