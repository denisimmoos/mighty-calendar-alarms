// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.widgets;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.best.deskclock.mighty.mute.GlobalMuteController;

/**
 * The buttons of the Quiet time widget, and its refresh at an end time. Not exported: the widget
 * provider must be reachable by the launcher, so any app could send it these actions.
 */
public class QuietTimeWidgetReceiver extends BroadcastReceiver {

    static final String ACTION_TOGGLE_MUTE = "com.best.deskclock.widgets.QUIET_TOGGLE_MUTE";
    static final String ACTION_TOGGLE_OFF = "com.best.deskclock.widgets.QUIET_TOGGLE_OFF";
    static final String ACTION_REFRESH = "com.best.deskclock.widgets.QUIET_REFRESH";

    static PendingIntent toggle(Context context, String action) {
        return PendingIntent.getBroadcast(context, action.hashCode(),
            new Intent(context, QuietTimeWidgetReceiver.class).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        final String action = intent.getAction();
        if (ACTION_TOGGLE_MUTE.equals(action)) {
            // As the switch in Settings: on until switched off, with the mode chosen last.
            if (GlobalMuteController.isActive(context)) {
                GlobalMuteController.disable(context);
            } else {
                GlobalMuteController.enableUntil(context, GlobalMuteController.FOREVER,
                    GlobalMuteController.getLastMode(context));
            }
            QuietTimeAppWidgetProvider.refreshAfterChange(context);
        } else if (ACTION_TOGGLE_OFF.equals(action)) {
            if (GlobalMuteController.isOffActive(context)) {
                GlobalMuteController.disableOff(context);
            } else {
                GlobalMuteController.offUntil(context, GlobalMuteController.FOREVER);
            }
            QuietTimeAppWidgetProvider.refreshAfterChange(context);
        } else if (ACTION_REFRESH.equals(action)) {
            QuietTimeAppWidgetProvider.refresh(context);
        }
    }
}
