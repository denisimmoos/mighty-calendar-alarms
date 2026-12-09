/*
 * Copyright (C) 2013 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.alarms;

import static com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences;

import android.annotation.SuppressLint;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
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
import android.os.VibrationEffect;
import android.os.Vibrator;

import androidx.annotation.NonNull;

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
import com.best.deskclock.utils.SdkUtils;

import java.util.Arrays;
import java.util.Objects;

/**
 * This service is in charge of starting/stopping the alarm. It will bring up and manage the
 * {@link AlarmActivity} as well as {@link AlarmKlaxon}.
 * <p>
 * Registers a broadcast receiver to listen for snooze/dismiss intents. The broadcast receiver
 * exits early if AlarmActivity is bound to prevent double-processing of the snooze/dismiss intents.
 */
public class AlarmService extends Service {

    /**
     * AlarmActivity and AlarmService (when unbound) listen for this broadcast intent
     * so that other applications can snooze the alarm (after ALARM_ALERT_ACTION and before
     * ALARM_DONE_ACTION).
     */
    public static final String ALARM_SNOOZE_ACTION = "com.best.deskclock.ALARM_SNOOZE";

    /**
     * AlarmActivity and AlarmService listen for this broadcast intent so that other
     * applications can dismiss the alarm (after ALARM_ALERT_ACTION and before ALARM_DONE_ACTION).
     */
    public static final String ALARM_DISMISS_ACTION = "com.best.deskclock.ALARM_DISMISS";

    /**
     * AlarmActivity and AlarmService listen for this broadcast intent so that other
     * applications can permanently disable a repeating alarm while it is firing.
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
     * Private action used to stop an alarm with a double vibrations when the alarm is snoozed with this service.
     */
    private static final String STOP_ALARM_WITH_DOUBLE_VIBRATION_ACTION = "com.best.deskclock.STOP_ALARM_WITH_DOUBLE_VIBRATION";

    /**
     * Private action used to stop an alarm with a single vibration when the alarm is dismissed with this service.
     */
    private static final String STOP_ALARM_WITH_SINGLE_VIBRATION_ACTION = "com.best.deskclock.STOP_ALARM_WITH_SINGLE_VIBRATION";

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
    private Vibrator mVibrator;
    private CameraManager mCameraManager;
    private String mCameraId;
    private boolean mFlashState = false;
    private boolean mIsFlashActive = false;
    private boolean mIsUserFlashlightOn = false;
    private CameraManager.TorchCallback mTorchCallback;
    private Handler mHandler;
    private Runnable mFlashRunnable;

    private AlarmInstance mCurrentAlarm = null;

