// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.core.widget.TextViewCompat;

import com.best.deskclock.R;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.SdkUtils;
import com.google.android.material.color.MaterialColors;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Keeps a calendar alarm quiet when its profile only rings near certain Wi-Fi networks and the
 * phone is not near any of them. Checked each time the alarm is about to ring, also after a snooze.
 */
public final class CalendarWifiGate {

    // Same channel as the other calendar alarm notices.
    private static final String CHANNEL_ID = "calendar_alert_status";

    private CalendarWifiGate() {
    }

    /** What the Wi-Fi check means for a profile's alarms right now. */
    public enum Status {
        /** The profile has no Wi-Fi check. */
        NO_CHECK,
        /** Near one of the networks: the alarms ring. */
        NEAR,
        /** Not near any of the networks: the alarms are skipped. */
        AWAY,
        /** Wi-Fi can't be checked: the alarms are skipped. */
        UNKNOWN,
        /** The phone's Wi-Fi is off and the profile rings anyway. */
        WIFI_OFF_RINGS,
        /** The phone's Wi-Fi is off: the alarms are skipped. */
        WIFI_OFF_SKIPS
    }

    /**
     * @param scan see {@link CalendarWifi#check(Context, List, boolean)}.
     * @return what the Wi-Fi check means for the profile's alarms right now.
     */
    public static Status status(Context context, CalendarProfile profile, boolean scan) {
        if (profile == null || !profile.wifiCheck) {
            return Status.NO_CHECK;
        }
        final List<CalendarWifi.Network> networks = CalendarWifi.parse(profile.wifiNetworks);
        if (networks.isEmpty()) {
            return Status.NO_CHECK;
        }
        if (!CalendarWifi.isWifiEnabled(context)) {
            return profile.wifiOffRings ? Status.WIFI_OFF_RINGS : Status.WIFI_OFF_SKIPS;
        }
        return switch (CalendarWifi.check(context, networks, scan)) {
            case NEAR -> Status.NEAR;
            // Shown like away; an alarm about to ring waits for a scan first (shouldSkip).
            case NOT_NEAR, NO_SCAN -> Status.AWAY;
            case UNKNOWN -> Status.UNKNOWN;
            case WIFI_OFF -> profile.wifiOffRings ? Status.WIFI_OFF_RINGS : Status.WIFI_OFF_SKIPS;
        };
    }

    /**
     * @return the text shown on a profile for the status, or {@code null} without a Wi-Fi check.
     */
    public static String describe(Context context, Status status) {
        return switch (status) {
            case NO_CHECK -> null;
            case NEAR -> context.getString(R.string.calendar_alarm_wifi_status_near);
            case AWAY -> context.getString(R.string.calendar_alarm_wifi_status_away);
            case UNKNOWN -> context.getString(R.string.calendar_alarm_wifi_status_unknown);
            case WIFI_OFF_RINGS -> context.getString(R.string.calendar_alarm_wifi_status_off_rings);
            case WIFI_OFF_SKIPS -> context.getString(R.string.calendar_alarm_wifi_status_off_skips);
        };
    }

    /**
     * Shows the status on a line with a Wi-Fi icon: red when the alarms are skipped, a yellow
     * icon when they ring only because Wi-Fi is off and "ring anyway" is on.
     */
    public static void showStatus(TextView view, Status status, String text) {
        view.setVisibility(text == null ? View.GONE : View.VISIBLE);
        view.setText(text);
        final int normal = MaterialColors.getColor(view,
            com.google.android.material.R.attr.colorOnSurfaceVariant);
        final int textColor;
        final int iconColor;
        if (isSkipping(status)) {
            textColor = iconColor = MaterialColors.getColor(view,
                androidx.appcompat.R.attr.colorError);
        } else if (status == Status.WIFI_OFF_RINGS) {
            textColor = normal;
            iconColor = ContextCompat.getColor(view.getContext(), R.color.calendar_alarm_wifi_warning);
        } else {
            textColor = iconColor = normal;
        }
        view.setTextColor(textColor);
        TextViewCompat.setCompoundDrawableTintList(view,
            ColorStateList.valueOf(iconColor));
    }

