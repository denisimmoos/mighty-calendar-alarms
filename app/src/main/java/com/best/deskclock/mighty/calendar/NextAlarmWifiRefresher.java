// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.wifi.WifiManager;

import androidx.annotation.VisibleForTesting;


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
    /** The alarm instance the widgets last showed, -2 if not known yet in this process. */
    private static long sLastShown = -2;
    /** Which Wi-Fi profiles were quiet at the last check, {@code null} before the first one. */
    private static String sLastWifiState;

    /** Device prefs: the shown alarm survives the process, which starts many times a day (#89). */
    private static final String PREFS = "next_alarm_wifi";
    private static final String KEY_LAST_SHOWN = "last_shown";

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
            CalendarWifi.registerSystemReceiver(appContext, new BroadcastReceiver() {
                @Override
                public void onReceive(Context c, Intent intent) {
                    // Registering delivers the last Wi-Fi state at once: nothing has changed (#89).
                    if (isInitialStickyBroadcast()) {
                        return;
                    }
                    sAppContext = appContext;
                    AppExecutors.getMainThread().removeCallbacks(CHECK);
                    AppExecutors.getMainThread().postDelayed(CHECK, SETTLE_MS);
                }
            }, filter);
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
            final String wifiState = wifiState(context);
            if (wifiState.isEmpty()) {
                return;
            }
            synchronized (NextAlarmWifiRefresher.class) {
                // Scan results come every few minutes while the screen is on. Only a change of
                // which profiles are near their networks can change the next alarm (#89).
                if (wifiState.equals(sLastWifiState)) {
                    return;
                }
                sLastWifiState = wifiState;
            }
            final AlarmInstance next = AlarmStateManager.getNextRingingAlarm(context);
            final long id = next == null ? -1 : next.mId;
            if (!noteShown(context, id)) {
                return;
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

    /**
     * Remembers the alarm the widgets show now. The widget update calls it too, so a change of
     * the next alarm by a calendar check is known here as well.
     *
     * @return {@code true} if it differs from the one shown before
     */
    public static boolean noteShown(Context context, long instanceId) {
        synchronized (NextAlarmWifiRefresher.class) {
            if (sLastShown == -2) {
                sLastShown = prefs(context).getLong(KEY_LAST_SHOWN, -2);
            }
            if (instanceId == sLastShown) {
                return false;
            }
            sLastShown = instanceId;
        }
        prefs(context).edit().putLong(KEY_LAST_SHOWN, instanceId).apply();
        return true;
    }

    private static android.content.SharedPreferences prefs(Context context) {
        return com.best.deskclock.DeskClockApplication.getDeviceSharedPreferences(context, PREFS);
    }

    /**
     * @return for each switched-on profile with a Wi-Fi condition whether it stays quiet right
     * now, as text to compare, empty if there is none. Reads the profiles and the last scan, no
     * calendar.
     */
    @VisibleForTesting
    static String wifiState(Context context) {
        final StringBuilder state = new StringBuilder();
        for (CalendarProfile profile : CalendarProfile.getProfiles(context.getContentResolver())) {
            if (profile.enabled && profile.wifiCheck) {
                state.append(profile.id)
                    .append(CalendarWifiGate.isSkipping(CalendarWifiGate.status(context, profile, false)) ? 'q' : 'r')
                    .append(',');
            }
        }
        return state.toString();
    }

    @VisibleForTesting
    static void resetForTest() {
        synchronized (NextAlarmWifiRefresher.class) {
            sLastShown = -2;
            sLastWifiState = null;
        }
    }
}
