// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.content.Context;

import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.best.deskclock.R;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.RingtoneUtils;

import java.util.List;

/**
 * How a calendar alarm rings, decided when it starts: with sound, vibration and flashlight as the
 * alarm was planned, or quieter because
 * <ul>
 *   <li>its profile is silenced with the bell on the profile card (#36): no sound, but it
 *   always vibrates, also when the profile has vibration off (Denis 2026-12-05);</li>
 *   <li>the phone is near a Wi-Fi network chosen for "Vibrate only" or "Flash only" (#35): no
 *   sound, only vibration, only the flashlight, or both when both match.</li>
 * </ul>
 * If the Wi-Fi can't be checked, the alarm rings as planned and the alarm log says so.
 */
public final class CalendarRingMode {

    /** Why the alarm rings differently, for the alarm log. */
    public static final String REASON_SILENCED = "silenced";
    public static final String REASON_VIBRATE = "vibrate";
    public static final String REASON_FLASH = "flash";
    public static final String REASON_VIBRATE_FLASH = "vibrate_flash";
    public static final String REASON_UNCHECKED = "unchecked";

    public final boolean sound;
    public final boolean vibrate;
    public final boolean flash;
    /** One of the REASON_ values, or {@code null} when the alarm rings as planned. */
    @Nullable
    public final String reason;
    /**
     * {@code true} if Android had no recent Wi-Fi scan to tell whether a quiet network is near:
     * the caller should start the alarm only after {@link #decideAfterScan}.
     */
    public final boolean needsScan;

    @VisibleForTesting
    CalendarRingMode(boolean sound, boolean vibrate, boolean flash, @Nullable String reason) {
        this(sound, vibrate, flash, reason, false);
    }

    private CalendarRingMode(boolean sound, boolean vibrate, boolean flash, @Nullable String reason,
                             boolean needsScan) {
        this.sound = sound;
        this.vibrate = vibrate;
        this.flash = flash;
        this.reason = reason;
        this.needsScan = needsScan;
    }

    /** The alarm as it was planned. */
    public static CalendarRingMode planned(AlarmInstance instance) {
        return new CalendarRingMode(!RingtoneUtils.RINGTONE_SILENT.equals(instance.mRingtone),
            instance.mVibrate, instance.mFlash, null);
    }

    /** Decides how the alarm rings now. Never throws: on a problem it rings as planned. */
    public static CalendarRingMode decide(Context context, AlarmInstance instance) {
        return decide(context, instance, false);
    }

    /**
     * Like {@link #decide(Context, AlarmInstance)}, but if Android has no recent scan, asks for
     * one and waits up to {@link CalendarWifi#SCAN_WAIT_MS} for it. Call off the main thread.
     */
    public static CalendarRingMode decideAfterScan(Context context, AlarmInstance instance) {
        return decide(context, instance, true);
    }

    private static CalendarRingMode decide(Context context, AlarmInstance instance, boolean waitForScan) {
        final CalendarRingMode planned = planned(instance);
        try {
            final com.best.deskclock.provider.CalendarAlarmEvent event = instance.mAlarmId == null ? null
                : com.best.deskclock.provider.CalendarAlarmEvent.getEventForAlarm(
                    context.getContentResolver(), instance.mAlarmId);
            if (event == null || event.isTest()) {
                // Not a calendar alarm, or "Test profile": that one plays the profile's sound.
                return planned;
            }
            final CalendarProfile profile =
                CalendarVibration.getProfileForAlarm(context.getContentResolver(), instance.mAlarmId);
            if (profile == null) {
                return planned;
            }
            // One wait for a scan covers both lists: the second one reads the same results.
            final boolean[] waited = new boolean[1];
            return decide(planned, profile, System.currentTimeMillis(), networks -> {
                if (waitForScan && !waited[0]) {
                    waited[0] = true;
                    return CalendarWifi.checkAfterScan(context, networks, CalendarWifi.SCAN_WAIT_MS);
                }
                return CalendarWifi.check(context, networks, !waited[0]);
            });
        } catch (Exception e) {
            LogUtils.e("CalendarRingMode: rings as planned", e);
            return planned;
        }
    }

    /** Checks whether the phone is near one of the networks. */
    interface WifiCheck {
        CalendarWifi.Result check(List<CalendarWifi.Network> networks);
    }

