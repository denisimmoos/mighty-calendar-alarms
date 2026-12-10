// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.widgets;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * The bell of the Today widget: switches between the whole day and the alarms still to come.
 * Its own receiver, not exported: the widget provider must be reachable by the launcher, so any
 * app could send it this action.
 */
public class TodayWidgetModeReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        TodayAppWidgetProvider.toggleMode(context);
    }
}