    /**
     * @return {@code true} if alarms with this status are skipped.
     */
    public static boolean isSkipping(Status status) {
        return status == Status.AWAY || status == Status.UNKNOWN || status == Status.WIFI_OFF_SKIPS;
    }

    /**
     * Tells, without a new Wi-Fi scan, which alarms will stay quiet because of their profile's
     * Wi-Fi condition, as things are now. Remembers the Wi-Fi state of each profile, so one
     * check over many alarms reads it once per profile.
     */
    public static final class QuietCheck {
        private final Context mContext;
        private final Map<Long, CalendarProfile> mProfiles = new HashMap<>();
        /** All profiles in their order, read once per check. */
        private List<CalendarProfile> mProfileList = new ArrayList<>();
        private final Map<Long, Boolean> mSkipping = new HashMap<>();
        private Boolean mAnyCheck;

        public QuietCheck(Context context) {
            mContext = context;
        }

        /**
         * @return {@code true} if the alarm will stay quiet: its own profile's Wi-Fi condition
         * is not met, and no other matching profile below it rings instead.
         */
        public boolean staysQuiet(AlarmInstance instance) {
            // A snoozed alarm rings again wherever the phone is (CalendarAlarmHooks).
            if (instance.mAlarmId == null || instance.mAlarmState == AlarmInstance.SNOOZE_STATE) {
                return false;
            }
            try {
                if (mAnyCheck == null) {
                    mAnyCheck = false;
                    mProfileList = CalendarProfile.getProfiles(mContext.getContentResolver());
                    for (CalendarProfile profile : mProfileList) {
                        mProfiles.put(profile.id, profile);
                        mAnyCheck |= profile.wifiCheck;
                    }
                }
                if (!mAnyCheck) {
                    // No profile has a Wi-Fi condition: nothing to read.
                    return false;
                }
                final CalendarAlarmEvent event = CalendarAlarmEvent
                    .getEventForAlarm(mContext.getContentResolver(), instance.mAlarmId);
                if (event == null || event.isTest()) {
                    return false;
                }
                // Already handed over to another profile, which then decides.
                CalendarProfile profile = CalendarAlarmFallback.profileFor(mContext, instance.mAlarmId, event);
                if (profile == null) {
                    profile = mProfiles.get(event.profileId);
                }
                if (profile == null || !isSkippingNow(profile)) {
                    return false;
                }
                // On the main thread (Clock tab) only the titles are compared, so the calendar is
                // not read there; the widget and the alarm itself check the whole occurrence.
                final boolean mainThread = Looper.myLooper() == Looper.getMainLooper();
                return CalendarAlarmFallback.find(mContext, event, !mainThread, mProfileList) == null;
            } catch (RuntimeException e) {
                LogUtils.e("CalendarWifiGate: could not check alarm " + instance.mAlarmId, e);
                return false;
            }
        }

        private boolean isSkippingNow(CalendarProfile profile) {
            Boolean skipping = mSkipping.get(profile.id);
            if (skipping == null) {
                skipping = isSkipping(status(mContext, profile, false));
                mSkipping.put(profile.id, skipping);
            }
            return skipping;
        }
    }

