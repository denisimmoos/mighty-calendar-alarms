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
 */
public final class TimerDiskVibrations {

    private static final long[] ONE = {0, 70};
    private static final long[] TWO = {0, 70, 130, 70};

    /** Whole minutes left (rounded up) of each running timer at the last check. */
    private final SparseIntArray mLastMinutes = new SparseIntArray();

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
    public int check(Context context, List<Timer> timers, boolean everyMinute, boolean everyFive) {
        int result = 0;
        final SparseIntArray now = new SparseIntArray();
        for (Timer timer : timers) {
            if (!timer.isRunning()) {
                continue;
            }
            final int minutes = minutesLeftRoundedUp(timer.getRemainingTime());
            final int last = mLastMinutes.get(timer.getId(), -1);
            now.put(timer.getId(), minutes);
            // Only when the time ran down by exactly one step; not after a drag or "+1:00".
            if (last == minutes + 1) {
                result = Math.max(result, buzzes(minutes, everyMinute, everyFive));
            }
        }
        mLastMinutes.clear();
        for (int i = 0; i < now.size(); i++) {
            mLastMinutes.put(now.keyAt(i), now.valueAt(i));
        }
        if (result > 0) {
            vibrate(context, result == 2 ? TWO : ONE);
        }
        return result;
    }

    public void clear() {
        mLastMinutes.clear();
    }

    @SuppressWarnings("deprecation")
    private static void vibrate(Context context, long[] pattern) {
        final Vibrator vibrator = context.getSystemService(Vibrator.class);
        if (vibrator == null || !vibrator.hasVibrator()) {
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(android.os.VibrationEffect.createWaveform(pattern, -1));
        } else {
            vibrator.vibrate(pattern, -1);
        }
    }
}
