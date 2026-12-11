// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.ringtone;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Alarms and timers on headphones or Bluetooth: as media up to Android 16, as alarm sound from
 * Android 17 on, where an app in the background may only play alarm sound.
 */
public class RingtonePlayerUsageTest {

    @Test
    public void externalDevicePlaysAsMediaUpToAndroid16() {
        assertTrue(RingtonePlayer.playsAsMedia(true, 26));
        assertTrue(RingtonePlayer.playsAsMedia(true, 36));
    }

    @Test
    public void externalDevicePlaysAsAlarmFromAndroid17() {
        assertFalse(RingtonePlayer.playsAsMedia(true, 37));
        assertFalse(RingtonePlayer.playsAsMedia(true, 38));
    }

    @Test
    public void speakerAlwaysPlaysAsAlarm() {
        assertFalse(RingtonePlayer.playsAsMedia(false, 26));
        assertFalse(RingtonePlayer.playsAsMedia(false, 37));
    }
}
