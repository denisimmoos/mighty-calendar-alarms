// SPDX-License-Identifier: GPL-3.0-only
package com.best.deskclock;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.view.View;

import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.PermissionUtils;

/**
 * The orange banner above every tab while notifications are off (#102): alarms and timers still
 * ring, but nothing stops them from the lock screen. The user can't hide it; it goes away by
 * itself once notifications are allowed.
 */
final class NotificationsOffBanner {

    private final Activity mActivity;
    private final View mBanner;

    NotificationsOffBanner(Activity activity) {
        mActivity = activity;
        mBanner = activity.findViewById(R.id.notifications_off_banner);
        mBanner.findViewById(R.id.notifications_off_button).setOnClickListener(v -> openSettings());
    }

    /** Shows or hides the banner for the current permission; called whenever the app is shown. */
    void refresh() {
        mBanner.setVisibility(PermissionUtils.areNotificationsEnabled(mActivity) ? View.GONE : View.VISIBLE);
    }

    private void openSettings() {
        // The app's own notification screen: it works on Android 8+ and also after the user
        // denied the permission twice, when Android no longer asks.
        final Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, mActivity.getPackageName());
        try {
            mActivity.startActivity(intent);
        } catch (ActivityNotFoundException e) {
            LogUtils.e("No notification settings screen", e);
            mActivity.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", mActivity.getPackageName(), null)));
        }
    }
}
