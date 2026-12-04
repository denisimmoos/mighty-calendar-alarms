// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.timer;

import static android.text.format.DateUtils.MINUTE_IN_MILLIS;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Looper;
import android.os.Vibrator;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.Timer;
import com.best.deskclock.settings.PreferencesDefaultValues;
import com.best.deskclock.settings.PreferencesKeys;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowVibrator;

import java.time.Duration;

/** Issue #8: the minute signals of the 60-minute timer play without the Timer tab. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class TimerSignalsTest {

    private Application mContext;
    private SharedPreferences mPrefs;
    private Timer mTimer;

    @Before
    public void setUp() {
        mContext = ApplicationProvider.getApplicationContext();
        mPrefs = DeskClockApplication.getDefaultSharedPreferences(mContext);
        mPrefs.edit().putString(PreferencesKeys.KEY_TIMER_STYLE, PreferencesDefaultValues.TIMER_STYLE_DISK)
            // Vibrate instead of beep, so the test can see the signals.
            .putString(PreferencesKeys.KEY_TIMER_DISK_SIGNAL, "vibrate").apply();
    }

    @After
    public void tearDown() {
        if (mTimer != null) {
            DataModel.getDataModel().removeTimer(DataModel.getDataModel().getTimer(mTimer.getId()));
        }
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
    }

    private void startTimer(long length, TimerDiskVibrationChoice choice) {
        mTimer = DataModel.getDataModel().addTimer(length, "", "", false);
        choice.save(mPrefs, mTimer.getId());
        DataModel.getDataModel().startTimer(DataModel.getDataModel().getTimer(mTimer.getId()));
    }

    private boolean started(Class<?> service) {
        boolean found = false;
        Intent next;
        while ((next = Shadows.shadowOf(mContext).getNextStartedService()) != null) {
            found |= next.getComponent() != null && service.getName().equals(next.getComponent().getClassName());
        }
        return found;
    }

    private ShadowVibrator vibrator() {
        return Shadows.shadowOf(mContext.getSystemService(Vibrator.class));
    }

    @Test
    public void untilNextMinuteFollowsMinutesLeftOrSinceStart() {
        // 4:23 left of 10:00: the count of minutes left changes in 23 s.
        assertEquals(23_020, TimerSignals.untilNextMinute(10 * MINUTE_IN_MILLIS, 4 * MINUTE_IN_MILLIS + 23_000, false));
        // 5:37 since the start: the next minute since the start comes in 23 s.
        assertEquals(23_020, TimerSignals.untilNextMinute(10 * MINUTE_IN_MILLIS, 4 * MINUTE_IN_MILLIS + 23_000, true));
        assertEquals(-1, TimerSignals.untilNextMinute(10 * MINUTE_IN_MILLIS, 0, false));
    }

    @Test
    public void runningTimerWithSignalsStartsTheServiceAndSignalsEachMinute() {
        startTimer(3 * MINUTE_IN_MILLIS, new TimerDiskVibrationChoice(true, false, false, true));
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));

        assertTrue("no foreground service", started(TimerSignalService.class));
        // The start is signalled.
        assertNotNull("no start signal", vibrator().getVibrationAttributesFromLastVibration());

        // A minute later, without any screen: the next signal.
        ShadowVibrator.reset();
        assertNull(vibrator().getVibrationAttributesFromLastVibration());
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(61));
        assertNotNull("no minute signal", vibrator().getVibrationAttributesFromLastVibration());
    }

    @Test
    public void timerWithoutSignalsStartsNoService() {
        startTimer(3 * MINUTE_IN_MILLIS, new TimerDiskVibrationChoice(false, false, false, true));
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));
        assertTrue(!started(TimerSignalService.class));
    }

    @Test
    public void pausingTheTimerStopsTheService() {
        startTimer(3 * MINUTE_IN_MILLIS, new TimerDiskVibrationChoice(true, false, false, true));
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));
        DataModel.getDataModel().pauseTimer(DataModel.getDataModel().getTimer(mTimer.getId()));
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));
        boolean stopped = false;
        Intent next;
        while ((next = Shadows.shadowOf(mContext).getNextStoppedService()) != null) {
            stopped |= TimerSignalService.class.getName().equals(next.getComponent().getClassName());
        }
        assertTrue("service not stopped", stopped);
    }
}