    @VisibleForTesting
    static CalendarRingMode decide(CalendarRingMode planned, CalendarProfile profile, long now, WifiCheck wifi) {
        final boolean[] noScan = new boolean[1];
        final WifiCheck checked = networks -> {
            final CalendarWifi.Result result = wifi.check(networks);
            noScan[0] |= result == CalendarWifi.Result.NO_SCAN;
            return result;
        };
        // A profile that has no sound anyway (vibrate only, flash only) stays as it is, also
        // while silenced: silencing takes the sound away, it adds nothing.
        if (!planned.sound) {
            return planned;
        }
        if (profile.isSilent(now)) {
            // Silent, not unnoticed: it vibrates even if the profile doesn't (Denis 2026-12-05).
            // Near a "Flash only" network it flashes too: the bell and #35 add up, both quiet.
            final Boolean flashNear = planned.flash ? Boolean.FALSE
                : near(profile.flashWifi, profile.flashWifiNetworks, checked);
            // The vibration is certain, so it never waits for a scan: without one, no flash.
            return new CalendarRingMode(false, true, planned.flash || Boolean.TRUE.equals(flashNear),
                REASON_SILENCED, false);
        }
        final Boolean vibrateNear = near(profile.vibrateWifi, profile.vibrateWifiNetworks, checked);
        final Boolean flashNear = near(profile.flashWifi, profile.flashWifiNetworks, checked);
        final boolean vibrate = Boolean.TRUE.equals(vibrateNear);
        final boolean flash = Boolean.TRUE.equals(flashNear);
        if (vibrate && flash) {
            return new CalendarRingMode(false, true, true, REASON_VIBRATE_FLASH);
        }
        if (vibrate) {
            return new CalendarRingMode(false, true, planned.flash, REASON_VIBRATE);
        }
        if (flash) {
            return new CalendarRingMode(false, false, true, REASON_FLASH);
        }
        if (vibrateNear == null || flashNear == null) {
            // Not checked: rings as planned, and the alarm log says why it wasn't quieter.
            return new CalendarRingMode(planned.sound, planned.vibrate, planned.flash, REASON_UNCHECKED, noScan[0]);
        }
        return planned;
    }

    /** What the profile card shows about #35: which alarms go quiet near which Wi-Fi. */
    public static final class CardLine {
        public final String text;
        /** true: vibration icon; false: flash icon */
        public final boolean vibrates;

        CardLine(String text, boolean vibrates) {
            this.text = text;
            this.vibrates = vibrates;
        }
    }

    /**
     * @return the line for the profile card, or null if the profile has no Wi-Fi sound option or
     * has no sound anyway. Also shown while silenced: near a "Flash only" network it flashes then.
     */
    @Nullable
    public static CardLine describe(Context context, CalendarProfile profile, long now) {
        if (profile.hasNoSound()) {
            return null;
        }
        final List<CalendarWifi.Network> vibrate =
            profile.vibrateWifi ? CalendarWifi.parse(profile.vibrateWifiNetworks) : List.of();
        final List<CalendarWifi.Network> flash =
            profile.flashWifi ? CalendarWifi.parse(profile.flashWifiNetworks) : List.of();
        if (vibrate.isEmpty() && flash.isEmpty()) {
            return null;
        }
        if (flash.isEmpty()) {
            return new CardLine(context.getString(R.string.calendar_quiet_vibrate, names(vibrate)), true);
        }
        if (vibrate.isEmpty()) {
            return new CardLine(context.getString(R.string.calendar_quiet_flash, names(flash)), false);
        }
        if (new java.util.HashSet<>(vibrate).equals(new java.util.HashSet<>(flash))) {
            return new CardLine(context.getString(R.string.calendar_quiet_both, names(vibrate)), true);
        }
        return new CardLine(context.getString(R.string.calendar_quiet_split, names(vibrate), names(flash)), true);
    }

    private static String names(List<CalendarWifi.Network> networks) {
        final StringBuilder text = new StringBuilder();
        for (CalendarWifi.Network network : networks) {
            if (text.length() > 0) {
                text.append(", ");
            }
            text.append(network.ssid.isEmpty() ? network.bssid : network.ssid);
        }
        return text.toString();
    }

    /** @return true near one of the networks, false not near (or the option is off), null if unknown */
    @Nullable
    private static Boolean near(boolean on, String json, WifiCheck wifi) {
        if (!on) {
            return false;
        }
        final List<CalendarWifi.Network> networks = CalendarWifi.parse(json);
        if (networks.isEmpty()) {
            return false;
        }
        return switch (wifi.check(networks)) {
            case NEAR -> true;
            case NOT_NEAR, WIFI_OFF -> false;
            default -> null;
        };
    }
}
