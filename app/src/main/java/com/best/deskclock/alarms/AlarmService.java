/*
 * Copyright (C) 2013 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.alarms;

import static com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;

import com.best.deskclock.mighty.calendar.CalendarAlarmLog;
import com.best.deskclock.R;
import com.best.deskclock.base.AlarmAlertWakeLock;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.events.Events;
import com.best.deskclock.mighty.mute.GlobalMuteController;
import com.best.deskclock.mighty.stats.DeviceStats;
import com.best.deskclock.provider.Alarm;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.utils.DeviceUtils;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.RingingScreens;
import com.best.deskclock.utils.SdkUtils;

import java.util.Arrays;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BiConsumer;

/**
 * This service is in charge of starting/stopping the alarm. It will bring up and manage the
 * {@link AlarmActivity} as well as {@link AlarmKlaxon}.
 * <p>
 * Registers a broadcast receiver to listen for snooze/dismiss intents. The broadcast receiver
 * exits early if AlarmActivity is bound to prevent double-processing of the snooze/dismiss intents.
 */
public class AlarmService extends Service {

    /**
     * AlarmActivity and AlarmService (when unbound) listen for this broadcast intent from this
     * app to snooze the alarm (after ALARM_ALERT_ACTION and before ALARM_DONE_ACTION).
     */
    public static final String ALARM_SNOOZE_ACTION = "com.best.deskclock.ALARM_SNOOZE";

    /**
     * AlarmActivity and AlarmService listen for this broadcast intent from this app to dismiss
     * the alarm (after ALARM_ALERT_ACTION and before ALARM_DONE_ACTION).
     */
    public static final String ALARM_DISMISS_ACTION = "com.best.deskclock.ALARM_DISMISS";

    /**
     * AlarmActivity and AlarmService listen for this broadcast intent from this app to
     * permanently disable a repeating alarm while it is firing.
     */
    public static final String ALARM_DISABLE_ACTION = "com.best.deskclock.ALARM_DISABLE";

    /**
     * A private action sent by AlarmService when the alarm has started.
     */
    private static final String ALARM_ALERT_ACTION = "com.best.deskclock.ALARM_ALERT";

    /**
     * A public action sent by AlarmService when the alarm has stopped for any reason.
     */
    public static final String ALARM_DONE_ACTION = "com.best.deskclock.ALARM_DONE";

    /**
     * Private action used to stop an alarm with this service.
     */
    static final String STOP_ALARM_ACTION = "com.best.deskclock.STOP_ALARM";


    /**
     * Constant for No action
     */
    private static final int ALARM_NO_ACTION = 0;

    /**
     * Constant for Snooze
     */
    private static final int ALARM_SNOOZE = 1;

    /**
     * Constant for Dismiss
     */
    private static final int ALARM_DISMISS = 2;

    /**
     * Constant for permanently disabling a repeating alarm
     */
    private static final int ALARM_DISABLE = 3;

    /**
     * Binder given to AlarmActivity.
     */
    private final IBinder mBinder = new Binder();

    /**
     * Whether the service is currently bound to AlarmActivity
     */
    private boolean mIsBound = false;

    /**
     * Whether the receiver is currently registered
     */
    private boolean mIsRegistered = false;

    private SharedPreferences mPrefs;
    private CameraManager mCameraManager;
    private String mCameraId;
    private boolean mFlashState = false;
    private boolean mIsFlashActive = false;
    private boolean mIsUserFlashlightOn = false;
    private CameraManager.TorchCallback mTorchCallback;
    private Handler mHandler;
    private Runnable mFlashRunnable;

    private AlarmInstance mCurrentAlarm = null;

    /** Id of the alarm instance that rings now, or -1; read by the app when it is opened. */
    private static volatile long sRingingInstanceId = -1;

