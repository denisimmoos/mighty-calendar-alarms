// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.base;

import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;

import com.best.deskclock.alarms.AlarmStateManager;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.widgets.QuietTimeAppWidgetProvider;

/**
 * BroadcastReceiver triggered when the application package is replaced
 * (typically after an update). This receiver is responsible for restoring
 * all scheduled alarms by re-registering every existing AlarmInstance, and it
 * redraws the Quick Settings tiles and the Quiet time widget.
 * <p>
 * Since updating the app invalidates existing PendingIntents, this ensures
 * that all alarms continue to function normally after the update.
 * <p>
 * Note: This receiver must not be directBootAware, as
 * ACTION_MY_PACKAGE_REPLACED is only delivered to receivers running in
 * credential-protected storage.
 */
public class PackageReplacedReceiver extends BroadcastReceiver {

    /** Longest the phone stays awake for the update broadcast. */
    private static final long RECEIVER_WAKE_LOCK_TIMEOUT_MS = 10 * 60 * 1000L;

    @SuppressLint("Wakelock")
    @Override
    public void onReceive(Context context, Intent intent) {
        if (!Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) {
            return;
        }

        LogUtils.i("MY_PACKAGE_REPLACED received");

        final PendingResult result = goAsync();
        final PowerManager.WakeLock wl = AlarmAlertWakeLock.createPartialWakeLock(context);
        // A limit, so a check that hangs can never keep the phone awake.
        wl.acquire(RECEIVER_WAKE_LOCK_TIMEOUT_MS);

        AppExecutors.getDiskIO().execute(() -> {
            try {
                // Update all the alarm instances
                AlarmStateManager.fixAlarmInstances(context);
                // The Quick Settings tiles keep the look of the old version until they are asked
                // to refresh (#110), and so does the Quiet time widget.
                QuietTimeAppWidgetProvider.refresh(context);
            } finally {
                result.finish();
                if (wl.isHeld()) {
                    wl.release();
                }
                LogUtils.v("PackageReplacedReceiver finished");
            }
        });
    }
}