    /**
     * @return the reason the alarm must stay quiet, or {@code null} if it may ring.
     * {@link CalendarWifi.Result#NO_SCAN} means it rings although the Wi-Fi couldn't be checked.
     */
    public static CalendarWifi.Result shouldSkip(Context context, AlarmInstance instance) {
        if (instance.mAlarmId == null) {
            return null;
        }
        final CalendarProfile profile;
        try {
            final CalendarAlarmEvent event = CalendarAlarmEvent
                .getEventForAlarm(context.getContentResolver(), instance.mAlarmId);
            if (event == null || event.isTest()) {
                // Not a calendar alarm, or a test of the profile, which always rings.
                return null;
            }
            profile = CalendarProfile.getProfile(context.getContentResolver(), event.profileId);
        } catch (Exception e) {
            LogUtils.e("CalendarWifiGate: could not read the profile of alarm " + instance.mAlarmId, e);
            return null;
        }
        // No scan request yet: when the networks are not found, checkAfterScan asks for one. In
        // the background Android allows about one scan per 30 minutes, so none is wasted.
        Status status = status(context, profile, false);
        if (status == Status.AWAY) {
            // In deep sleep Android has no recent scan: ask for one and wait a few seconds. If it
            // still can't be checked, the alarm rings (and the log says so).
            final CalendarWifi.Result result = CalendarWifi.checkAfterScan(context,
                CalendarWifi.parse(profile.wifiNetworks), CalendarWifi.SCAN_WAIT_MS, true);
            if (result == CalendarWifi.Result.NEAR) {
                status = Status.NEAR;
            } else if (result == CalendarWifi.Result.NO_SCAN) {
                LogUtils.i("CalendarWifiGate: alarm %d, no Wi-Fi scan possible, rings", instance.mAlarmId);
                return CalendarWifi.Result.NO_SCAN;
            }
        }
        if (status != Status.NO_CHECK) {
            LogUtils.i("CalendarWifiGate: alarm %d, Wi-Fi check %s", instance.mAlarmId, status);
        }
        return switch (status) {
            case AWAY -> CalendarWifi.Result.NOT_NEAR;
            case UNKNOWN -> CalendarWifi.Result.UNKNOWN;
            case WIFI_OFF_SKIPS -> CalendarWifi.Result.WIFI_OFF;
            default -> null;
        };
    }

    /**
     * Tells the user that an alarm was skipped and why.
     */
    public static void notifySkipped(Context context, AlarmInstance instance, CalendarWifi.Result reason) {
        // Away by older scan results only, because Android refused a fresh scan before the alarm.
        final boolean noScan = reason != CalendarWifi.Result.UNKNOWN && reason != CalendarWifi.Result.WIFI_OFF
            && CalendarWifiPrescan.scanWasRefused(context, System.currentTimeMillis());
        CalendarAlarmLog.record(context, instance, CalendarAlarmLog.SKIPPED, 0, switch (reason) {
            case UNKNOWN -> CalendarAlarmLog.SKIP_WIFI_UNKNOWN;
            case WIFI_OFF -> CalendarAlarmLog.SKIP_WIFI_OFF;
            default -> noScan ? CalendarAlarmLog.SKIP_WIFI_NO_SCAN : CalendarAlarmLog.SKIP_WIFI_AWAY;
        });
        try {
            if (SdkUtils.isAtLeastAndroid13() && ContextCompat.checkSelfPermission(context,
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                return;
            }
            final NotificationManager nm = context.getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel(CHANNEL_ID,
                context.getString(R.string.calendar_alarm_status_channel), NotificationManager.IMPORTANCE_DEFAULT));
            final String text = context.getString(switch (reason) {
                case UNKNOWN -> R.string.calendar_alarm_wifi_skipped_unknown;
                case WIFI_OFF -> R.string.calendar_alarm_wifi_skipped_off;
                default -> noScan ? R.string.calendar_alarm_wifi_skipped_no_scan
                    : R.string.calendar_alarm_wifi_skipped_away;
            });
            final String label = instance.mLabel == null || instance.mLabel.isEmpty()
                ? context.getString(R.string.calendar_alarm_hidden_title) : instance.mLabel;
            final Intent open = context.getPackageManager().getLaunchIntentForPackage(context.getPackageName());
            final int id = (int) (0x0CA20000L + (instance.mId & 0xFFFF));
            final PendingIntent contentIntent = open == null ? null
                : PendingIntent.getActivity(context, id, open, PendingIntent.FLAG_IMMUTABLE);
            final NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_tab_calendar_alarm)
                .setContentTitle(context.getString(R.string.calendar_alarm_wifi_skipped_title, label))
                .setContentText(text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setContentIntent(contentIntent);
            NotificationManagerCompat.from(context).notify(id, builder.build());
        } catch (Exception e) {
            LogUtils.e("CalendarWifiGate: could not show the skipped notification", e);
        }
    }
}
