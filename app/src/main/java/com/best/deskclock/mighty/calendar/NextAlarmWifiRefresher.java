// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.wifi.WifiManager;

import androidx.core.content.ContextCompat;

import com.best.deskclock.alarms.AlarmStateManager;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.utils.AlarmUtils;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.WidgetUtils;

/**
 * The widgets and the Clock tab show the next alarm that will ring. An alarm of a profile that
 * only rings near certain Wi-Fi networks rings or stays quiet depending on where the phone is,
 * so the shown alarm changes when the phone comes near such a network or leaves it. This
 * listens for Wi-Fi changes while the app's process runs and updates the widgets when the next
 * ringing alarm changes. Each calendar check refreshes them too, so a stale widget is fixed at
 * the latest at the next check.
 */
public final class NextAlarmWifiRefresher {

    /** Wi-Fi changes come in bursts (scan results, connecting); check once they settle. */
    private static final long SETTLE_MS = 2_000;

    private static boolean sStarted;
    /** The alarm instance the widgets were last told about, -2 before the first check. */
    private static long sLastShown = -2;

    private static final Runnable CHECK = NextAlarmWifiRefresher::postCheck;

    private NextAlarmWifiRefresher() {
    }

    /** Starts listening for Wi-Fi changes. Call once per process, on the main thread. */
    public static void start(Context context) {
        if (sStarted) {
            return;
        }
        sStarted = true;
        final Context appContext = context.getApplicationContext();
        final IntentFilter filter = new IntentFilter();
        filter.addAction(WifiManager.WIFI_STATE_CHANGED_ACTION);
        filter.addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION);
        filter.addAction(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        try {
            ContextCompat.registerReceiver(appContext, new BroadcastReceiver() {
                @Override
                public void onReceive(Context c, Intent intent) {
                    sAppContext = appContext;
                    AppExecutors.getMainThread().removeCallbacks(CHECK);
                    AppExecutors.getMainThread().postDelayed(CHECK, SETTLE_MS);
                }
            }, filter, ContextCompat.RECEIVER_NOT_EXPORTED);
        } catch (RuntimeException e) {
            LogUtils.e("NextAlarmWifiRefresher: could not listen for Wi-Fi changes", e);
        }
    }

    private static Context sAppContext;

    private static void postCheck() {
        final Context context = sAppContext;
        if (context != null) {
            AppExecutors.getDiskIO().execute(() -> refreshIfChanged(context));
        }
    }

    /**
     * Updates the widgets and the Clock tab if the next alarm that will ring is another one than
     * last time. Reads the database, so call it off the main thread.
     */
    public static void refreshIfChanged(Context context) {
        try {
            if (!hasWifiProfile(context)) {
                return;
            }
            final AlarmInstance next = AlarmStateManager.getNextRingingAlarm(context);
            final long id = next == null ? -1 : next.mId;
            synchronized (NextAlarmWifiRefresher.class) {
                if (id == sLastShown) {
                    return;
                }
                sLastShown = id;
            }
            LogUtils.i("NextAlarmWifiRefresher: next ringing alarm is now " + id);
            AppExecutors.getMainThread().post(() -> {
                final Intent changed = new Intent(AlarmUtils.ACTION_NEXT_ALARM_CHANGED_BY_CLOCK);
                changed.setPackage(context.getPackageName());
                context.sendBroadcast(changed);
                WidgetUtils.updateAllDigitalWidgets(context);
            });
        } catch (RuntimeException e) {
            LogUtils.e("NextAlarmWifiRefresher: could not check the next alarm", e);
        }
    }

    private static boolean hasWifiProfile(Context context) {
        for (CalendarProfile profile : CalendarProfile.getProfiles(context.getContentResolver())) {
            if (profile.enabled && profile.wifiCheck) {
                return true;
            }
        }
        return false;
    }
}