    /**
     * Decisions before an alarm rings (calendar rules, Wi-Fi), off the main thread and in order.
     * Shared by all service instances: the service can be stopped and created again meanwhile.
     */
    static final java.util.concurrent.ExecutorService FIRE_DECISIONS =
        java.util.concurrent.Executors.newSingleThreadExecutor();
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

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    @Override
    public void onCreate() {
        super.onCreate();

        mPrefs = getDefaultSharedPreferences(this);
        // Register the broadcast receiver
        final IntentFilter filter = new IntentFilter(ALARM_SNOOZE_ACTION);
        filter.addAction(ALARM_DISMISS_ACTION);
        filter.addAction(ALARM_DISABLE_ACTION);
        if (SdkUtils.isAtLeastAndroid13()) {
            registerReceiver(mActionsReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(mActionsReceiver, filter);
        }
        mIsRegistered = true;

        // Setup for flip and shake actions
        mSensorManager = getApplicationContext().getSystemService(SensorManager.class);
        mFlipAction = SettingsDAO.getFlipAction(mPrefs);
        mShakeAction = SettingsDAO.getShakeAction(mPrefs);

        mVibrator = getApplicationContext().getSystemService(Vibrator.class);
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
            mCameraManager.registerTorchCallback(mTorchCallback, mHandler);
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
                final android.os.PowerManager.WakeLock wl = AlarmAlertWakeLock.createPartialWakeLock(this);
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
                        AlarmStateManager.handleIntent(this, fire);
                        instance = AlarmInstance.getInstance(getContentResolver(), instanceId);
                    } catch (RuntimeException e) {
                        LogUtils.e("Could not decide whether alarm " + instanceId + " rings", e);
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
            case STOP_ALARM_WITH_DOUBLE_VIBRATION_ACTION -> {
                if (mCurrentAlarm != null && mCurrentAlarm.mId != instanceId) {
                    LogUtils.e("Can't perform double vibration and stop alarm for instance: %d because current alarm is: %d",
                        instanceId, mCurrentAlarm.mId);
                    break;
                }
                performDoubleVibration();
                if (!startNextQueuedAlarmIfAny()) {
                    stopSelfIfIdle();
                }
            }
            case STOP_ALARM_WITH_SINGLE_VIBRATION_ACTION -> {
                if (mCurrentAlarm != null && mCurrentAlarm.mId != instanceId) {
                    LogUtils.e("Can't perform single vibration and stop alarm for instance: %d because current alarm is: %d",
                        instanceId, mCurrentAlarm.mId);
                    break;
                }
                performSingleVibration();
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
            mCameraManager.unregisterTorchCallback(mTorchCallback);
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
                    startService(AlarmStateManager.createStateChangeIntent(this, "ALARM_SERVICE_RESTART",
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
            if (mCurrentAlarm != null) {
                // Only release lock if we are not firing alarm
                AlarmAlertWakeLock.releaseCpuLock();
            } else {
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

    private static final String DECIDING_CHANNEL_ID = "alarm_check";
    /** The service is in the foreground only with the quiet "checking" notice. */
    private boolean mForegroundWhileDeciding = false;

    /**
     * Puts the service into the foreground with a quiet notice while it decides whether an alarm
     * rings. It uses the firing notification's id, so a ringing alarm simply replaces it. Not when
     * an alarm already rings: the service is in the foreground then, with that alarm's notice.
     */
    private void enterForegroundWhileDeciding() {
        if (mCurrentAlarm != null || mForegroundWhileDeciding) {
            return;
        }
        try {
            final android.app.NotificationManager nm = getSystemService(android.app.NotificationManager.class);
            nm.createNotificationChannel(new android.app.NotificationChannel(DECIDING_CHANNEL_ID,
                getString(R.string.alarm_check_channel), android.app.NotificationManager.IMPORTANCE_MIN));
            final android.app.Notification notice = new androidx.core.app.NotificationCompat.Builder(this, DECIDING_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_tab_calendar_alarm)
                .setContentTitle(getString(R.string.alarm_check_notification))
                .setSilent(true)
                .setOngoing(true)
                .setPriority(androidx.core.app.NotificationCompat.PRIORITY_MIN)
                .setCategory(androidx.core.app.NotificationCompat.CATEGORY_SERVICE)
                .build();
            androidx.core.app.ServiceCompat.startForeground(this, AlarmNotifications.ALARM_FIRING_NOTIFICATION_ID,
                notice, SdkUtils.isAtLeastAndroid14() ? android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE : 0);
            mForegroundWhileDeciding = true;
        } catch (RuntimeException e) {
            // Refused: decide anyway; ringing then tries startForeground as before.
            LogUtils.w("AlarmService: could not enter the foreground while deciding", e);
        }
    }

    /** Removes the "checking" notice once no decision is left and nothing rings. */
    private void leaveForegroundIfDecided() {
        if (mForegroundWhileDeciding && mPendingFires <= 0 && mCurrentAlarm == null) {
            androidx.core.app.ServiceCompat.stopForeground(this, androidx.core.app.ServiceCompat.STOP_FOREGROUND_REMOVE);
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
        // The ringing alarm's notification replaces the "checking" notice (same id).
        mForegroundWhileDeciding = false;

        AlarmAlertWakeLock.acquireCpuWakeLock(this);

        mCurrentAlarm = instance;

        incrementRingCountAsync(instance);

        AlarmNotifications.showAlarmNotification(this, mCurrentAlarm);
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

    private void performSingleVibration() {
        if (mCurrentAlarm == null) {
            LogUtils.v("There is no current alarm to stop");
            return;
        }

        final long instanceId = mCurrentAlarm.mId;
        LogUtils.v("AlarmService.stop with single vibration with instance: %s", instanceId);

        cleanupAndStop();

        if (mVibrator != null) {
            mVibrator.vibrate(VibrationEffect.createWaveform(new long[]{300, 500}, VibrationEffect.DEFAULT_AMPLITUDE));
        }
    }

    private void performDoubleVibration() {
        if (mCurrentAlarm == null) {
            LogUtils.v("There is no current alarm to stop");
            return;
        }

        final long instanceId = mCurrentAlarm.mId;
        LogUtils.v("AlarmService.stop with double vibration with instance: %s", instanceId);

        cleanupAndStop();

        if (mVibrator != null) {
            mVibrator.vibrate(VibrationEffect.createWaveform(new long[]{300, 200, 100, 500}, VibrationEffect.DEFAULT_AMPLITUDE));
        }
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
        detachListeners();
        AlarmAlertWakeLock.releaseCpuLock();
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
        } catch (CameraAccessException e) {
            LogUtils.e("AlarmService.onCreate - Failed to access the flash unit", e);
        }
    }

    private void toggleFlash(boolean state) {
        try {
            if (DeviceUtils.hasBackFlash(this) && mCameraId != null) {
                mCameraManager.setTorchMode(mCameraId, state);
            }
        } catch (CameraAccessException e) {
            LogUtils.e("AlarmService.toggleFlash - Failed to access the flash unit", e);
        }
    }

    /**
     * Utility method to help stop an alarm properly. Nothing will happen, if alarm is not firing
     * or using a different instance.
     *
     * @param context  application context
     * @param instance you are trying to stop
     */
    public static void stopAlarm(Context context, AlarmInstance instance) {
        final Intent intent = AlarmInstance.createIntent(context, AlarmService.class, instance.mId).setAction(STOP_ALARM_ACTION);

        // We don't need a wake lock here, since we are trying to kill an alarm
        context.startService(intent);
    }

    /**
     * Utility method to help stop an alarm properly and perform a double vibration when the alarm is snoozed.
     * Nothing will happen, if alarm is not firing or using a different instance.
     *
     * @param context  application context
     * @param instance you are trying to stop
     */
    public static void stopAlarmWithDoubleVibration(Context context, AlarmInstance instance) {
        final Intent intent = AlarmInstance.createIntent(context, AlarmService.class, instance.mId);
        intent.setAction(STOP_ALARM_WITH_DOUBLE_VIBRATION_ACTION);

        // We don't need a wake lock here, since we are trying to kill an alarm
        context.startService(intent);
    }

    /**
     * Utility method to help stop an alarm properly and perform a single vibration when the alarm is dismissed.
     * Nothing will happen, if alarm is not firing or using a different instance.
     *
     * @param context  application context
     * @param instance you are trying to stop
     */
    public static void stopAlarmWithSingleVibration(Context context, AlarmInstance instance) {
        final Intent intent = AlarmInstance.createIntent(context, AlarmService.class, instance.mId);
        intent.setAction(STOP_ALARM_WITH_SINGLE_VIBRATION_ACTION);

        // We don't need a wake lock here, since we are trying to kill an alarm
        context.startService(intent);
    }

    private void attachListeners() {
        // Read at every ring, not only when the service starts: a setting changed after the
        // alarm was planned, or while the service runs, counts for the next alarm.
        mFlipAction = SettingsDAO.getFlipAction(mPrefs);
        mShakeAction = SettingsDAO.getShakeAction(mPrefs);
        if (mFlipAction != ALARM_NO_ACTION) {
            mFlipListener.reset();
            mSensorManager.registerListener(mFlipListener,
                mSensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER),
                SensorManager.SENSOR_DELAY_NORMAL, 0);
        }

        if (mShakeAction != ALARM_NO_ACTION) {
            mShakeListener.reset();
            mSensorManager.registerListener(mShakeListener,
                mSensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER),
                SensorManager.SENSOR_DELAY_GAME, 50 * 1000); // Batch every 50 milliseconds
        }
    }

    private void detachListeners() {
        // Unregistering a listener that was never registered does nothing.
        mSensorManager.unregisterListener(mFlipListener);
        mSensorManager.unregisterListener(mShakeListener);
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
            startService(intent);
        }
    }

    private interface ResettableSensorEventListener extends SensorEventListener {
        void reset();
    }
}
