// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.timer;

import static android.text.format.DateUtils.MINUTE_IN_MILLIS;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.VisibleForTesting;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.data.Timer;
import com.best.deskclock.data.TimerListener;

import java.util.List;

/**
 * Plays the minute and 5-minute signals of the 60-minute timer face, also with the screen off,
 * the phone locked or another app open (issue #8). Lives for the whole process, on the main thread:
 * it checks the timers whenever one changes and at each next full minute.
 * While a timer with signals runs, {@link TimerSignalService} keeps a foreground service and a
 * wake lock, so the checks also come in deep sleep.
 */
public final class TimerSignals implements TimerListener {

    /** Changes (start, resume, a drag) are checked once they have settled. */
    private static final long SETTLE_MS = 300;
    /** Shortest and longest wait until the next check. */
    private static final long MIN_WAIT_MS = 50;
    private static final long MAX_WAIT_MS = MINUTE_IN_MILLIS;

    private static final TimerDiskVibrationChoice NONE = new TimerDiskVibrationChoice(false, false, false, false);

    private static TimerSignals sInstance;

    private final Context mContext;
    private final SharedPreferences mPrefs;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final TimerDiskVibrations mVibrations = new TimerDiskVibrations();
    private final Runnable mCheck = this::check;
    // Kept here: SharedPreferences holds its listeners weakly.
    private final SharedPreferences.OnSharedPreferenceChangeListener mPrefsListener =
        (prefs, key) -> checkSoon();

    private TimerSignals(Context context) {
        mContext = context.getApplicationContext();
        mPrefs = DeskClockApplication.getDefaultSharedPreferences(mContext);
    }

    /** Starts watching the timers; called once when the process starts. */
    public static void start(Context context) {
        if (sInstance != null) {
            if (sInstance.mContext == context.getApplicationContext()) {
                return;
            }
            // A new application object (only in tests): start over.
            DataModel.getDataModel().removeTimerListener(sInstance);
            sInstance.mHandler.removeCallbacks(sInstance.mCheck);
            TimerSignalService.stop(sInstance.mContext);
        }
        sInstance = new TimerSignals(context);
        DataModel.getDataModel().addTimerListener(sInstance);
        sInstance.mPrefs.registerOnSharedPreferenceChangeListener(sInstance.mPrefsListener);
        // The first check only learns where the timers are; it signals nothing.
        sInstance.check();
    }

    @Override
    public void timerAdded(Timer timer) {
        checkSoon();
    }

    @Override
    public void timerUpdated(Timer before, Timer after) {
        checkSoon();
    }

    @Override
    public void timerRemoved(Timer timer) {
        checkSoon();
    }

    private void checkSoon() {
        mHandler.removeCallbacks(mCheck);
        mHandler.postDelayed(mCheck, SETTLE_MS);
    }

    private void check() {
        mHandler.removeCallbacks(mCheck);
        final List<Timer> timers = DataModel.getDataModel().getTimers();
        final boolean disk = SettingsDAO.isTimerDiskStyle(mPrefs);
        // Without the disk view nothing is signalled, but the minutes are still followed, so a
        // timer started now is recognised as started later.
        mVibrations.check(mContext, timers, disk ? id -> TimerDiskVibrationChoice.get(mPrefs, id) : id -> NONE);
        final long wait = disk ? nextCheckIn(timers) : -1;
        if (wait < 0) {
            mVibrations.release();
            TimerSignalService.stop(mContext);
            return;
        }
        TimerSignalService.start(mContext);
        TimerSignalService.renew();
        mHandler.postDelayed(mCheck, wait);
    }

    /** @return the time until the next full minute of a running timer with signals, or -1 if none. */
    private long nextCheckIn(List<Timer> timers) {
        long wait = -1;
        for (Timer timer : timers) {
            if (!timer.isRunning()) {
                continue;
            }
            final TimerDiskVibrationChoice choice = TimerDiskVibrationChoice.get(mPrefs, timer.getId());
            if (!choice.any()) {
                continue;
            }
            final long next = untilNextMinute(timer.getTotalLength(), timer.getRemainingTime(), choice.sinceStart());
            if (next >= 0 && (wait < 0 || next < wait)) {
                wait = next;
            }
        }
        return wait;
    }

    /**
     * @return the time until the minute count of a running timer changes next: minutes left
     * (rounded up) or minutes since the start; -1 once it has run out.
     */
    @VisibleForTesting
    static long untilNextMinute(long totalLength, long remaining, boolean sinceStart) {
        if (remaining <= 0) {
            return -1;
        }
        final long elapsed = Math.max(0, totalLength - remaining);
        final long wait = sinceStart
            ? MINUTE_IN_MILLIS - elapsed % MINUTE_IN_MILLIS
            : (remaining % MINUTE_IN_MILLIS == 0 ? MINUTE_IN_MILLIS : remaining % MINUTE_IN_MILLIS);
        // A little after the boundary, so the count has already changed.
        return Math.max(MIN_WAIT_MS, Math.min(MAX_WAIT_MS, wait + 20));
    }
}
