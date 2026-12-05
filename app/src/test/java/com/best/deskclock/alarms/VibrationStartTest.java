// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.alarms;

import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.media.RingtoneManager;
import android.os.Looper;
import android.os.Vibrator;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.provider.AlarmInstance;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.time.Duration;
import java.util.Calendar;

/** Issue #28: an alarm with sound vibrates right away, whatever delay an old install stored. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class VibrationStartTest {

    @After
    public void tearDown() {
        AlarmKlaxon.stop();
    }

    @Test
    public void alarmWithSoundVibratesWithoutTheOldDelay() {
        final Application context = ApplicationProvider.getApplicationContext();
        // A delay of 10 minutes, stored by an older version.
        DeskClockApplication.getDefaultSharedPreferences(context).edit()
            .putInt("key_vibration_start_delay", 600).commit();
        final AlarmInstance instance = new AlarmInstance(Calendar.getInstance(), 1L);
        instance.mVibrate = true;
        instance.mRingtone = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);

        AlarmKlaxon.start(instance);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));

        assertTrue(shadowOf(context.getSystemService(Vibrator.class)).isVibrating());
    }
}
