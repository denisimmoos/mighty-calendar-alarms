/*
 * Copyright (C) 2013 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.alarms;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.os.VibrationAttributes;
import android.os.VibrationEffect;
import android.os.Vibrator;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.mighty.calendar.CalendarVibration;
import com.best.deskclock.mighty.mute.GlobalMuteController;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.ringtone.AsyncRingtonePlayer;
import com.best.deskclock.ringtone.RingtonePlayer;
import com.best.deskclock.utils.DeviceUtils;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.RingtoneUtils;
import com.best.deskclock.utils.SdkUtils;
import com.best.deskclock.utils.Utils;

/**
 * Manages playing alarm ringtones and vibrating the device.
 */
public final class AlarmKlaxon {

    private static AlarmKlaxon sInstance;

    private boolean mStarted = false;
    private AsyncRingtonePlayer mAsyncRingtonePlayer;
    private RingtonePlayer mRingtonePlayer;
    private Runnable mVibrationRunnable;
    private int mPreviousAlarmVolume = -1;

    private AlarmKlaxon() {
    }

    private static synchronized AlarmKlaxon getInstance() {
        if (sInstance == null) {
            sInstance = new AlarmKlaxon();
        }

        return sInstance;
    }

    public static void stop() {
        AlarmKlaxon instance = getInstance();
        Context appContext = DeskClockApplication.getAppContext();

        if (instance.mVibrationRunnable != null) {
            AppExecutors.getMainThread().removeCallbacks(instance.mVibrationRunnable);
            instance.mVibrationRunnable = null;
        }

        if (instance.mStarted) {
            instance.mStarted = false;

            if (instance.mRingtonePlayer != null) {
                LogUtils.v("AlarmKlaxon.stop() ExoPlayer");
                instance.mRingtonePlayer.stop();
            }

            if (instance.mAsyncRingtonePlayer != null) {
                LogUtils.v("AlarmKlaxon.stop() MediaPlayer");
                instance.mAsyncRingtonePlayer.stop();
            }

            if (instance.mPreviousAlarmVolume != -1) {
                AudioManager audioManager = appContext.getSystemService(AudioManager.class);
                int currentVolume = audioManager.getStreamVolume(AudioManager.STREAM_ALARM);
                // Restore the original alarm volume only if it was changed
                if (currentVolume != instance.mPreviousAlarmVolume) {
                    try {
                        audioManager.setStreamVolume(AudioManager.STREAM_ALARM, instance.mPreviousAlarmVolume, 0);
                    } catch (SecurityException e) {
                        // Do Not Disturb went on meanwhile; dismissing must still work.
                        LogUtils.e("AlarmKlaxon.stop() could not restore the volume", e);
                    }
                }


                instance.mPreviousAlarmVolume = -1;
            }

            final Vibrator vibrator = appContext.getSystemService(Vibrator.class);
            vibrator.cancel();
        }
    }

    public static void start(AlarmInstance alarmInstance) {
        start(alarmInstance, com.best.deskclock.mighty.calendar.CalendarRingMode.planned(alarmInstance));
    }

    /**
     * @param mode how the alarm rings now: quieter for a silenced profile (#36) or near a Wi-Fi
     *             chosen for vibrate only / flash only (#35)
     */
    public static void start(AlarmInstance alarmInstance, com.best.deskclock.mighty.calendar.CalendarRingMode mode) {
        // Make sure we are stopped before starting
        stop();

        Context appContext = DeskClockApplication.getAppContext();
        SharedPreferences prefs = DeskClockApplication.getDefaultSharedPreferences(appContext);
        AlarmKlaxon instance = getInstance();

        final boolean globalMuteActive = GlobalMuteController.isActive(appContext);
        final GlobalMuteController.Mode globalMuteMode = GlobalMuteController.getMode(appContext);
        if (globalMuteActive) {
            LogUtils.v("AlarmKlaxon: global mute is active (mode=%s); ringtone will be skipped", globalMuteMode);
        }

        if (mode.reason != null) {
            LogUtils.v("AlarmKlaxon: rings as %s (sound=%b, vibrate=%b)", mode.reason, mode.sound, mode.vibrate);
        }

        boolean isRingtoneSilent = RingtoneUtils.RINGTONE_SILENT.equals(alarmInstance.mRingtone) || globalMuteActive
            || !mode.sound;

        if (!isRingtoneSilent) {
            // Crescendo duration always in milliseconds
            final int crescendoDuration = alarmInstance.mCrescendoDuration * 1000;

            // The alarm volume set in the app (the alarm stream volume) is the master volume; every
            // alarm comes from a calendar profile, which rings at its percent of it. The alarm
            // volume is restored in stop().
            final AudioManager audioManager = appContext.getSystemService(AudioManager.class);
            if (instance.mPreviousAlarmVolume == -1) {
                instance.mPreviousAlarmVolume = audioManager.getStreamVolume(AudioManager.STREAM_ALARM);
            }
            final int maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM);
            final int profileVolume = com.best.deskclock.provider.CalendarProfile.effectiveVolume(
                instance.mPreviousAlarmVolume, alarmInstance.mAlarmVolume, maxVolume);
            if (audioManager.getStreamVolume(AudioManager.STREAM_ALARM) != profileVolume) {
                try {
                    audioManager.setStreamVolume(AudioManager.STREAM_ALARM, profileVolume, 0);
                } catch (SecurityException e) {
                    // Do Not Disturb can block volume changes; ring at the current volume then.
                    LogUtils.w("AlarmKlaxon: could not set the alarm volume: " + e);
                }
            }

            if (DeviceUtils.isUserUnlocked(appContext) && SettingsDAO.isAdvancedAudioPlaybackEnabled(prefs)) {
                LogUtils.v("AlarmKlaxon.start() with ExoPlayer");

                instance.getRingtonePlayer().play(alarmInstance.mRingtone, crescendoDuration);
            } else {
                LogUtils.v("AlarmKlaxon.start() with MediaPlayer");

                instance.getAsyncRingtonePlayer().play(alarmInstance.mRingtone, crescendoDuration);
            }
        }

