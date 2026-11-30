// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.timer;

import static android.text.format.DateUtils.MINUTE_IN_MILLIS;

import android.content.Context;
import android.os.Build;
import android.os.Vibrator;
import android.util.SparseIntArray;

import com.best.deskclock.data.Timer;

import java.util.List;

/**
 * Disk view: short vibrations while a timer runs. With "every minute" on, one short vibration at
 * each full minute left. With "every 5 minutes" on, two short vibrations at 55, 50 ... 5 minutes
 * left. With both on, minutes that are a multiple of 5 get two, the others one. Nothing at 0: the
 * timer's own alert takes over.
 *
 * <p>The signal also plays once when a timer starts (start button, resume) and when the time of a
 * running timer is changed by dragging the handle: at the mark the timer starts on, or once if
 * that is not a mark (Denis, 2026-11-30). The drag only changes the timer when the finger is
 * lifted, so nothing plays while dragging.
 */
public final class TimerDiskVibrations {

    // Long, full-strength pulses so they are felt in a pocket (Denis: 70 ms was too weak).
    private static final long[] ONE = {0, 450};
    private static final long[] TWO = {0, 450, 250, 450};
    private static final int[] ONE_AMPLITUDES = {0, 255};
    private static final int[] TWO_AMPLITUDES = {0, 255, 0, 255};

    /** Minute count of each running timer at the last check (left, or since the start). */
    private final SparseIntArray mLastMinutes = new SparseIntArray();

    /** True once a check has run since the tab was opened: a timer not seen then is new. */
    private boolean mPrimed;

    /** Number of short vibrations when {@code minutesLeft} full minutes are left. */
    static int buzzes(int minutesLeft, boolean everyMinute, boolean everyFive) {
        if (minutesLeft <= 0) {
            return 0;
        }
        final boolean five = minutesLeft % 5 == 0;
        if (everyFive && five) {
            return 2;
        }
        return everyMinute ? 1 : 0;
    }

    /** Number of short vibrations when a timer starts at {@code count}. Never 0: the start is always signalled. */
    static int startBuzzes(int count, boolean sinceStart, boolean everyMinute, boolean everyFive) {
        if (!everyMinute && !everyFive) {
            return 0;
        }
        if (sinceStart) {
            // The start is minute 0, a multiple of 5.
            return everyFive ? 2 : 1;
        }
        return Math.max(1, buzzes(count, everyMinute, everyFive));
    }

    /** Marker for a timer that was seen but not running at the last check. */
    static final int NOT_RUNNING = Integer.MAX_VALUE;

    /** Marker for a timer that was not seen at the last check. */
    static final int UNSEEN = Integer.MIN_VALUE;

    /**
     * Number of short vibrations for a running timer whose count was {@code last} at the previous
     * check (200 ms ago) and is {@code count} now.
     *
     * @param primed false for the first check after the Timer tab was opened
     */
    static int signals(int last, int count, boolean primed, TimerDiskVibrationChoice choice) {
        if (!choice.any() || (last == UNSEEN && !primed)) {
            // Off, or nothing to compare with yet.
            return 0;
        }
        // Since the start the count goes up (+1), minutes left go down (-1).
        final int step = choice.sinceStart() ? -1 : 1;
        if (last == count + step) {
            return buzzes(count, choice.everyMinute(), choice.everyFive());
        }
        if (last == count) {
            return 0;
        }
        // New timer, started or resumed, or the time was changed (drag, "+1:00"): signal once.
        return startBuzzes(count, choice.sinceStart(), choice.everyMinute(), choice.everyFive());
    }

    /** Whole minutes that have passed since the start: set 4:23, at 3:23 left it is 1. */
    static int minutesSinceStart(long totalLength, long remaining) {
        final long elapsed = totalLength - remaining;
        return elapsed <= 0 ? 0 : (int) (elapsed / MINUTE_IN_MILLIS);
    }

    static int minutesLeftRoundedUp(long remaining) {
        if (remaining <= 0) {
            return 0;
        }
        return (int) ((remaining + MINUTE_IN_MILLIS - 1) / MINUTE_IN_MILLIS);
    }

    /**
     * Checks the timers and vibrates when one of them has just reached a full minute.
     *
     * @return the number of short vibrations played (0, 1 or 2)
     */
    public int check(Context context, List<Timer> timers, java.util.function.IntFunction<TimerDiskVibrationChoice> choices) {
        int result = 0;
        boolean vibrate = false;
        final SparseIntArray now = new SparseIntArray();
        for (Timer timer : timers) {
            if (!timer.isRunning()) {
                now.put(timer.getId(), NOT_RUNNING);
                continue;
            }
            final TimerDiskVibrationChoice choice = choices.apply(timer.getId());
            final long remaining = timer.getRemainingTime();
            final int count = choice.sinceStart()
                ? minutesSinceStart(timer.getTotalLength(), remaining)
                : minutesLeftRoundedUp(remaining);
            final int last = mLastMinutes.get(timer.getId(), UNSEEN);
            now.put(timer.getId(), count);
            final int n = remaining <= 0 ? 0 : signals(last, count, mPrimed, choice);
            if (n > result) {
                result = n;
                vibrate = choice.vibrate();
            }
        }
        mPrimed = true;
        mLastMinutes.clear();
        for (int i = 0; i < now.size(); i++) {
            mLastMinutes.put(now.keyAt(i), now.valueAt(i));
        }
        if (result > 0) {
            if (vibrate) {
                vibrate(context, result == 2 ? TWO : ONE, result == 2 ? TWO_AMPLITUDES : ONE_AMPLITUDES);
            } else {
                beep(result);
            }
        }
        return result;
    }

    public void clear() {
        mPrimed = false;
        mLastMinutes.clear();
    }

    private android.media.ToneGenerator mTone;

    /** One or two short beeps on the alarm stream, so they follow the alarm volume. */
    private void beep(int count) {
        try {
            if (mTone == null) {
                mTone = new android.media.ToneGenerator(android.media.AudioManager.STREAM_ALARM, 100);
            }
            mTone.startTone(count == 2 ? android.media.ToneGenerator.TONE_PROP_BEEP2
                : android.media.ToneGenerator.TONE_PROP_BEEP, 400);
        } catch (RuntimeException e) {
            // No tone generator on this device; stay silent.
        }
    }

    /** Frees the tone generator when the Timer tab is left. */
    public void release() {
        if (mTone != null) {
            mTone.release();
            mTone = null;
        }
    }

    @SuppressWarnings("deprecation")
    private static void vibrate(Context context, long[] pattern, int[] amplitudes) {
        final Vibrator vibrator = context.getSystemService(Vibrator.class);
        if (vibrator == null || !vibrator.hasVibrator()) {
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            final android.os.VibrationEffect effect = vibrator.hasAmplitudeControl()
                ? android.os.VibrationEffect.createWaveform(pattern, amplitudes, -1)
                : android.os.VibrationEffect.createWaveform(pattern, -1);
            // Alarm usage: not damped or blocked like touch feedback.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                vibrator.vibrate(effect, android.os.VibrationAttributes.createForUsage(
                    android.os.VibrationAttributes.USAGE_ALARM));
            } else {
                vibrator.vibrate(effect, new android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_ALARM).build());
            }
        } else {
            vibrator.vibrate(pattern, -1, new android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_ALARM).build());
        }
    }
}
