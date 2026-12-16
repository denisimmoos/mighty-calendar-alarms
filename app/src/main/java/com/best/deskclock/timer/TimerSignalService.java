// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.timer;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.IBinder;
import android.os.PowerManager;

import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;

import com.best.deskclock.R;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.SdkUtils;

/**
 * Keeps the app running and the processor awake while a 60-minute timer with minute or
 * 5-minute signals runs, so {@link TimerSignals} plays them on time also in deep sleep.
 * Chosen over setAlarmClock, which would show the beeps as the phone's next alarm.
 * Started and stopped only by {@link TimerSignals}.
 */
public class TimerSignalService extends Service {

    private static final String CHANNEL_ID = "timer_signals";
    private static final int NOTIFICATION_ID = 0x7153;
    /** Renewed at every check of {@link TimerSignals} (issue #52); a safety net so the phone is never kept awake for good. */
    static final long WAKE_LOCK_TIMEOUT_MS = 70 * 60 * 1000L;

    private static boolean sRunning;

    /** Static, so {@link #renew()} reaches it from {@link TimerSignals}. */
    private static PowerManager.WakeLock sWakeLock;

    static void start(Context context) {
        if (sRunning) {
            return;
        }
        try {
            ContextCompat.startForegroundService(context, new Intent(context, TimerSignalService.class));
            sRunning = true;
        } catch (RuntimeException e) {
            // Android 12+ refuses a foreground service from the background, unless the app is
            // exempt from battery optimization. The signals then only play while the app runs.
            LogUtils.w("TimerSignalService: could not start", e);
        }
    }

    /**
     * Keeps the processor awake for another {@link #WAKE_LOCK_TIMEOUT_MS} while the service runs.
     * Without it the lock ran out after 70 minutes, also when signals were still due: a timer
     * longer than the 60-minute face, or timers one after the other (issue #52).
     */
    static void renew() {
        if (sRunning && sWakeLock != null) {
            sWakeLock.acquire(WAKE_LOCK_TIMEOUT_MS);
        }
    }

    static void stop(Context context) {
        if (!sRunning) {
            return;
        }
        sRunning = false;
        context.stopService(new Intent(context, TimerSignalService.class));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            enterForeground();
        } catch (RuntimeException e) {
            // Refused (ForegroundServiceStartNotAllowedException on Android 12+): stop instead of
            // crashing the app. The signals then only play while the app runs, as when the start
            // itself is refused; the next timer tries again (#108).
            LogUtils.w("TimerSignalService: could not enter the foreground", e);
            sRunning = false;
            stopSelf();
            return START_NOT_STICKY;
        }
        if (sWakeLock == null) {
            final PowerManager pm = getSystemService(PowerManager.class);
            sWakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MCA:TimerSignals");
            sWakeLock.setReferenceCounted(false);
        }
        sWakeLock.acquire(WAKE_LOCK_TIMEOUT_MS);
        // Started again with the next timer if Android stops it.
        return START_NOT_STICKY;
    }

    /** Overridden by a test to act as Android refusing the foreground start. */
    @VisibleForTesting
    void enterForeground() {
        ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(),
            SdkUtils.isAtLeastAndroid14() ? ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE : 0);
    }

    @Override
    public void onDestroy() {
        sRunning = false;
        if (sWakeLock != null && sWakeLock.isHeld()) {
            sWakeLock.release();
        }
        sWakeLock = null;
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private Notification buildNotification() {
        final NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL_ID,
            getString(R.string.timer_signals_channel), NotificationManager.IMPORTANCE_MIN));
        final Intent open = getPackageManager().getLaunchIntentForPackage(getPackageName());
        final PendingIntent content = open == null ? null
            : PendingIntent.getActivity(this, NOTIFICATION_ID, open, PendingIntent.FLAG_IMMUTABLE);
        return new NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tab_timer_static)
            .setContentTitle(getString(R.string.timer_signals_notification))
            .setContentIntent(content)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build();
    }
}
