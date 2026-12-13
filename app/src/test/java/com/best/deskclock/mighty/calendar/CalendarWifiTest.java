// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.Application;
import android.content.ContentResolver;
import android.location.LocationManager;
import android.net.wifi.ScanResult;
import android.net.wifi.SupplicantState;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.SystemClock;
import android.provider.CalendarContract;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.alarms.AlarmStateManager;
import com.best.deskclock.provider.Alarm;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowScanResult;
import org.robolectric.shadows.ShadowWifiInfo;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class CalendarWifiTest {

    private Application mContext;
    private ContentResolver mCr;
    private CalendarProfile mProfile;
    private WifiManager mWifi;

    @Before
    public void setUp() {
        mContext = ApplicationProvider.getApplicationContext();
        mCr = mContext.getContentResolver();
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.READ_CALENDAR,
            Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_BACKGROUND_LOCATION);
        Shadows.shadowOf(mContext.getSystemService(LocationManager.class)).setLocationEnabled(true);
        mWifi = mContext.getSystemService(WifiManager.class);
        mWifi.setWifiEnabled(true);
        connect(null, null);
        Shadows.shadowOf(mWifi).setScanResults(new ArrayList<>());
        Robolectric.setupContentProvider(CalendarAlarmSyncTest.FakeCalendarProvider.class, CalendarContract.AUTHORITY);

        mProfile = new CalendarProfile();
        mProfile.name = "Home";
        mProfile.calendarId = 7;
        mProfile.calendarName = "Calendar 7";
        mProfile.accountName = "someone@example.com";
        mProfile.titleRegex = "^Alarm:";
        mProfile.addProfile(mCr);
        final Calendar c = Calendar.getInstance();
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        c.add(Calendar.HOUR_OF_DAY, 2);
        CalendarAlarmSyncTest.clearEvents();
        CalendarAlarmSyncTest.addEvent(1, 7, c.getTimeInMillis(), "Alarm: Wake up");
        CalendarAlarmSync.syncAll(mContext);
    }

    @After
    public void drain() throws Exception {
        CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
        com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
    }

    /** The permissions screen shows the location entry only once a profile uses the Wi-Fi condition. */
    @Test
    public void locationEntryIsNeededOnlyWithWifiCondition() {
        assertFalse(com.best.deskclock.settings.PermissionsManagementActivity.PermissionsManagementFragment
            .isLocationPermissionNeeded(mContext));
        mProfile.wifiCheck = true;
        mProfile.updateProfile(mCr);
        assertTrue(com.best.deskclock.settings.PermissionsManagementActivity.PermissionsManagementFragment
            .isLocationPermissionNeeded(mContext));
    }

    private void connect(String ssid, String bssid) {
        final WifiInfo info = ShadowWifiInfo.newInstance();
        if (ssid != null) {
            Shadows.shadowOf(info).setSSID(ssid);
            Shadows.shadowOf(info).setBSSID(bssid);
            Shadows.shadowOf(info).setSupplicantState(SupplicantState.COMPLETED);
        } else {
            Shadows.shadowOf(info).setSupplicantState(SupplicantState.DISCONNECTED);
        }
        Shadows.shadowOf(mWifi).setConnectionInfo(info);
    }

    private void seeInRange(String ssid, String bssid, long ageMs) {
        final ScanResult result = ShadowScanResult.newInstance(ssid, bssid, "", -50, 2412);
        result.timestamp = (SystemClock.elapsedRealtime() - ageMs) * 1000L;
        final List<ScanResult> results = new ArrayList<>();
        results.add(result);
        Shadows.shadowOf(mWifi).setScanResults(results);
    }

    private void useWifi(boolean on, CalendarWifi.Network... networks) {
        mProfile.wifiCheck = on;
        mProfile.wifiNetworks = CalendarWifi.toJson(java.util.Arrays.asList(networks));
        mProfile.updateProfile(mCr);
    }

    private AlarmInstance instance() {
        final long alarmId = CalendarAlarmEvent.getEventsForProfile(mCr, mProfile.id).get(0).alarmId;
        return AlarmInstance.getInstancesByAlarmId(mCr, alarmId).get(0);
    }

    /** @return {@code true} if the alarm rang, {@code false} if it stayed quiet. */
    private boolean fire() {
        final AlarmInstance instance = instance();
        AlarmStateManager.setFiredState(mContext, instance);
        final AlarmInstance after = AlarmInstance.getInstance(mCr, instance.mId);
        return after != null && after.mAlarmState == AlarmInstance.FIRED_STATE;
    }

    @Test
    public void networksAreStoredAndMatchedByNameMacOrBoth() {
        final List<CalendarWifi.Network> networks = new ArrayList<>();
        networks.add(new CalendarWifi.Network("Home", ""));
        networks.add(new CalendarWifi.Network("", "AA-BB-CC-DD-EE-FF"));
        networks.add(new CalendarWifi.Network("Office", "11:22:33:44:55:66"));
        final List<CalendarWifi.Network> back = CalendarWifi.parse(CalendarWifi.toJson(networks));
        assertEquals(networks, back);
        assertEquals("aa:bb:cc:dd:ee:ff", back.get(1).bssid);
        assertEquals("", CalendarWifi.toJson(new ArrayList<>()));
        assertTrue(CalendarWifi.parse("").isEmpty());
        assertTrue(CalendarWifi.parse("not json").isEmpty());

        assertTrue(back.get(0).matches("\"Home\"", "00:00:00:00:00:01"));
        assertFalse(back.get(0).matches("Home2", null));
        assertTrue(back.get(1).matches("Anything", "AA:BB:CC:DD:EE:FF"));
        assertFalse(back.get(1).matches("Anything", "aa:bb:cc:dd:ee:00"));
        assertTrue(back.get(2).matches("Office", "11:22:33:44:55:66"));
        assertFalse(back.get(2).matches("Office", "11:22:33:44:55:67"));
        assertFalse(back.get(2).matches("Other", "11:22:33:44:55:66"));

        assertTrue(CalendarWifi.isValidBssid("aa:bb:cc:dd:ee:ff"));
        assertTrue(CalendarWifi.isValidBssid(""));
        assertFalse(CalendarWifi.isValidBssid("aa:bb:cc"));
        // Android's placeholder for a hidden MAC address would match every network.
        assertFalse(CalendarWifi.isValidBssid("02:00:00:00:00:00"));
    }

    @Test
    public void nextAlarmShownSkipsAlarmsThatStayQuietAwayFromTheWifi() {
        final Calendar c = Calendar.getInstance();
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        c.add(Calendar.HOUR_OF_DAY, 5);
        CalendarAlarmSyncTest.addEvent(2, 8, c.getTimeInMillis(), "Meeting");
        final CalendarProfile work = new CalendarProfile();
        work.name = "Work";
        work.calendarId = 8;
        work.titleRegex = "Meeting";
        work.addProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);
        final long homeAlarm = CalendarAlarmEvent.getEventsForProfile(mCr, mProfile.id).get(0).alarmId;
        final long workAlarm = CalendarAlarmEvent.getEventsForProfile(mCr, work.id).get(0).alarmId;

        // Without a Wi-Fi condition the earlier alarm is next.
        assertEquals(homeAlarm, (long) AlarmStateManager.getNextRingingAlarm(mContext).mAlarmId);

        // Away from the home Wi-Fi: it stays quiet, so the later one is shown, but stays scheduled.
        useWifi(true, new CalendarWifi.Network("Home", ""));
        connect("Cafe", "11:11:11:11:11:11");
        assertEquals(workAlarm, (long) AlarmStateManager.getNextRingingAlarm(mContext).mAlarmId);
        assertEquals(homeAlarm, (long) AlarmStateManager.getNextFiringAlarm(mContext).mAlarmId);

        // Back home: the earlier one again.
        connect("Home", "aa:bb:cc:dd:ee:ff");
        assertEquals(homeAlarm, (long) AlarmStateManager.getNextRingingAlarm(mContext).mAlarmId);

        // Wi-Fi off: shown only if the profile rings anyway.
        mWifi.setWifiEnabled(false);
        assertEquals(workAlarm, (long) AlarmStateManager.getNextRingingAlarm(mContext).mAlarmId);
        mProfile.wifiOffRings = true;
        mProfile.updateProfile(mCr);
        assertEquals(homeAlarm, (long) AlarmStateManager.getNextRingingAlarm(mContext).mAlarmId);
    }

    @Test
    public void nextAlarmShownKeepsAnAlarmAnotherProfileRingsFor() {
        // A second profile below matches the same event and has no Wi-Fi condition.
        final CalendarProfile anywhere = new CalendarProfile();
        anywhere.name = "Anywhere";
        anywhere.calendarId = 7;
        anywhere.titleRegex = "^Alarm:";
        anywhere.addProfile(mCr);
        useWifi(true, new CalendarWifi.Network("Home", ""));
        connect("Cafe", "11:11:11:11:11:11");
        final long alarm = CalendarAlarmEvent.getEventsForProfile(mCr, mProfile.id).get(0).alarmId;
        assertEquals(alarm, (long) AlarmStateManager.getNextRingingAlarm(mContext).mAlarmId);
        // Only one profile: nothing left to show.
        anywhere.enabled = false;
        anywhere.updateProfile(mCr);
        assertNull(AlarmStateManager.getNextRingingAlarm(mContext));
    }

    @Test
    public void wifiCheckIsOffByDefault() {
        final CalendarProfile fresh = CalendarProfile.getProfile(mCr, mProfile.id);
        assertFalse(fresh.wifiCheck);
        assertEquals("", fresh.wifiNetworks);
        // Away from any Wi-Fi, an alarm without the check rings.
        assertTrue(fire());
    }

    @Test
    public void ringsWhenConnectedToTheChosenWifi() {
        useWifi(true, new CalendarWifi.Network("Home", ""));
        connect("Home", "aa:bb:cc:dd:ee:ff");
        assertTrue(fire());
    }

    @Test
    public void ringsWhenTheChosenAccessPointWasSeenInRange() {
        useWifi(true, new CalendarWifi.Network("", "aa:bb:cc:dd:ee:ff"));
        seeInRange("Neighbour", "AA:BB:CC:DD:EE:FF", 60_000);
        assertTrue(fire());
    }

    @Test
    public void staysQuietAwayFromTheChosenWifiAndIsUsedUp() {
        useWifi(true, new CalendarWifi.Network("Home", ""));
        connect("Cafe", "11:11:11:11:11:11");
        // A fresh scan that sees only the cafe.
        seeInRange("Cafe", "11:11:11:11:11:11", 60_000);
        final long alarmId = instance().mAlarmId;
        assertEquals(CalendarWifi.Result.NOT_NEAR, CalendarWifiGate.shouldSkip(mContext, instance()));
        assertFalse(fire());
        // Like a dismissed alarm: gone, and not created again by the next check.
        assertNull(Alarm.getAlarm(mCr, alarmId));
        CalendarAlarmSync.syncAll(mContext);
        assertTrue(CalendarAlarmEvent.getEventsForProfile(mCr, mProfile.id).get(0).isDismissed());
        assertTrue(Alarm.getAlarms(mCr, null).isEmpty());
    }

    @Test
    public void oldScanOfTheChosenWifiDoesNotCountButAFreshScanDecides() {
        useWifi(true, new CalendarWifi.Network("Home", ""));
        connect(null, null);
        // A scan from long ago doesn't count, and a fresh one without the network means away.
        final List<ScanResult> results = new ArrayList<>();
        final ScanResult old = ShadowScanResult.newInstance("Home", "aa:bb:cc:dd:ee:ff", "", -50, 2412);
        old.timestamp = (SystemClock.elapsedRealtime() - 2 * CalendarWifi.MAX_SCAN_AGE_MS) * 1000L;
        final ScanResult fresh = ShadowScanResult.newInstance("Cafe", "11:11:11:11:11:11", "", -50, 2412);
        fresh.timestamp = (SystemClock.elapsedRealtime() - 60_000) * 1000L;
        results.add(old);
        results.add(fresh);
        Shadows.shadowOf(mWifi).setScanResults(results);
        assertEquals(CalendarWifi.Result.NOT_NEAR, CalendarWifiGate.shouldSkip(mContext, instance()));
    }

    /**
     * Two chosen networks, not connected, only in range of the second one with a weak signal:
     * a later scan that misses it must not make the phone "away" within 30 minutes.
     */
    @Test
    public void ringsNearTheSecondChosenWifiAlsoWhenTheLastScanMissedIt() {
        useWifi(true, new CalendarWifi.Network("Home Wi-Fi", ""), new CalendarWifi.Network("Office", ""));
        connect(null, null);
        seeInRange("Office", "33:33:33:33:33:33", 5 * 60_000L);
        assertNull(CalendarWifiGate.shouldSkip(mContext, instance()));
        // The next scan sees only another network.
        seeInRange("Cafe", "11:11:11:11:11:11", 60_000L);
        assertNull(CalendarWifiGate.shouldSkip(mContext, instance()));
        assertTrue(fire());
    }

    @Test
    public void networkSeenLongerThanHalfAnHourAgoIsForgotten() {
        useWifi(true, new CalendarWifi.Network("Home Wi-Fi", ""), new CalendarWifi.Network("Office", ""));
        connect(null, null);
        seeInRange("Office", "33:33:33:33:33:33", CalendarWifi.MAX_SCAN_AGE_MS + 60_000L);
        seeInRange("Cafe", "11:11:11:11:11:11", 60_000L);
        assertEquals(CalendarWifi.Result.NOT_NEAR, CalendarWifiGate.shouldSkip(mContext, instance()));
    }

    @Test
    public void seenWindowFromTheSettingsDecidesHowLongANetworkCounts() {
        useWifi(true, new CalendarWifi.Network("Home Wi-Fi", ""), new CalendarWifi.Network("Office", ""));
        connect(null, null);
        assertEquals(WifiSeenWindow.DEFAULT_MINUTES, WifiSeenWindow.getMinutes(mContext));
        // Seen 40 minutes ago: away with the default 30, in range with 60.
        final List<ScanResult> results = new ArrayList<>();
        final ScanResult office = ShadowScanResult.newInstance("Office", "33:33:33:33:33:33", "", -80, 2412);
        office.timestamp = (SystemClock.elapsedRealtime() - 40 * 60_000L) * 1000L;
        final ScanResult cafe = ShadowScanResult.newInstance("Cafe", "11:11:11:11:11:11", "", -50, 2412);
        cafe.timestamp = (SystemClock.elapsedRealtime() - 60_000L) * 1000L;
        results.add(office);
        results.add(cafe);
        Shadows.shadowOf(mWifi).setScanResults(results);
        assertEquals(CalendarWifi.Result.NOT_NEAR, CalendarWifiGate.shouldSkip(mContext, instance()));
        WifiSeenWindow.setMinutes(mContext, 60);
        assertNull(CalendarWifiGate.shouldSkip(mContext, instance()));
        // Remembered across scans with the longer window too.
        seeInRange("Cafe", "11:11:11:11:11:11", 60_000L);
        assertNull(CalendarWifiGate.shouldSkip(mContext, instance()));
        WifiSeenWindow.setMinutes(mContext, 10);
        assertEquals(CalendarWifi.Result.NOT_NEAR, CalendarWifiGate.shouldSkip(mContext, instance()));
        // Bounds and 5-minute steps.
        assertEquals(5, WifiSeenWindow.clamp(1));
        assertEquals(120, WifiSeenWindow.clamp(500));
        assertEquals(45, WifiSeenWindow.clamp(44));
    }

    /** Without CHANGE_WIFI_STATE Android refuses every scan request with a SecurityException. */
    @Test
    public void appMayAskForWifiScans() throws Exception {
        final String[] requested = mContext.getPackageManager().getPackageInfo(mContext.getPackageName(),
            android.content.pm.PackageManager.GET_PERMISSIONS).requestedPermissions;
        assertTrue(java.util.Arrays.asList(requested).contains(Manifest.permission.CHANGE_WIFI_STATE));
    }

    @Test
    public void namesMatchLikeAPersonReadsThem() {
        final CalendarWifi.Network network = new CalendarWifi.Network("Home Wi-Fi", "");
        assertTrue(network.matches("Home Wi-Fi ", ""));
        assertTrue(network.matches("\"Home  Wi-Fi\"", ""));
        assertFalse(network.matches("home wi-fi", ""));
        assertTrue(network.matches("Home\u200B Wi-Fi", ""));
        assertTrue(new CalendarWifi.Network("Caf\u00e9", "").matches("Cafe\u0301", ""));
        assertFalse(network.matches("Home Wi-Fi 2", ""));
        assertFalse(network.matches(null, ""));
    }

    /** Review 2026-12-06: a snoozed alarm rings anywhere, so the widget keeps showing it. */
    @Test
    public void snoozedAlarmAwayFromTheWifiStillShowsAsNext() {
        useWifi(true, new CalendarWifi.Network("Home", ""));
        connect("Cafe", "11:11:11:11:11:11");
        seeInRange("Cafe", "11:11:11:11:11:11", 60_000);
        final AlarmInstance instance = instance();
        assertTrue(new CalendarWifiGate.QuietCheck(mContext).staysQuiet(instance));
        instance.mAlarmState = AlarmInstance.SNOOZE_STATE;
        assertFalse(new CalendarWifiGate.QuietCheck(mContext).staysQuiet(instance));
    }

    /** Issue #10: in deep sleep Android has no recent scan; the alarm rings and the log says why. */
    @Test
    public void ringsInDeepSleepWhenNoWifiScanIsPossible() {
        useWifi(true, new CalendarWifi.Network("Home", ""));
        // Wi-Fi dropped while asleep, and only a scan from hours ago.
        connect(null, null);
        seeInRange("Home", "aa:bb:cc:dd:ee:ff", 2 * CalendarWifi.MAX_SCAN_AGE_MS);
        assertEquals(CalendarWifi.Result.NO_SCAN, CalendarWifiGate.shouldSkip(mContext, instance()));
        assertTrue(fire());
        boolean logged = false;
        for (CalendarAlarmLog.Entry entry : CalendarAlarmLog.getEntries(mContext, mProfile.id)) {
            if (CalendarAlarmLog.RANG.equals(entry.type)) {
                assertEquals(CalendarAlarmLog.RANG_WIFI_UNCHECKED, entry.details);
                logged = true;
            }
        }
        assertTrue("no rang entry", logged);
    }

    @Test
    public void ringsInDeepSleepWhenConnectedToTheChosenWifi() {
        useWifi(true, new CalendarWifi.Network("Home", ""));
        connect("Home", "aa:bb:cc:dd:ee:ff");
        seeInRange("Home", "aa:bb:cc:dd:ee:ff", 2 * CalendarWifi.MAX_SCAN_AGE_MS);
        assertNull(CalendarWifiGate.shouldSkip(mContext, instance()));
        assertTrue(fire());
    }

    @Test
    public void waitingOffTheMainThreadEndsWithNoScanWhenNoneComes() throws Exception {
        useWifi(true, new CalendarWifi.Network("Home", ""));
        connect(null, null);
        final List<CalendarWifi.Network> networks = CalendarWifi.parse(
            CalendarProfile.getProfile(mCr, mProfile.id).wifiNetworks);
        final java.util.concurrent.ExecutorService background = java.util.concurrent.Executors.newSingleThreadExecutor();
        try {
            assertEquals(CalendarWifi.Result.NO_SCAN,
                background.submit(() -> CalendarWifi.checkAfterScan(mContext, networks, 2_000)).get());
            seeInRange("Home", "aa:bb:cc:dd:ee:ff", 1_000);
            assertEquals(CalendarWifi.Result.NEAR,
                background.submit(() -> CalendarWifi.checkAfterScan(mContext, networks, 2_000)).get());
        } finally {
            background.shutdown();
        }
    }

    // Issue #32: the decisions before a calendar alarm rings, in CalendarAlarmHooks.beforeFire.

    @Test
    public void beforeFireRingsNearTheChosenWifi() {
        useWifi(true, new CalendarWifi.Network("Home", ""));
        connect("Home", "aa:bb:cc:dd:ee:ff");
        final CalendarAlarmHooks.Decision decision = CalendarAlarmHooks.beforeFire(mContext, instance());
        assertEquals(CalendarAlarmHooks.Decision.Action.RING, decision.action);
        assertNull(decision.logDetails);
        assertTrue(decision.replaced.isEmpty());
    }

    @Test
    public void beforeFireSkipsAwayFromTheChosenWifi() {
        useWifi(true, new CalendarWifi.Network("Home", ""));
        connect("Cafe", "11:11:11:11:11:11");
        seeInRange("Cafe", "11:11:11:11:11:11", 60_000);
        final CalendarAlarmHooks.Decision decision = CalendarAlarmHooks.beforeFire(mContext, instance());
        assertEquals(CalendarAlarmHooks.Decision.Action.SKIP, decision.action);
        assertEquals(CalendarWifi.Result.NOT_NEAR, decision.skipReason);
        assertFalse(decision.rings());
    }

    @Test
    public void beforeFireRingsWithoutWifiScanAndSaysSo() {
        useWifi(true, new CalendarWifi.Network("Home", ""));
        connect(null, null);
        final CalendarAlarmHooks.Decision decision = CalendarAlarmHooks.beforeFire(mContext, instance());
        assertEquals(CalendarAlarmHooks.Decision.Action.RING, decision.action);
        assertEquals(CalendarAlarmLog.RANG_WIFI_UNCHECKED, decision.logDetails);
    }

    @Test
    public void beforeFireDoesNotCheckAnAlarmThatAlreadyRings() {
        useWifi(true, new CalendarWifi.Network("Home", ""));
        connect("Cafe", "11:11:11:11:11:11");
        final AlarmInstance instance = instance();
        instance.mAlarmState = AlarmInstance.FIRED_STATE;
        assertEquals(CalendarAlarmHooks.Decision.Action.RING,
            CalendarAlarmHooks.beforeFire(mContext, instance).action);
    }


    /** Android 10 and newer need "Allow all the time" for Wi-Fi in the background (#92). */
    @Test
    public void staysQuietWhenWifiCannotBeChecked() {
        org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q);
        useWifi(true, new CalendarWifi.Network("Home", ""));
        connect("Home", "aa:bb:cc:dd:ee:ff");
        Shadows.shadowOf(mContext).denyPermissions(Manifest.permission.ACCESS_BACKGROUND_LOCATION);
        assertEquals(CalendarWifi.Result.UNKNOWN, CalendarWifiGate.shouldSkip(mContext, instance()));
        assertFalse(fire());
    }

    /** Android 8 and 9 have no background location permission: location alone is enough (#92). */
    @Test
    @Config(sdk = 26)
    public void androidEightChecksWifiWithLocationAlone() {
        useWifi(true, new CalendarWifi.Network("Home", ""));
        connect("Home", "aa:bb:cc:dd:ee:ff");
        assertTrue(CalendarWifi.hasBackgroundPermission(mContext));
        assertNull(CalendarWifiGate.shouldSkip(mContext, instance()));
        assertTrue(fire());
    }

    @Test
    public void switchedOffCheckRingsAnywhereAndKeepsTheNetworks() {
        useWifi(false, new CalendarWifi.Network("Home", ""));
        assertTrue(fire());
        assertEquals(1, CalendarWifi.parse(CalendarProfile.getProfile(mCr, mProfile.id).wifiNetworks).size());
    }

    @Test
    public void nearbyNetworksListTheConnectedOneFirst() {
        connect("Home", "aa:bb:cc:dd:ee:ff");
        seeInRange("Neighbour", "11:22:33:44:55:66", 0);
        final List<CalendarWifi.Seen> seen = CalendarWifi.getNearbyNetworks(mContext);
        assertEquals(2, seen.size());
        assertTrue(seen.get(0).connected);
        assertEquals("Home", seen.get(0).ssid);
        assertEquals("11:22:33:44:55:66", seen.get(1).bssid);
    }

    @Test
    public void wifiSettingsAreInTheBackup() throws Exception {
        useWifi(true, new CalendarWifi.Network("Home", "aa:bb:cc:dd:ee:ff"));
        mProfile.wifiOffRings = true;
        mProfile.updateProfile(mCr);
        final org.json.JSONArray backup = CalendarProfileRestore.exportProfiles(mCr);
        CalendarAlarmSync.deleteProfile(mContext, mProfile.id);
        CalendarProfileRestore.replaceAll(mContext, backup);
        final CalendarProfile restored = CalendarProfile.getProfiles(mCr).get(0);
        assertTrue(restored.wifiCheck);
        assertTrue(restored.wifiOffRings);
        assertEquals(new CalendarWifi.Network("Home", "aa:bb:cc:dd:ee:ff"),
            CalendarWifi.parse(restored.wifiNetworks).get(0));
        assertNotNull(restored);
    }

    @Test
    public void ringsAnywayWithWifiOffOnlyWhenAsked() {
        useWifi(true, new CalendarWifi.Network("Home", ""));
        assertFalse(CalendarProfile.getProfile(mCr, mProfile.id).wifiOffRings);
        mWifi.setWifiEnabled(false);
        // Off by default: Wi-Fi off means the alarm stays quiet.
        assertTrue(CalendarWifiGate.shouldSkip(mContext, instance()) != null);
        mProfile.wifiOffRings = true;
        mProfile.updateProfile(mCr);
        assertTrue(CalendarProfile.getProfile(mCr, mProfile.id).wifiOffRings);
        assertTrue(fire());
    }

    @Test
    public void testOfTheProfileRingsAwayFromTheChosenWifi() {
        useWifi(true, new CalendarWifi.Network("Home", ""));
        connect("Cafe", "11:11:11:11:11:11");
        final AlarmInstance test = CalendarProfileTester.create(mContext, mProfile.id, System.currentTimeMillis());
        assertNull(CalendarWifiGate.shouldSkip(mContext, test));
        AlarmStateManager.setFiredState(mContext, test);
        assertEquals(AlarmInstance.FIRED_STATE, AlarmInstance.getInstance(mCr, test.mId).mAlarmState);
    }

    @Test
    public void ringAnywayWithWifiOffDoesNotRingAwayWithWifiOn() {
        useWifi(true, new CalendarWifi.Network("Home", ""));
        mProfile.wifiOffRings = true;
        mProfile.updateProfile(mCr);
        connect("Cafe", "11:11:11:11:11:11");
        seeInRange("Cafe", "11:11:11:11:11:11", 60_000);
        assertFalse(fire());
    }

    @Test
    public void profileShowsWhatTheWifiCheckMeansNow() {
        final CalendarWifiGate.Status noCheck = CalendarWifiGate.status(mContext,
            CalendarProfile.getProfile(mCr, mProfile.id), false);
        assertEquals(CalendarWifiGate.Status.NO_CHECK, noCheck);
        assertNull(CalendarWifiGate.describe(mContext, noCheck));

        useWifi(true, new CalendarWifi.Network("Home", ""));
        connect("Home", "aa:bb:cc:dd:ee:ff");
        assertStatus(CalendarWifiGate.Status.NEAR, false);

        connect("Cafe", "11:11:11:11:11:11");
        assertStatus(CalendarWifiGate.Status.AWAY, true);

        // Wi-Fi off skips the alarm, even if the phone was near a chosen network before.
        connect("Home", "aa:bb:cc:dd:ee:ff");
        mWifi.setWifiEnabled(false);
        assertStatus(CalendarWifiGate.Status.WIFI_OFF_SKIPS, true);
        assertEquals(CalendarWifi.Result.WIFI_OFF, CalendarWifiGate.shouldSkip(mContext, instance()));

        mProfile.wifiOffRings = true;
        mProfile.updateProfile(mCr);
        assertStatus(CalendarWifiGate.Status.WIFI_OFF_RINGS, false);
    }

    private void assertStatus(CalendarWifiGate.Status expected, boolean skipping) {
        final CalendarWifiGate.Status status = CalendarWifiGate.status(mContext,
            CalendarProfile.getProfile(mCr, mProfile.id), false);
        assertEquals(expected, status);
        assertEquals(skipping, CalendarWifiGate.isSkipping(status));
        assertNotNull(CalendarWifiGate.describe(mContext, status));
        // What the profile shows matches what happens when the alarm is due.
        assertEquals(skipping, CalendarWifiGate.shouldSkip(mContext, instance()) != null);
    }

    /** A snoozed alarm rings again with sound, also after leaving the Wi-Fi. */
    @Test
    public void snoozedAlarmRingsAgainAlsoAwayFromTheWifi() {
        useWifi(true, new CalendarWifi.Network("Home", ""));
        connect("Home", "aa:bb:cc:dd:ee:ff");
        assertTrue(fire());
        final AlarmInstance ringing = instance();
        AlarmStateManager.setSnoozeState(mContext, ringing, false);
        assertEquals(AlarmInstance.SNOOZE_STATE, AlarmInstance.getInstance(mCr, ringing.mId).mAlarmState);

        // Left home while snoozed, and a fresh scan sees only the cafe: it rings again anyway.
        connect("Cafe", "11:11:11:11:11:11");
        seeInRange("Cafe", "11:11:11:11:11:11", 60_000);
        AlarmStateManager.setFiredState(mContext, AlarmInstance.getInstance(mCr, ringing.mId));
        assertEquals(AlarmInstance.FIRED_STATE, AlarmInstance.getInstance(mCr, ringing.mId).mAlarmState);
        assertTrue(CalendarRingMode.decide(mContext, AlarmInstance.getInstance(mCr, ringing.mId)).sound);
    }

    /**
     * rings only near "Home", vibrates only near "Home2". Connected to Home
     * and Home2 in range: no sound. Being connected to Home must not count as "Home2 away".
     */
    @Test
    public void connectedToTheRingWifiAndTheQuietWifiInRangeVibratesWithoutSound() {
        useWifi(true, new CalendarWifi.Network("Home", ""));
        mProfile.vibrateWifi = true;
        mProfile.vibrateWifiNetworks = CalendarWifi.toJson(List.of(new CalendarWifi.Network("Home2", "")));
        mProfile.updateProfile(mCr);
        connect("Home", "aa:bb:cc:dd:ee:ff");
        seeInRange("Home2", "22:22:22:22:22:22", 60_000L);
        assertTrue(fire());
        final CalendarRingMode mode = CalendarRingMode.decide(mContext, instance());
        assertFalse(mode.sound);
        assertTrue(mode.vibrate);
        assertEquals(CalendarRingMode.REASON_VIBRATE, mode.reason);
    }

    /** Connected to Home with no recent scan: Home2 can't be ruled out, so it waits for a scan. */
    @Test
    public void connectedWithoutARecentScanWaitsForOneBeforeMakingASound() {
        mProfile.vibrateWifi = true;
        mProfile.vibrateWifiNetworks = CalendarWifi.toJson(List.of(new CalendarWifi.Network("Home2", "")));
        mProfile.updateProfile(mCr);
        connect("Home", "aa:bb:cc:dd:ee:ff");
        seeInRange("Home2", "22:22:22:22:22:22", CalendarWifi.MAX_SCAN_AGE_MS + 60_000L);
        final CalendarRingMode mode = CalendarRingMode.decide(mContext, instance());
        assertTrue(mode.needsScan);
        assertEquals(CalendarRingMode.REASON_UNCHECKED, mode.reason);
        // The scan comes: Home2 is in range.
        seeInRange("Home2", "22:22:22:22:22:22", 1_000L);
        assertFalse(CalendarRingMode.decideAfterScan(mContext, instance()).sound);
    }

    /** Rings only near "Home", connected to "Home2", Home in range: it rings. */
    @Test
    public void connectedToAnotherWifiWithTheChosenOneInRangeRings() {
        useWifi(true, new CalendarWifi.Network("Home", ""));
        connect("Home2", "22:22:22:22:22:22");
        seeInRange("Home", "aa:bb:cc:dd:ee:ff", 60_000L);
        assertNull(CalendarWifiGate.shouldSkip(mContext, instance()));
        assertTrue(fire());
    }

    /** Connected to another Wi-Fi and no recent scan: it can't tell, so the alarm rings. */
    @Test
    public void connectedToAnotherWifiWithoutARecentScanRings() {
        useWifi(true, new CalendarWifi.Network("Home", ""));
        connect("Home2", "22:22:22:22:22:22");
        assertEquals(CalendarWifi.Result.NO_SCAN, CalendarWifiGate.shouldSkip(mContext, instance()));
        assertTrue(fire());
    }
}
