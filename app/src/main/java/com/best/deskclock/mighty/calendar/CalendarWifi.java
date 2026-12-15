// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.net.wifi.ScanResult;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.location.LocationManagerCompat;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.SdkUtils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Wi-Fi networks a calendar profile rings near. A network is matched by its name (SSID), by the
 * MAC address of one access point (BSSID), or by both. The phone counts as near a network if it
 * is connected to it, or if its latest Wi-Fi scan saw it in range.
 */
public final class CalendarWifi {

    /**
     * Default of how long a network counts as in range after it was last seen; the user sets it
     * in Settings > Wi-Fi ({@link WifiSeenWindow}). Older results can't make the phone "near".
     */
    static final long MAX_SCAN_AGE_MS = TimeUnit.MINUTES.toMillis(WifiSeenWindow.DEFAULT_MINUTES);

    /** MAC address Android reports when the app may not see the real one. */
    private static final String HIDDEN_BSSID = "02:00:00:00:00:00";

    public enum Result {
        /** Connected to or in range of one of the networks. */
        NEAR,
        /** Wi-Fi could be checked and none of the networks is near. */
        NOT_NEAR,
        /** Wi-Fi could not be checked: no location permission or location off. */
        UNKNOWN,
        /** The phone's Wi-Fi is turned off, so it is near none of the networks. */
        WIFI_OFF,
        /**
         * Not connected to any Wi-Fi, and Android has no recent scan at all (it doesn't scan in
         * deep sleep), so being in range can't be checked.
         */
        NO_SCAN
    }

    /**
     * A network to ring near. An empty name or MAC address matches any.
     */
    public static final class Network {
        public final String ssid;
        public final String bssid;

        public Network(@Nullable String ssid, @Nullable String bssid) {
            this.ssid = ssid == null ? "" : ssid.trim();
            this.bssid = normalizeBssid(bssid);
        }

        public boolean isEmpty() {
            return ssid.isEmpty() && bssid.isEmpty();
        }

        boolean matches(@Nullable String otherSsid, @Nullable String otherBssid) {
            if (isEmpty()) {
                return false;
            }
            if (!ssid.isEmpty() && !sameName(ssid, cleanSsid(otherSsid))) {
                return false;
            }
            return bssid.isEmpty() || bssid.equals(normalizeBssid(otherBssid));
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Network n && n.ssid.equals(ssid) && n.bssid.equals(bssid);
        }

        @Override
        public int hashCode() {
            return ssid.hashCode() * 31 + bssid.hashCode();
        }

        @NonNull
        @Override
        public String toString() {
            if (bssid.isEmpty()) {
                return ssid;
            }
            return ssid.isEmpty() ? bssid : ssid + " · " + bssid;
        }
    }

    /**
     * A network seen nearby, for the list to choose from.
     */
    public static final class Seen {
        public final String ssid;
        public final String bssid;
        /** Signal strength in dBm. */
        public final int level;
        public final boolean connected;
        /** How long ago the last scan saw it, in seconds; -1 if unknown (only connected). */
        public final long ageSeconds;

        Seen(String ssid, String bssid, int level, boolean connected, long ageSeconds) {
            this.ssid = ssid;
            this.bssid = bssid;
            this.level = level;
            this.connected = connected;
            this.ageSeconds = ageSeconds;
        }
    }

