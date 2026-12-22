// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.settings;

import android.content.Context;

import androidx.preference.Preference;

import com.best.deskclock.R;
import com.best.deskclock.mighty.stats.DeviceStats;
import com.best.deskclock.widgets.TodayAppWidgetProvider;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;


/**
 * The device statistics row (Settings > Alarm log).
 * Both were in "More settings" before v0.9.27-beta.
 */
public final class MightySettingsRows {

    private MightySettingsRows() {
    }

    /** "Rung 12 times, snoozed 3 times". */
    public static void updateDeviceStatsSummary(Context context, Preference pref) {
        if (pref == null) {
            return;
        }
        final int rung = DeviceStats.getTotalRingCount(context);
        final int snoozed = DeviceStats.getTotalSnoozeCount(context);
        pref.setSummary(context.getString(R.string.mighty_device_stats_summary,
            context.getResources().getQuantityString(R.plurals.mighty_device_stats_rung, rung, rung),
            context.getResources().getQuantityString(R.plurals.mighty_device_stats_snoozed, snoozed, snoozed)));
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
                // Today's widget can show the statistics.
                TodayAppWidgetProvider.refresh(context);
                updateDeviceStatsSummary(context, pref);
            })
            .show();
    }
}
