// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.best.deskclock.provider.CalendarProfile;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.List;

/** #35 and #36: how a calendar alarm rings when it starts. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class CalendarRingModeTest {

    private static final String OFFICE = CalendarWifi.toJson(List.of(new CalendarWifi.Network("Office", "")));
    private static final String HOME = CalendarWifi.toJson(List.of(new CalendarWifi.Network("Home", "")));

    /** Planned: sound, vibration, no flash. */
    private static final CalendarRingMode PLANNED = new CalendarRingMode(true, true, false, null);

    /** The phone is near "Office" only. */
    private static CalendarWifi.Result atOffice(List<CalendarWifi.Network> networks) {
        return networks.get(0).ssid.equals("Office") ? CalendarWifi.Result.NEAR : CalendarWifi.Result.NOT_NEAR;
    }

    private static CalendarProfile profile(boolean vibrate, String vibrateNets, boolean flash, String flashNets) {
        final CalendarProfile p = new CalendarProfile();
        p.vibrateWifi = vibrate;
        p.vibrateWifiNetworks = vibrateNets;
        p.flashWifi = flash;
        p.flashWifiNetworks = flashNets;
        return p;
    }

    @Test
    public void bothOffRingsAsPlanned() {
        final CalendarRingMode m = CalendarRingMode.decide(PLANNED, profile(false, OFFICE, false, OFFICE), 0,
            CalendarRingModeTest::atOffice);
        assertTrue(m.sound);
        assertTrue(m.vibrate);
        assertNull(m.reason);
    }

    @Test
    public void nearTheVibrateNetworkOnlyVibrates() {
        final CalendarRingMode m = CalendarRingMode.decide(PLANNED, profile(true, OFFICE, true, HOME), 0,
            CalendarRingModeTest::atOffice);
        assertFalse(m.sound);
        assertTrue(m.vibrate);
        assertFalse(m.flash);
        assertEquals(CalendarRingMode.REASON_VIBRATE, m.reason);
    }

    @Test
    public void nearTheFlashNetworkOnlyFlashes() {
        final CalendarRingMode m = CalendarRingMode.decide(PLANNED, profile(true, HOME, true, OFFICE), 0,
            CalendarRingModeTest::atOffice);
        assertFalse(m.sound);
        assertFalse(m.vibrate);
        assertTrue(m.flash);
        assertEquals(CalendarRingMode.REASON_FLASH, m.reason);
    }

    @Test
    public void nearBothVibratesAndFlashes() {
        final CalendarRingMode m = CalendarRingMode.decide(PLANNED, profile(true, OFFICE, true, OFFICE), 0,
            CalendarRingModeTest::atOffice);
        assertFalse(m.sound);
        assertTrue(m.vibrate);
        assertTrue(m.flash);
        assertEquals(CalendarRingMode.REASON_VIBRATE_FLASH, m.reason);
    }

    @Test
    public void elsewhereRingsAsPlanned() {
        final CalendarRingMode m = CalendarRingMode.decide(PLANNED, profile(true, HOME, true, HOME), 0,
            CalendarRingModeTest::atOffice);
        assertTrue(m.sound);
        assertNull(m.reason);
    }

    @Test
    public void wifiNotCheckedRingsAsPlannedAndSaysSo() {
        final CalendarRingMode m = CalendarRingMode.decide(PLANNED, profile(true, OFFICE, false, ""), 0,
            networks -> CalendarWifi.Result.NO_SCAN);
        assertTrue(m.sound);
        assertTrue(m.vibrate);
        assertEquals(CalendarRingMode.REASON_UNCHECKED, m.reason);
    }

    @Test
    public void wifiOffCountsAsAway() {
        final CalendarRingMode m = CalendarRingMode.decide(PLANNED, profile(true, OFFICE, false, ""), 0,
            networks -> CalendarWifi.Result.WIFI_OFF);
        assertTrue(m.sound);
        assertNull(m.reason);
    }

    /** #36: a silenced profile has no sound but always vibrates, whatever the Wi-Fi. */
    @Test
    public void silencedProfileVibratesWithoutSound() {
        final CalendarProfile p = profile(true, OFFICE, false, "");
        p.silentUntil = CalendarProfile.SILENT_FOREVER;
        // Planned without vibration: it vibrates anyway (Denis 2026-12-05).
        final CalendarRingMode noVibration = new CalendarRingMode(true, false, false, null);
        final CalendarRingMode m = CalendarRingMode.decide(noVibration, p, 0, CalendarRingModeTest::atOffice);
        assertFalse(m.sound);
        assertTrue(m.vibrate);
        assertEquals(CalendarRingMode.REASON_SILENCED, m.reason);
        // Silent until a time that has passed: rings again.
        p.silentUntil = 1000;
        assertEquals(CalendarRingMode.REASON_VIBRATE,
            CalendarRingMode.decide(PLANNED, p, 2000, CalendarRingModeTest::atOffice).reason);
    }

    private static final android.content.Context CONTEXT =
        androidx.test.core.app.ApplicationProvider.getApplicationContext();

    @Test
    public void cardSaysNothingWithoutTheOptions() {
        assertNull(CalendarRingMode.describe(CONTEXT, profile(false, OFFICE, false, OFFICE), 0));
    }

    @Test
    public void cardNamesVibrateOnly() {
        final CalendarRingMode.CardLine line = CalendarRingMode.describe(CONTEXT, profile(true, OFFICE, false, HOME), 0);
        assertEquals("Vibrates only, no sound, near Office", line.text);
        assertTrue(line.vibrates);
    }

    @Test
    public void cardNamesFlashOnly() {
        final CalendarRingMode.CardLine line = CalendarRingMode.describe(CONTEXT, profile(false, OFFICE, true, HOME), 0);
        assertEquals("Flashes only, no sound, near Home", line.text);
        assertFalse(line.vibrates);
    }

    @Test
    public void cardNamesBoth() {
        assertEquals("Vibrates and flashes, no sound, near Office",
            CalendarRingMode.describe(CONTEXT, profile(true, OFFICE, true, OFFICE), 0).text);
        assertEquals("No sound: vibrates only near Office, flashes only near Home",
            CalendarRingMode.describe(CONTEXT, profile(true, OFFICE, true, HOME), 0).text);
    }

    @Test
    public void cardHidesTheLineWithoutSound() {
        final CalendarProfile vibrateOnly = profile(true, OFFICE, true, OFFICE);
        vibrateOnly.vibrateOnly = true;
        assertNull(CalendarRingMode.describe(CONTEXT, vibrateOnly, 0));
    }

    /** Denis: ring only near "Home", vibrate only near "Home2", both in range: the quiet option wins. */
    @Test
    public void theQuietOptionWinsOverTheWifiThatLetsTheAlarmRing() {
        final String home = CalendarWifi.toJson(List.of(new CalendarWifi.Network("Home", "")));
        final String home2 = CalendarWifi.toJson(List.of(new CalendarWifi.Network("Home2", "")));
        final CalendarProfile p = profile(true, home2, false, "");
        p.wifiCheck = true;
        p.wifiNetworks = home;
        final CalendarRingMode m = CalendarRingMode.decide(PLANNED, p, 0, networks -> CalendarWifi.Result.NEAR);
        assertFalse(m.sound);
        assertTrue(m.vibrate);
        assertEquals(CalendarRingMode.REASON_VIBRATE, m.reason);
    }

    /** The bell and the Wi-Fi options together: silenced near the flash network vibrates and flashes. */
    @Test
    public void silencedNearTheFlashNetworkVibratesAndFlashes() {
        final CalendarProfile p = profile(true, HOME, true, OFFICE);
        p.silentUntil = CalendarProfile.SILENT_FOREVER;
        final CalendarRingMode m = CalendarRingMode.decide(PLANNED, p, 0, CalendarRingModeTest::atOffice);
        assertFalse(m.sound);
        assertTrue(m.vibrate);
        assertTrue(m.flash);
        assertEquals(CalendarRingMode.REASON_SILENCED, m.reason);
        // Away from it: silenced as always, vibrates without flash.
        final CalendarProfile away = profile(true, OFFICE, true, HOME);
        away.silentUntil = CalendarProfile.SILENT_FOREVER;
        final CalendarRingMode a = CalendarRingMode.decide(PLANNED, away, 0, CalendarRingModeTest::atOffice);
        assertFalse(a.sound);
        assertTrue(a.vibrate);
        assertFalse(a.flash);
    }

    /** Review 2026-12-06: silencing takes the sound away and adds nothing to a soundless profile. */
    @Test
    public void silencedProfileWithoutSoundStaysAsItIs() {
        final CalendarProfile p = profile(false, "", true, OFFICE);
        p.silentUntil = CalendarProfile.SILENT_FOREVER;
        final CalendarRingMode flashOnly = new CalendarRingMode(false, false, true, null);
        final CalendarRingMode m = CalendarRingMode.decide(flashOnly, p, 0, CalendarRingModeTest::atOffice);
        assertFalse(m.sound);
        assertFalse(m.vibrate);
        assertTrue(m.flash);
    }

    /** A silenced profile vibrates for sure, so it never waits for a Wi-Fi scan. */
    @Test
    public void silencedProfileNeverWaitsForAScan() {
        final CalendarProfile p = profile(false, "", true, OFFICE);
        p.silentUntil = CalendarProfile.SILENT_FOREVER;
        final CalendarRingMode m = CalendarRingMode.decide(PLANNED, p, 0, networks -> CalendarWifi.Result.NO_SCAN);
        assertTrue(m.vibrate);
        assertFalse(m.needsScan);
    }
}
