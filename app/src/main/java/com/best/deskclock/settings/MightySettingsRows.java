// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.settings;

import android.content.Context;
import android.text.format.DateFormat;

import androidx.preference.Preference;

import com.best.deskclock.R;
import com.best.deskclock.mighty.mute.GlobalMuteController;
import com.best.deskclock.mighty.stats.DeviceStats;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.Date;

/**
 * The global mute row (Settings > Alarms) and the device statistics row (Settings > Alarm log).
 * Both were in "More settings" before v0.9.27-beta.
 */
public final class MightySettingsRows {

    private MightySettingsRows() {
    }

    /** "Active until 10:30" or "Off". */
    public static void updateGlobalMuteSummary(Context context, Preference pref) {
        if (pref == null) {
            return;
        }
        if (GlobalMuteController.isActive(context)) {
            final CharSequence time = DateFormat.getTimeFormat(context).format(new Date(GlobalMuteController.getEndTime(context)));
            pref.setSummary(context.getString(R.string.mighty_global_mute_active_summary, time));
        } else {
            pref.setSummary(context.getString(R.string.mighty_global_mute_inactive_summary));
        }
    }

    public static void showGlobalMuteDialog(Context context, Preference pref) {
        final CharSequence[] options = {
            context.getString(R.string.mighty_mute_1h_silent),
            context.getString(R.string.mighty_mute_1h_vibrate),
            context.getString(R.string.mighty_mute_2h_silent),
            context.getString(R.string.mighty_mute_2h_vibrate),
            context.getString(R.string.mighty_mute_until_tomorrow_silent),
            context.getString(R.string.mighty_mute_until_tomorrow_vibrate),
            context.getString(R.string.mighty_mute_disable),
        };

        new MaterialAlertDialogBuilder(context)
            .setTitle(R.string.mighty_global_mute_title)
            .setItems(options, (dialog, which) -> {
                switch (which) {
                    case 0 -> GlobalMuteController.muteForOneHour(context, GlobalMuteController.Mode.SILENT);
                    case 1 -> GlobalMuteController.muteForOneHour(context, GlobalMuteController.Mode.VIBRATE);
                    case 2 -> GlobalMuteController.muteForTwoHours(context, GlobalMuteController.Mode.SILENT);
                    case 3 -> GlobalMuteController.muteForTwoHours(context, GlobalMuteController.Mode.VIBRATE);
                    case 4 -> GlobalMuteController.muteUntilTomorrowMorning(context, GlobalMuteController.Mode.SILENT);
                    case 5 -> GlobalMuteController.muteUntilTomorrowMorning(context, GlobalMuteController.Mode.VIBRATE);
                    case 6 -> GlobalMuteController.disable(context);
                    default -> {
                        // No-op.
                    }
                }
                updateGlobalMuteSummary(context, pref);
            })
            .show();
    }

    /** "Rung 12 times, snoozed 3 times". */
    public static void updateDeviceStatsSummary(Context context, Preference pref) {
        if (pref == null) {
            return;
        }
        pref.setSummary(context.getString(R.string.mighty_device_stats_summary,
            DeviceStats.getTotalRingCount(context), DeviceStats.getTotalSnoozeCount(context)));
    }

    public static void showDeviceStatsDialog(Context context, Preference pref) {
        final String message = context.getString(R.string.mighty_device_stats_dialog_message,
            DeviceStats.getTotalRingCount(context), DeviceStats.getTotalSnoozeCount(context));

        new MaterialAlertDialogBuilder(context)
            .setTitle(R.string.mighty_device_stats_title)
            .setMessage(message)
            .setPositiveButton(android.R.string.ok, null)
            .setNegativeButton(R.string.mighty_reset_stats, (dialog, which) -> {
                DeviceStats.reset(context);
                updateDeviceStatsSummary(context, pref);
            })
            .show();
    }
}