        // Global mute "Vibrate" makes every alarm vibrate, also one whose own vibration is off:
        // muted must never mean unnoticed.
        final boolean shouldVibrate = globalMuteActive
            ? globalMuteMode == GlobalMuteController.Mode.VIBRATE
            : mode.vibrate;

        if (shouldVibrate) {
            // Vibration starts with the alarm (issue #28 removed the user's delay). With sound, a
            // small safety margin stays, in case the vibration pattern starts with 0 ms, so an
            // alarm stopped right away doesn't vibrate.
            long delayInMillis = isRingtoneSilent ? 0 : 300;

            // Calendar alarms vibrate at the strength set in their profile, and can escalate
            // from soft to full strength while the ringtone gets louder.
            final com.best.deskclock.provider.CalendarProfile calendarProfile =
                CalendarVibration
                    .getProfileForAlarm(appContext.getContentResolver(), alarmInstance.mAlarmId);
            final Integer calendarStrength = calendarProfile == null ? null : calendarProfile.vibrationStrength;
            final CalendarVibration.Escalation escalation =
                calendarProfile != null && calendarProfile.escalation && alarmInstance.mCrescendoDuration > 0
                    ? CalendarVibration.planEscalation(
                        alarmInstance.mCrescendoDuration * 1000L, isRingtoneSilent,
                        CalendarVibration.hasAmplitudeControl(appContext),
                        delayInMillis)
                    : null;
            if (escalation != null) {
                delayInMillis = escalation.delayMs;
            }

            instance.mVibrationRunnable = () -> {
                final Vibrator vibrator = appContext.getSystemService(Vibrator.class);
                AudioAttributes audioAttributes = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build();

                String patternKey = CalendarVibration.patternKey(calendarProfile,
                    SettingsDAO.getVibrationPattern(prefs));
                long[] pattern = Utils.getVibrationPatternForKey(patternKey);

                VibrationEffect strengthEffect = null;
                if (escalation != null) {
                    strengthEffect = CalendarVibration
                        .createEscalatingWaveform(appContext, pattern, calendarStrength, escalation);
                } else if (calendarStrength != null) {
                    strengthEffect = CalendarVibration
                        .createWaveform(appContext, pattern, calendarStrength);
                }

                if (SdkUtils.isAtLeastAndroid13()) {
                    VibrationAttributes vibrationAttributes = new VibrationAttributes.Builder()
                        .setUsage(VibrationAttributes.USAGE_ALARM)
                        .build();
                    VibrationEffect vibrationEffect = strengthEffect != null
                        ? strengthEffect : VibrationEffect.createWaveform(pattern, 0);
                    vibrator.vibrate(vibrationEffect, vibrationAttributes);
                } else {
                    VibrationEffect vibrationEffect = strengthEffect != null
                        ? strengthEffect : VibrationEffect.createWaveform(pattern, 0);
                    vibrator.vibrate(vibrationEffect, audioAttributes);
                }
            };

            if (delayInMillis > 0) {
                LogUtils.v("AlarmKlaxon: vibration scheduled in " + delayInMillis + "ms");
                AppExecutors.getMainThread().postDelayed(instance.mVibrationRunnable, delayInMillis);
            } else {
                LogUtils.v("AlarmKlaxon: vibration started immediately");
                instance.mVibrationRunnable.run();
            }
        }

        instance.mStarted = true;
    }

    public static void deactivateRingtonePlayback() {
        stopListeningToPreferences();
        releaseResources();
    }

    // MediaPlayer
    private AsyncRingtonePlayer getAsyncRingtonePlayer() {
        if (mAsyncRingtonePlayer == null) {
            mAsyncRingtonePlayer = new AsyncRingtonePlayer(DeskClockApplication.getAppContext());
        }

        return mAsyncRingtonePlayer;
    }

    public static synchronized void releaseResources() {
        if (sInstance != null && sInstance.mAsyncRingtonePlayer != null) {
            sInstance.mAsyncRingtonePlayer.shutdown();
            sInstance.mAsyncRingtonePlayer = null;
        }
    }

    // ExoPlayer
    private RingtonePlayer getRingtonePlayer() {
        if (mRingtonePlayer == null) {
            mRingtonePlayer = new RingtonePlayer(DeskClockApplication.getAppContext());
        }

        return mRingtonePlayer;
    }

    public static synchronized void stopListeningToPreferences() {
        if (sInstance != null && sInstance.mRingtonePlayer != null) {
            sInstance.mRingtonePlayer.stopListeningToPreferences();
            sInstance.mRingtonePlayer = null;
        }
    }
}
