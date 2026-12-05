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

    @VisibleForTesting
    CalendarRingMode(boolean sound, boolean vibrate, boolean flash, @Nullable String reason) {
        this.sound = sound;
        this.vibrate = vibrate;
        this.flash = flash;
        this.reason = reason;
    }

    /** The alarm as it was planned. */
    public static CalendarRingMode planned(AlarmInstance instance) {
        return new CalendarRingMode(!RingtoneUtils.RINGTONE_SILENT.equals(instance.mRingtone),
            instance.mVibrate, instance.mFlash, null);
    }

    /** Decides how the alarm rings now. Never throws: on a problem it rings as planned. */
    public static CalendarRingMode decide(Context context, AlarmInstance instance) {
        final CalendarRingMode planned = planned(instance);
        try {
            final CalendarProfile profile =
                CalendarVibration.getProfileForAlarm(context.getContentResolver(), instance.mAlarmId);
            if (profile == null) {
                return planned;
            }
            return decide(planned, profile, System.currentTimeMillis(),
                networks -> CalendarWifi.check(context, networks, false));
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
        if (profile.isSilent(now)) {
            // Silent, not unnoticed: it vibrates even if the profile doesn't (Denis 2026-12-05).
            return new CalendarRingMode(false, true, planned.flash, REASON_SILENCED);
        }
        // A profile that has no sound anyway (vibrate only, flash only) stays as it is.
        if (!planned.sound) {
            return planned;
        }
        final Boolean vibrateNear = near(profile.vibrateWifi, profile.vibrateWifiNetworks, wifi);
        final Boolean flashNear = near(profile.flashWifi, profile.flashWifiNetworks, wifi);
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
            return new CalendarRingMode(planned.sound, planned.vibrate, planned.flash, REASON_UNCHECKED);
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
     * @return the line for the profile card, or null if the profile has no Wi-Fi sound option,
     * has no sound anyway, or is silenced (the bell line says it then).
     */
    @Nullable
    public static CardLine describe(Context context, CalendarProfile profile, long now) {
        if (profile.isSilent(now) || profile.hasNoSound()) {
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