    /**
     * Listens to Wi-Fi (and screen) broadcasts, which only the system sends. Android 13 and newer
     * want the receiver marked not exported; older versions have no such flag, and the extra
     * permission that ContextCompat puts there instead is not needed for system broadcasts.
     */
    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    static void registerSystemReceiver(Context context, BroadcastReceiver receiver,
            IntentFilter filter) {
        if (SdkUtils.isAtLeastAndroid13()) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            context.registerReceiver(receiver, filter);
        }
    }

    private CalendarWifi() {
    }

    // ---------------------------------------------------------------------------------------
    // Stored form

    public static List<Network> parse(@Nullable String json) {
        final List<Network> networks = new ArrayList<>();
        if (TextUtils.isEmpty(json)) {
            return networks;
        }
        try {
            final JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++) {
                final JSONObject o = array.optJSONObject(i);
                if (o == null) {
                    continue;
                }
                final Network network = new Network(o.optString("ssid"), o.optString("bssid"));
                if (!network.isEmpty() && !networks.contains(network)) {
                    networks.add(network);
                }
            }
        } catch (JSONException e) {
            LogUtils.e("CalendarWifi: unreadable networks " + json, e);
        }
        return networks;
    }

    public static String toJson(List<Network> networks) {
        if (networks.isEmpty()) {
            return "";
        }
        final JSONArray array = new JSONArray();
        try {
            for (Network network : networks) {
                if (!network.isEmpty()) {
                    array.put(new JSONObject().put("ssid", network.ssid).put("bssid", network.bssid));
                }
            }
        } catch (JSONException e) {
            LogUtils.e("CalendarWifi: could not store networks", e);
        }
        return array.length() == 0 ? "" : array.toString();
    }

    static String normalizeBssid(@Nullable String bssid) {
        return bssid == null ? "" : bssid.trim().toLowerCase(Locale.ROOT).replace('-', ':');
    }

    /**
     * @return {@code true} for a MAC address such as {@code aa:bb:cc:dd:ee:ff}, or an empty one.
     */
    public static boolean isValidBssid(@Nullable String bssid) {
        final String value = normalizeBssid(bssid);
        // The placeholder Android reports for a hidden MAC address would match every network.
        return value.isEmpty() || (value.matches("([0-9a-f]{2}:){5}[0-9a-f]{2}") && !value.equals(HIDDEN_BSSID));
    }

    /**
     * @return {@code true} if two network names are the same for a person: spaces at the ends,
     * repeated spaces, invisible characters and the Unicode form of umlauts don't count. Letter
     * case does, like for Android: "home" is another network than "Home".
     */
    static boolean sameName(@Nullable String a, @Nullable String b) {
        return a != null && b != null && comparableName(a).equals(comparableName(b));
    }

    private static String comparableName(String name) {
        return Normalizer.normalize(name, Normalizer.Form.NFC)
            .replaceAll("[\\p{Cf}\\p{Cc}]", "")
            .replaceAll("[\\s\\u00A0]+", " ")
            .trim();
    }

    @Nullable
    static String cleanSsid(@Nullable String ssid) {
        if (ssid != null && ssid.length() >= 2 && ssid.startsWith("\"") && ssid.endsWith("\"")) {
            ssid = ssid.substring(1, ssid.length() - 1);
        }
        return ssid == null || ssid.equals(WifiManager.UNKNOWN_SSID) ? null : ssid;
    }

    // ---------------------------------------------------------------------------------------
    // Permission

    /**
     * @return {@code true} if the app may read Wi-Fi names and MAC addresses while it is open.
     */
    public static boolean hasForegroundPermission(Context context) {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
            == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * @return {@code true} if the app may also read them in the background, when an alarm is
     * about to ring. Android 10 and newer need "Allow all the time" for this.
     */
    public static boolean hasBackgroundPermission(Context context) {
        if (!hasForegroundPermission(context)) {
            return false;
        }
        return !SdkUtils.isAtLeastAndroid10() || ContextCompat.checkSelfPermission(context,
            Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * @return {@code true} if the phone's Wi-Fi is turned on.
     */
    public static boolean isWifiEnabled(Context context) {
        final WifiManager wifi = context.getApplicationContext().getSystemService(WifiManager.class);
        return wifi != null && wifi.isWifiEnabled();
    }

    public static boolean isLocationEnabled(Context context) {
        final LocationManager lm = context.getSystemService(LocationManager.class);
        return lm != null && LocationManagerCompat.isLocationEnabled(lm);
    }

    // ---------------------------------------------------------------------------------------
    // Checking

    /**
     * @return whether the phone is near one of the networks right now.
     */
    // The location permission is checked by hasBackgroundPermission() above.
    @SuppressLint("MissingPermission")
    @SuppressWarnings("deprecation")
    public static Result check(Context context, List<Network> networks) {
        return check(context, networks, true);
    }

    /**
     * @param scan {@code true} to ask for a fresh scan for the next check. Screens that only show
     *             the status pass {@code false}, because Android limits how often apps may scan.
     */
    @SuppressLint("MissingPermission")
    @SuppressWarnings("deprecation")
    public static Result check(Context context, List<Network> networks, boolean scan) {
        if (networks.isEmpty()) {
            return Result.NEAR;
        }
        if (!hasBackgroundPermission(context)) {
            return Result.UNKNOWN;
        }
        final WifiManager wifi = context.getApplicationContext().getSystemService(WifiManager.class);
        if (wifi == null) {
            return Result.UNKNOWN;
        }
        boolean fresh = false;
        if (!wifi.isWifiEnabled()) {
            // Old scan results and "Wi-Fi scanning" could still make the phone look near; with
            // Wi-Fi off the alarm only rings if the profile asks for that.
            return Result.WIFI_OFF;
        }
        try {
            final WifiInfo info = wifi.getConnectionInfo();
            // Connected to another network says nothing: "Home" may be in range while connected
            // to "Home2". Only a recent scan tells.
            if (info != null) {
                for (Network network : networks) {
                    if (network.matches(info.getSSID(), info.getBSSID())) {
                        return Result.NEAR;
                    }
                }
            }
            final long nowMicros = SystemClock.elapsedRealtime() * 1000L;
            final long maxAgeMs = WifiSeenWindow.millis(context);
            final List<ScanResult> results = wifi.getScanResults();
            boolean near = false;
            if (results != null) {
                // Every fresh result is remembered first: Android only keeps the latest scan, and
                // one scan that misses a weak network must not make the phone "away".
                SeenMemory.remember(context, results, nowMicros, maxAgeMs);
                for (ScanResult result : results) {
                    if (nowMicros - result.timestamp > maxAgeMs * 1000L) {
                        continue;
                    }
                    fresh = true;
                    for (Network network : networks) {
                        if (network.matches(result.SSID, result.BSSID)) {
                            near = true;
                        }
                    }
                }
            }
            if (near || SeenMemory.seenRecently(context, networks, System.currentTimeMillis(), maxAgeMs)) {
                return Result.NEAR;
            }
            if (scan) {
                // Fresh results for the next check, for example after a snooze.
                requestScan(wifi);
            }
        } catch (Exception e) {
            LogUtils.e("CalendarWifi: could not check Wi-Fi", e);
            return Result.UNKNOWN;
        }
        if (!isLocationEnabled(context)) {
            return Result.UNKNOWN;
        }
        return fresh ? Result.NOT_NEAR : Result.NO_SCAN;
    }

    /** How long an alarm waits for a fresh scan when Android has none (deep sleep). */
    static final long SCAN_WAIT_MS = TimeUnit.SECONDS.toMillis(8);
    private static final long SCAN_POLL_MS = 500;

    /**
     * Like {@link #check(Context, List, boolean)}, but when Android has no recent scan (deep
     * sleep), asks for one and waits up to {@code waitMs} for its results before deciding. Waits
     * only off the main thread; the caller holds a wake lock.
     *
     * @return {@link Result#NO_SCAN} if there are still no fresh results after waiting.
     */
    public static Result checkAfterScan(Context context, List<Network> networks, long waitMs) {
        return checkAfterScan(context, networks, waitMs, false);
    }

    /**
     * @param waitWhenAway {@code true} to also wait for the scan when the older results say
     *                     "not near". The ring condition passes it: a weak network that the last
     *                     scan missed would otherwise keep the alarm quiet, and an alarm that stays
     *                     quiet loses nothing by waiting a few seconds.
     */
    public static Result checkAfterScan(Context context, List<Network> networks, long waitMs,
                                        boolean waitWhenAway) {
        final long before = newestScanMicros(context);
        Result result = check(context, networks, true);
        final boolean wait = result == Result.NO_SCAN || (waitWhenAway && result == Result.NOT_NEAR);
        if (!wait || Looper.myLooper() == Looper.getMainLooper()) {
            return result;
        }
        final long until = SystemClock.elapsedRealtime() + waitMs;
        while (SystemClock.elapsedRealtime() < until) {
            SystemClock.sleep(SCAN_POLL_MS);
            result = check(context, networks, false);
            if (result == Result.NEAR || result == Result.UNKNOWN || result == Result.WIFI_OFF) {
                break;
            }
            // Not near: decided only once a scan newer than the old results has come in.
            if (result == Result.NOT_NEAR && newestScanMicros(context) > before) {
                break;
            }
        }
        LogUtils.i("CalendarWifi: waited for a Wi-Fi scan, result %s", result);
        return result;
    }

    /**
     * Asks Android for a new scan. A refused request (too many scans, or a missing permission)
     * must not hide what the results already show.
     *
     * @return {@code true} if Android started the scan
     */
    @SuppressWarnings("deprecation")
    static boolean requestScan(WifiManager wifi) {
        try {
            return wifi.startScan();
        } catch (RuntimeException e) {
            LogUtils.e("CalendarWifi: could not start a Wi-Fi scan", e);
            return false;
        }
    }

    /** @return the time of the newest scan result, in elapsed-realtime microseconds, or 0. */
    @SuppressLint("MissingPermission")
    private static long newestScanMicros(Context context) {
        long newest = 0;
        try {
            final WifiManager wifi = context.getApplicationContext().getSystemService(WifiManager.class);
            final List<ScanResult> results = wifi == null ? null : wifi.getScanResults();
            if (results != null) {
                for (ScanResult result : results) {
                    newest = Math.max(newest, result.timestamp);
                }
            }
        } catch (Exception e) {
            LogUtils.e("CalendarWifi: could not read scan results", e);
        }
        return newest;
    }

    /**
     * Networks seen in range in the last {@link WifiSeenWindow} minutes, across scans. Android only
     * hands out the latest scan, and a network with a weak signal is not in every scan: without
     * this memory one missed scan made the phone "away" from it. Device state, not a setting, so
     * not in the backup.
     */
    static final class SeenMemory {
        private static final String PREFS = "calendar_wifi_seen";
        /** Don't write again for a network seen less than this ago. */
        private static final long WRITE_STEP_MS = TimeUnit.MINUTES.toMillis(1);

        private SeenMemory() {
        }

        private static SharedPreferences prefs(Context context) {
            return DeskClockApplication.getDeviceSharedPreferences(context, PREFS);
        }

        private static String key(@Nullable String ssid, @Nullable String bssid) {
            final String name = cleanSsid(ssid);
            return (name == null ? "" : name) + "\n" + normalizeBssid(bssid);
        }

        // ScanResult.SSID: the network name on every Android version the app runs on.
        @SuppressWarnings("deprecation")
        static void remember(Context context, List<ScanResult> results, long nowMicros, long maxAgeMs) {
            try {
                final long now = System.currentTimeMillis();
                final SharedPreferences prefs = prefs(context);
                final Map<String, ?> all = prefs.getAll();
                SharedPreferences.Editor editor = null;
                for (ScanResult result : results) {
                    final long age = (nowMicros - result.timestamp) / 1000L;
                    if (age < 0 || age > maxAgeMs) {
                        continue;
                    }
                    final String bssid = normalizeBssid(result.BSSID);
                    if (bssid.equals(HIDDEN_BSSID) || (bssid.isEmpty() && cleanSsid(result.SSID) == null)) {
                        continue;
                    }
                    final long seenAt = now - age;
                    final String key = key(result.SSID, result.BSSID);
                    final Object old = all.get(key);
                    if (old instanceof Long t && t > seenAt - WRITE_STEP_MS) {
                        continue;
                    }
                    if (editor == null) {
                        editor = prefs.edit();
                    }
                    editor.putLong(key, seenAt);
                }
                if (editor != null) {
                    // Forget what is too old to count, even with the longest window.
                    final long keepMs = TimeUnit.MINUTES.toMillis(WifiSeenWindow.MAX_MINUTES);
                    for (Map.Entry<String, ?> entry : all.entrySet()) {
                        if (!(entry.getValue() instanceof Long t) || now - t > keepMs || t > now) {
                            editor.remove(entry.getKey());
                        }
                    }
                    editor.apply();
                }
            } catch (Exception e) {
                LogUtils.e("CalendarWifi: could not remember the networks in range", e);
            }
        }

        static boolean seenRecently(Context context, List<Network> networks, long now, long maxAgeMs) {
            try {
                for (Map.Entry<String, ?> entry : prefs(context).getAll().entrySet()) {
                    if (!(entry.getValue() instanceof Long t) || now - t > maxAgeMs || t > now) {
                        continue;
                    }
                    final String key = entry.getKey();
                    final int split = key.lastIndexOf('\n');
                    if (split < 0) {
                        continue;
                    }
                    final String ssid = key.substring(0, split);
                    final String bssid = key.substring(split + 1);
                    for (Network network : networks) {
                        if (network.matches(ssid, bssid)) {
                            return true;
                        }
                    }
                }
            } catch (Exception e) {
                LogUtils.e("CalendarWifi: could not read the networks in range", e);
            }
            return false;
        }
    }

    /**
     * @return the networks the phone is connected to or sees in range, strongest first, to choose
     * from. Empty without location permission.
     */
    // The location permission is checked by hasForegroundPermission() above.
    @SuppressLint("MissingPermission")
    @SuppressWarnings("deprecation")
    public static List<Seen> getNearbyNetworks(Context context) {
        final Map<String, Seen> byBssid = new LinkedHashMap<>();
        if (!hasForegroundPermission(context)) {
            return new ArrayList<>();
        }
        final WifiManager wifi = context.getApplicationContext().getSystemService(WifiManager.class);
        if (wifi == null) {
            return new ArrayList<>();
        }
        try {
            final WifiInfo info = wifi.getConnectionInfo();
            final String connectedSsid = info == null ? null : cleanSsid(info.getSSID());
            final String connectedBssid = info == null ? "" : normalizeBssid(info.getBSSID());
            if (connectedSsid != null && !connectedBssid.isEmpty() && !connectedBssid.equals(HIDDEN_BSSID)) {
                byBssid.put(connectedBssid, new Seen(connectedSsid, connectedBssid, info.getRssi(), true, -1));
            }
            final List<ScanResult> results = wifi.getScanResults();
            final long nowMicros = SystemClock.elapsedRealtime() * 1000L;
            if (results != null) {
                for (ScanResult result : results) {
                    final String bssid = normalizeBssid(result.BSSID);
                    if (bssid.isEmpty() || bssid.equals(HIDDEN_BSSID)) {
                        continue;
                    }
                    final long ageSeconds = (nowMicros - result.timestamp) / 1_000_000L;
                    final Seen connected = byBssid.get(bssid);
                    if (connected != null) {
                        // The connected network keeps its live signal and gets the scan's age.
                        byBssid.put(bssid, new Seen(connected.ssid, bssid, connected.level, true, ageSeconds));
                        continue;
                    }
                    final String ssid = result.SSID == null ? "" : result.SSID;
                    byBssid.put(bssid, new Seen(ssid, bssid, result.level, bssid.equals(connectedBssid), ageSeconds));
                }
            }
            requestScan(wifi);
        } catch (Exception e) {
            LogUtils.e("CalendarWifi: could not list Wi-Fi networks", e);
        }
        final List<Seen> seen = new ArrayList<>(byBssid.values());
        Collections.sort(seen, (a, b) -> {
            if (a.connected != b.connected) {
                return a.connected ? -1 : 1;
            }
            return Integer.compare(b.level, a.level);
        });
        return seen;
    }
}