    /**
     * Decisions before an alarm rings (calendar rules, Wi-Fi), off the main thread and in order.
     * Shared by all service instances: the service can be stopped and created again meanwhile.
     */
    static final ExecutorService FIRE_DECISIONS =
        Executors.newSingleThreadExecutor();
    /** Longer than the longest wait for a Wi-Fi scan; a safety net, released when decided. */
    private static final long FIRE_DECISION_WAKE_LOCK_MS = 30_000L;
    private final Handler mMainHandler = new Handler(Looper.getMainLooper());
    /** Alarms whose decision before ringing is still running. */
    private int mPendingFires = 0;
    private boolean mDestroyed = false;

    private final BroadcastReceiver mActionsReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            final String action = intent.getAction();
            LogUtils.i("AlarmService received intent %s", action);
            if (mCurrentAlarm == null || mCurrentAlarm.mAlarmState != AlarmInstance.FIRED_STATE) {
                LogUtils.i("No valid firing alarm");
                return;
            }

            if (mIsBound) {
                LogUtils.i("AlarmActivity bound; AlarmService no-op");
                return;
            }

            if (action != null) {
                switch (action) {
                    case ALARM_SNOOZE_ACTION -> {
                        // Set the alarm state to snooze.
                        // If this broadcast receiver is handling the snooze intent then AlarmActivity
                        // must not be showing, so always show snooze toast.
                        CalendarAlarmLog.withSource(CalendarAlarmLog.SOURCE_OTHER, () ->
                            AlarmStateManager.setSnoozeState(context, mCurrentAlarm, true));
                        Events.sendAlarmEvent(R.string.action_snooze, R.string.label_intent);
                    }
                    case ALARM_DISMISS_ACTION -> {
                        // Set the alarm state to dismissed.
                        CalendarAlarmLog.withSource(CalendarAlarmLog.SOURCE_OTHER, () ->
                            AlarmStateManager.deleteInstanceAndUpdateParent(context, mCurrentAlarm, true));
                        Events.sendAlarmEvent(R.string.action_dismiss, R.string.label_intent);
                    }
                    case ALARM_DISABLE_ACTION -> {
                        CalendarAlarmLog.withSource(CalendarAlarmLog.SOURCE_OTHER, () ->
                            AlarmStateManager.deleteInstanceAndDisableParent(context, mCurrentAlarm, true));
                        Events.sendAlarmEvent(R.string.action_disable, R.string.label_intent);
                    }
                }
            }
        }
    };

    private SensorManager mSensorManager;
    private int mFlipAction;
    private final ResettableSensorEventListener mFlipListener = new ResettableSensorEventListener() {
        // Accelerometers are not quite accurate.
        private static final float GRAVITY_UPPER_THRESHOLD = 1.3f * SensorManager.STANDARD_GRAVITY;
        private static final float GRAVITY_LOWER_THRESHOLD = 0.7f * SensorManager.STANDARD_GRAVITY;
        private static final int SENSOR_SAMPLES = 3;
        private final boolean[] mSamples = new boolean[SENSOR_SAMPLES];
        private boolean mStopped;
        private boolean mWasFaceUp;
        private int mSampleIndex;

        @Override
        public void onAccuracyChanged(Sensor sensor, int acc) {
        }

        @Override
        public void reset() {
            mWasFaceUp = false;
            mStopped = false;
            Arrays.fill(mSamples, false);
        }

        private boolean filterSamples() {
            boolean allPass = true;
            for (boolean sample : mSamples) {
                allPass = allPass && sample;
            }

            return allPass;
        }

        @Override
        public void onSensorChanged(SensorEvent event) {
            // Add a sample overwriting the oldest one. Several samples are used to avoid
            // the erroneous values the sensor sometimes returns.
            float z = event.values[2];

            if (mStopped) {
                return;
            }

            if (!mWasFaceUp) {
                // Check if its face up enough.
                mSamples[mSampleIndex] = (z > GRAVITY_LOWER_THRESHOLD) &&
                    (z < GRAVITY_UPPER_THRESHOLD);

                // Face up
                if (filterSamples()) {
                    mWasFaceUp = true;
                    Arrays.fill(mSamples, false);
                }
            } else {
                // Check if its face down enough.
                mSamples[mSampleIndex] = (z < -GRAVITY_LOWER_THRESHOLD) &&
                    (z > -GRAVITY_UPPER_THRESHOLD);

                // Face down
                if (filterSamples()) {
                    mStopped = true;
                    handleAction(mFlipAction, CalendarAlarmLog.SOURCE_FLIP);
                }
            }

            mSampleIndex = ((mSampleIndex + 1) % SENSOR_SAMPLES);
        }
    };

    private int mShakeAction;
    private final ResettableSensorEventListener mShakeListener = new ResettableSensorEventListener() {
        private static final int BUFFER = 5;
        private final float[] gravity = new float[3];
        private float average = 0;
        private int fill = 0;
        private boolean mStopped;
        private boolean mInitialized = false;

        @Override
        public void onAccuracyChanged(Sensor sensor, int acc) {
        }

        @Override
        public void reset() {
            mStopped = false;
            mInitialized = false;
            average = 0;
            fill = 0;
            Arrays.fill(gravity, 0f);
        }

        public void onSensorChanged(SensorEvent event) {
            if (mStopped) {
                return;
            }

            // On the first pass, capture the actual gravity and ignore the calculation.
            if (!mInitialized) {
                gravity[0] = event.values[0];
                gravity[1] = event.values[1];
                gravity[2] = event.values[2];
                mInitialized = true;
                return;
            }

            final float alpha = 0.8F;

            for (int i = 0; i < 3; i++) {
                gravity[i] = alpha * gravity[i] + (1 - alpha) * event.values[i];
            }

            float x = event.values[0] - gravity[0];
            float y = event.values[1] - gravity[1];
            float z = event.values[2] - gravity[2];

            float sensitivity = SettingsDAO.getShakeIntensity(mPrefs);

            if (fill <= BUFFER) {
                average += Math.abs(x) + Math.abs(y) + Math.abs(z);
                fill++;
            } else {
                if (average / BUFFER >= sensitivity) {
                    mStopped = true;
                    handleAction(mShakeAction, CalendarAlarmLog.SOURCE_SHAKE);
                }
                average = 0;
                fill = 0;
            }
        }
    };

    @Override
    public IBinder onBind(Intent intent) {
        mIsBound = true;
        return mBinder;
    }

    @Override
    public boolean onUnbind(Intent intent) {
        mIsBound = false;
        return super.onUnbind(intent);
    }

    @Override
    public void onCreate() {
        super.onCreate();

        mPrefs = getDefaultSharedPreferences(this);
        // Register the broadcast receiver; no other app may stop the alarm (#126)
        final IntentFilter filter = new IntentFilter(ALARM_SNOOZE_ACTION);
        filter.addAction(ALARM_DISMISS_ACTION);
        filter.addAction(ALARM_DISABLE_ACTION);
        // Only for this app, also before Android 13: otherwise any app could snooze or dismiss
        // a ringing alarm.
        ContextCompat.registerReceiver(this, mActionsReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED);
        mIsRegistered = true;

        // Setup for flip and shake actions
        mSensorManager = getApplicationContext().getSystemService(SensorManager.class);
        mFlipAction = SettingsDAO.getFlipAction(mPrefs);
        mShakeAction = SettingsDAO.getShakeAction(mPrefs);

        mCameraManager = getApplicationContext().getSystemService(CameraManager.class);
        mHandler = new Handler(Looper.getMainLooper());

        getBackCameraId();

        mTorchCallback = new CameraManager.TorchCallback() {
            @Override
            public void onTorchModeChanged(@NonNull String cameraId, boolean enabled) {
                super.onTorchModeChanged(cameraId, enabled);
                if (mCameraId != null && mCameraId.equals(cameraId)) {
                    // Update the initial state if it is not the alarm that is causing the flash to blink.
                    if (!mIsFlashActive) {
                        mIsUserFlashlightOn = enabled;
                    }
                }
            }
        };

        if (mCameraManager != null) {
            try {
                mCameraManager.registerTorchCallback(mTorchCallback, mHandler);
            } catch (RuntimeException e) {
                LogUtils.e("AlarmService.onCreate - Failed to watch the flash unit", e);
            }
        }

        mFlashRunnable = new Runnable() {
            @Override
            public void run() {
                // Toggle flash state
                mFlashState = !mFlashState;
                toggleFlash(mFlashState);

                // Repeat action after 500ms
                mHandler.postDelayed(this, 500);
            }
        };
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        LogUtils.v("AlarmService.onStartCommand() with %s", intent);
        if (intent == null) {
            return Service.START_NOT_STICKY;
        }

        final long instanceId = AlarmInstance.getId(intent.getData());
        switch (Objects.requireNonNull(intent.getAction())) {
            case AlarmStateManager.CHANGE_STATE_ACTION -> {
                final int alarmState = intent.getIntExtra(AlarmStateManager.ALARM_STATE_EXTRA, -1);
                if (alarmState != AlarmInstance.FIRED_STATE) {
                    AlarmStateManager.handleIntent(this, intent);
                    break;
                }
                // The calendar decision before ringing can wait a few seconds for a fresh Wi-Fi
                // scan (CalendarWifi.checkAfterScan), which it only does off the main thread
                // (issue #49). One thread for all of them keeps their order; a wake lock keeps
                // the phone awake until the alarm rings or stays quiet.
                final PowerManager.WakeLock wl = AlarmAlertWakeLock.createPartialWakeLock(this);
                wl.acquire(FIRE_DECISION_WAKE_LOCK_MS);
                mPendingFires++;
                // Into the foreground first, while Android still allows it right after the alarm
                // fired: the decision can take a few seconds, and later startForeground could be
                // refused on Android 12+ and the alarm would not ring.
                enterForegroundWhileDeciding();
                final Intent fire = new Intent(intent);
                FIRE_DECISIONS.execute(() -> {
                    AlarmInstance instance = null;
                    try {
                        sDecide.accept(this, fire);
                        instance = AlarmInstance.getInstance(getContentResolver(), instanceId);
                    } catch (RuntimeException e) {
                        // Still unknown means ring and log it (#99).
                        LogUtils.e("Could not decide whether alarm " + instanceId + " rings; it rings", e);
                        try {
                            instance = AlarmStateManager.setFiredAfterFailedDecision(this, instanceId);
                        } catch (RuntimeException again) {
                            LogUtils.e("Could not read alarm " + instanceId + " again", again);
                        }
                    }
                    final AlarmInstance decided = instance;
                    mMainHandler.post(() -> {
                        try {
                            mPendingFires--;
                            onFireDecided(instanceId, decided);
                        } finally {
                            if (wl.isHeld()) {
                                wl.release();
                            }
                        }
                    });
                });
            }
            case STOP_ALARM_ACTION -> {
                if (mCurrentAlarm != null && mCurrentAlarm.mId != instanceId) {
                    LogUtils.e("Can't stop alarm for instance: %d because current alarm is: %d", instanceId, mCurrentAlarm.mId);
                    break;
                }
                stopCurrentAlarm();
                if (!startNextQueuedAlarmIfAny()) {
                    stopSelfIfIdle();
                }
            }
        }

        return Service.START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        LogUtils.v("AlarmService.onDestroy() called");
        mDestroyed = true;
        super.onDestroy();
        if (mCurrentAlarm != null) {
            stopCurrentAlarm();
        }

        stopFlash();

        if (mCameraManager != null && mTorchCallback != null) {
            try {
                mCameraManager.unregisterTorchCallback(mTorchCallback);
            } catch (RuntimeException e) {
                LogUtils.e("AlarmService.onDestroy - Failed to leave the flash unit", e);
            }
        }

        if (mIsRegistered) {
            unregisterReceiver(mActionsReceiver);
            mIsRegistered = false;
        }
    }

    /**
     * Rings the alarm once the decision before ringing has been made (on {@link #FIRE_DECISIONS}).
     * Runs on the main thread.
     *
     * @param instance the instance as it is now, or {@code null} if it is gone
     */
    private void onFireDecided(long instanceId, AlarmInstance instance) {
        if (mDestroyed) {
            // The service was stopped meanwhile. A FIRED instance still has to ring: start the
            // service again for it (it is already FIRED, so it isn't decided again).
            if (instance != null && instance.mAlarmState == AlarmInstance.FIRED_STATE) {
                try {
                    // A plain startService is refused from the background (#76, #99).
                    ContextCompat.startForegroundService(this,
                        AlarmStateManager.createStateChangeIntent(this, "ALARM_SERVICE_RESTART",
                            instance, AlarmInstance.FIRED_STATE));
                } catch (RuntimeException e) {
                    LogUtils.e("Could not start the alarm again: " + instanceId, e);
                }
            }
            return;
        }
        if (instance == null || instance.mAlarmState != AlarmInstance.FIRED_STATE) {
            // Gone, or it waits: a calendar alarm whose clock time came before its
            // real moment (the repeated hour in autumn) is scheduled again for it.
            LogUtils.e("No instance found to start alarm: %d", instanceId);
            // While another alarm rings, the service and its wake lock stay (#127).
            if (mCurrentAlarm == null) {
                // Nothing rings, for example a calendar alarm kept quiet away from
                // its Wi-Fi. Don't keep the service running.
                leaveForegroundIfDecided();
                stopSelfIfIdle();
            }
            return;
        }

        if (mCurrentAlarm != null && mCurrentAlarm.mId == instanceId) {
            LogUtils.e("Alarm already started for instance: %d", instanceId);
            return;
        }
        startAlarm(instance);
    }

    /** The decision before ringing; a test can make it throw (#99). */
    @VisibleForTesting
    static volatile BiConsumer<Context, Intent> sDecide = AlarmStateManager::handleIntent;

    private static final String DECIDING_CHANNEL_ID = "alarm_check";
    /**
     * The id of the quiet "checking" notice; not the firing notification's id (#98). Negative, so
     * it can't meet an alarm instance's notification (its id, from 1 up) or a timer's (near
     * Integer.MAX_VALUE).
     */
    @VisibleForTesting
    static final int DECIDING_NOTIFICATION_ID = -0x4143;
    /** The service is in the foreground only with the quiet "checking" notice. */
    private boolean mForegroundWhileDeciding = false;

    /**
     * Puts the service into the foreground with a quiet notice while it decides whether an alarm
     * rings. It has its own id: the ringing alarm's startForeground with the firing id is then a
     * new notification, and Android 8 sends a full-screen intent only for a new one, not for an
     * update (#98). Android removes the notice at that moment, so the service stays in the
     * foreground without a gap. Not when an alarm already rings: the service is in the foreground
     * then, with that alarm's notice.
     */
    private void enterForegroundWhileDeciding() {
        if (mCurrentAlarm != null || mForegroundWhileDeciding) {
            return;
        }
        try {
            final NotificationManager nm = getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel(DECIDING_CHANNEL_ID,
                getString(R.string.alarm_check_channel), NotificationManager.IMPORTANCE_MIN));
            final Notification notice = new NotificationCompat.Builder(this, DECIDING_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_tab_calendar_alarm)
                .setContentTitle(getString(R.string.alarm_check_notification))
                .setSilent(true)
                .setOngoing(true)
                .setPriority(NotificationCompat.PRIORITY_MIN)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .build();
            ServiceCompat.startForeground(this, DECIDING_NOTIFICATION_ID,
                notice, SdkUtils.isAtLeastAndroid14() ? ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE : 0);
            mForegroundWhileDeciding = true;
        } catch (RuntimeException e) {
            // Refused: decide anyway; ringing then tries startForeground as before.
            LogUtils.w("AlarmService: could not enter the foreground while deciding", e);
        }
    }

    /** Removes the "checking" notice once no decision is left and nothing rings. */
    private void leaveForegroundIfDecided() {
        if (mForegroundWhileDeciding && mPendingFires <= 0 && mCurrentAlarm == null) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
            mForegroundWhileDeciding = false;
        }
    }

    /** Stops the service unless an alarm still waits for its decision before ringing. */
    private void stopSelfIfIdle() {
        if (mPendingFires <= 0) {
            stopSelf();
        }
    }

    private void startAlarm(AlarmInstance instance) {
        LogUtils.v("AlarmService.start with instance: " + instance.mId);
        if (mCurrentAlarm != null) {
            // Another alarm is already being presented. Rather than tearing it down and marking
            // it missed, keep it ringing and queue this newly fired instance so it is presented
            // as soon as the current one is dismissed or snoozed.
            LogUtils.i("Alarm already firing (instance %d); queueing instance %d instead of marking it missed",
                mCurrentAlarm.mId, instance.mId);
            AlarmFireQueue.enqueue(this, instance.mId);
            // Its maximum ring time must not run out while it waits, and it hasn't rung yet.
            AlarmStateManager.onQueuedBehindAnotherAlarm(this, instance);
            return;
        }
        // The ringing alarm's notification takes over the foreground from the "checking" notice.
        mForegroundWhileDeciding = false;

        AlarmAlertWakeLock.acquireCpuWakeLock(this, AlarmAlertWakeLock.Owner.ALARM);

        mCurrentAlarm = instance;
        sRingingInstanceId = instance.mId;

        incrementRingCountAsync(instance);

        AlarmNotifications.showAlarmNotification(this, mCurrentAlarm);
        // Without notifications the full-screen intent never opens the alarm screen (#102).
        RingingScreens.onAlarmRinging(this, mCurrentAlarm);
        // Silenced profile (#36), or near a Wi-Fi chosen for vibrate / flash only (#35).
        final com.best.deskclock.mighty.calendar.CalendarRingMode mode =
            com.best.deskclock.mighty.calendar.CalendarRingMode.decide(this, mCurrentAlarm);
        if (mode.needsScan) {
            // No recent Wi-Fi scan (screen off, connected): ask for one and wait a few seconds
            // before making any sound, so a quiet network in range is not missed.
            final AlarmInstance firing = mCurrentAlarm;
            final Context context = getApplicationContext();
            new Thread(() -> {
                final com.best.deskclock.mighty.calendar.CalendarRingMode after =
                    com.best.deskclock.mighty.calendar.CalendarRingMode.decideAfterScan(context, firing);
                mHandler.post(() -> {
                    if (mCurrentAlarm == firing) {
                        startRinging(firing, after);
                    }
                });
            }, "calendar-ring-mode").start();
        } else {
            startRinging(mCurrentAlarm, mode);
        }

        Intent intent = new Intent(ALARM_ALERT_ACTION);
        intent.setPackage(getPackageName());
        sendBroadcast(intent);

        attachListeners();
    }

    /** Starts sound, vibration and flashlight as decided for this alarm. */
    private void startRinging(AlarmInstance instance,
                              com.best.deskclock.mighty.calendar.CalendarRingMode mode) {
        // Global mute decides sound and vibration itself; the profile's quieter mode would say
        // something that didn't happen.
        if (mode.reason != null && !GlobalMuteController.isActive(this)) {
            com.best.deskclock.mighty.calendar.CalendarAlarmLog.record(this, instance,
                com.best.deskclock.mighty.calendar.CalendarAlarmLog.RING_MODE, 0, mode.reason);
        }
        AlarmKlaxon.start(instance, mode);

        if (mode.flash) {
            if (mIsUserFlashlightOn) {
                LogUtils.v("Flashlight is already on by user. Bypassing alarm flash.");
                mIsFlashActive = false;
            } else {
                mIsFlashActive = true;
                mHandler.post(mFlashRunnable);
            }
        } else {
            mIsFlashActive = false;
        }
    }

    private void stopCurrentAlarm() {
        if (mCurrentAlarm == null) {
            LogUtils.v("There is no current alarm to stop");
            return;
        }

        cleanupAndStop();
    }

    /**
     * Dequeues and starts the next queued alarm instance, if any, becoming the new
     * {@link #mCurrentAlarm}. Stale queued instances (no longer in {@link AlarmInstance#FIRED_STATE})
     * are skipped.
     *
     * @return {@code true} if a queued instance was found and started.
     */
    private boolean startNextQueuedAlarmIfAny() {
        Long nextId = AlarmFireQueue.dequeue(this);
        while (nextId != null) {
            AlarmInstance next = AlarmInstance.getInstance(getContentResolver(), nextId);
            if (next != null && next.mAlarmState == AlarmInstance.FIRED_STATE) {
                LogUtils.i("Starting queued alarm instance %d (%d remaining in queue)", nextId, AlarmFireQueue.size(this));
                // Rings now, for its full ring time.
                AlarmStateManager.onQueuedAlarmStarts(this, next);
                startAlarm(next);
                return true;
            }
            LogUtils.i("Queued instance %d is no longer firing; skipping", nextId);
            nextId = AlarmFireQueue.dequeue(this);
        }
        return false;
    }

    /**
     * Increments the ring count of the alarm backing the given instance, on a background thread.
     */
    private void incrementRingCountAsync(AlarmInstance instance) {
        if (instance.mAlarmId == null) {
            return;
        }

        final ContentResolver cr = getContentResolver();
        final long alarmId = instance.mAlarmId;
        final Context appContext = getApplicationContext();

        AppExecutors.getDiskIO().execute(() -> {
            try {
                Alarm alarm = Alarm.getAlarm(cr, alarmId);
                if (alarm != null) {
                    alarm.ringCount++;
                    alarm.updateAlarm(cr);

                    DeviceStats.onAlarmFired(appContext);
                }
            } catch (Exception e) {
                LogUtils.e("AlarmService: failed to increment ring count for alarm " + alarmId, e);
            }
        });
    }

    private void cleanupAndStop() {
        stopFlash();

        AlarmKlaxon.stop();
        AlarmKlaxon.deactivateRingtonePlayback();

        Intent intent = new Intent(ALARM_DONE_ACTION);
        intent.setPackage(getPackageName());
        sendBroadcast(intent);

        stopForeground(Service.STOP_FOREGROUND_REMOVE);

        mCurrentAlarm = null;
        sRingingInstanceId = -1;
        detachListeners();
        AlarmAlertWakeLock.releaseCpuLock(AlarmAlertWakeLock.Owner.ALARM);
    }

    private void stopFlash() {
        mHandler.removeCallbacks(mFlashRunnable);
        if (mIsFlashActive && DeviceUtils.hasBackFlash(this)) {
            toggleFlash(false);
        }
        mIsFlashActive = false;
    }

    private void getBackCameraId() {
        try {
            for (String id : mCameraManager.getCameraIdList()) {
                CameraCharacteristics characteristics = mCameraManager.getCameraCharacteristics(id);
                Integer lensFacing = characteristics.get(CameraCharacteristics.LENS_FACING);
                // Check if it is the rear camera
                if (lensFacing != null && lensFacing == CameraCharacteristics.LENS_FACING_BACK) {
                    mCameraId = id;
                    break;
                }
            }

            if (mCameraId == null) {
                LogUtils.e("mCameraId is null");
            }
        } catch (CameraAccessException | RuntimeException e) {
            // Some phones throw others too; the alarm rings without the flash (#141).
            LogUtils.e("AlarmService.onCreate - Failed to access the flash unit", e);
        }
    }

    private void toggleFlash(boolean state) {
        try {
            if (DeviceUtils.hasBackFlash(this) && mCameraId != null) {
                mCameraManager.setTorchMode(mCameraId, state);
            }
        } catch (CameraAccessException | RuntimeException e) {
            LogUtils.e("AlarmService.toggleFlash - Failed to access the flash unit", e);
        }
    }

    /** @return the id of the alarm instance that rings now, or -1 when none rings. */
    public static long getRingingInstanceId() {
        return sRingingInstanceId;
    }

    /**
     * Utility method to help stop an alarm properly. Nothing will happen, if alarm is not firing
     * or using a different instance.
     * <p>
     * Asks always, not only for the ringing instance: the service also has to hear of one whose
     * decision before ringing still runs. Android refuses the start while the app is in the
     * background (#124); then the service isn't running, because it is in the foreground while it
     * rings or decides, and there is nothing to stop. The caller goes on removing the alarm.
     *
     * @param context  application context
     * @param instance you are trying to stop
     */
    public static void stopAlarm(Context context, AlarmInstance instance) {
        final Intent intent = AlarmInstance.createIntent(context, AlarmService.class, instance.mId).setAction(STOP_ALARM_ACTION);

        // We don't need a wake lock here, since we are trying to kill an alarm
        try {
            context.startService(intent);
        } catch (RuntimeException e) {
            LogUtils.i("AlarmService not running, nothing to stop for instance %d: %s", instance.mId, e);
        }
    }


    /** Flip and shake; the alarm rings on without them if the sensor fails (#141). */
    private void attachListeners() {
        // Read at every ring, not only when the service starts: a setting changed after the
        // alarm was planned, or while the service runs, counts for the next alarm.
        mFlipAction = SettingsDAO.getFlipAction(mPrefs);
        mShakeAction = SettingsDAO.getShakeAction(mPrefs);
        if (mFlipAction != ALARM_NO_ACTION) {
            mFlipListener.reset();
            registerListener(mFlipListener, SensorManager.SENSOR_DELAY_NORMAL, 0);
        }

        if (mShakeAction != ALARM_NO_ACTION) {
            mShakeListener.reset();
            registerListener(mShakeListener, SensorManager.SENSOR_DELAY_GAME, 50 * 1000); // Batch every 50 milliseconds
        }
    }

    private void registerListener(SensorEventListener listener, int delay, int latencyUs) {
        try {
            mSensorManager.registerListener(listener,
                mSensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER), delay, latencyUs);
        } catch (RuntimeException e) {
            LogUtils.e("AlarmService: no motion sensor", e);
        }
    }

    private void detachListeners() {
        // Unregistering a listener that was never registered does nothing.
        try {
            mSensorManager.unregisterListener(mFlipListener);
            mSensorManager.unregisterListener(mShakeListener);
        } catch (RuntimeException e) {
            LogUtils.e("AlarmService: could not leave the motion sensor", e);
        }
    }

    /**
     * @param source how the user asked for it (flip or shake), for the alarm log
     */
    private void handleAction(int action, String source) {
        Intent intent = null;
        if (action == ALARM_SNOOZE) { // Setup Snooze Action
            intent = AlarmStateManager.createStateChangeIntent(
                this, AlarmStateManager.ALARM_SNOOZE_TAG, mCurrentAlarm, AlarmInstance.SNOOZE_STATE);
        } else if (action == ALARM_DISMISS) { // Setup Dismiss Action
            intent = AlarmStateManager.createStateChangeIntent(
                this, AlarmStateManager.ALARM_DISMISS_TAG, mCurrentAlarm, AlarmInstance.DISMISSED_STATE);
        } else if (action == ALARM_DISABLE) {
            final Alarm alarm = mCurrentAlarm == null
                ? null
                : Alarm.getAlarm(getContentResolver(), mCurrentAlarm.mAlarmId);
            if (alarm != null && alarm.isRecurring()) {
                intent = AlarmStateManager.createStateChangeIntent(
                    this, AlarmStateManager.ALARM_DISABLE_TAG, mCurrentAlarm, AlarmInstance.DISMISSED_STATE);
            } else {
                intent = AlarmStateManager.createStateChangeIntent(
                    this, AlarmStateManager.ALARM_DISMISS_TAG, mCurrentAlarm, AlarmInstance.DISMISSED_STATE);
            }
        }
        if (intent != null) {
            intent.putExtra(AlarmStateManager.SOURCE_EXTRA, source);
            try {
                startService(intent);
            } catch (RuntimeException e) {
                // Refused from the background (#124): the alarm rings on.
                LogUtils.e("AlarmService: could not handle " + source, e);
            }
        }
    }

    private interface ResettableSensorEventListener extends SensorEventListener {
        void reset();
    }
}
