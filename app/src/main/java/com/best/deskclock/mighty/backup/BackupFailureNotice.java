// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.backup;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import com.best.deskclock.R;
import com.best.deskclock.settings.SettingsActivity;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.SdkUtils;

/**
 * A quiet notice when automatic backups keep failing (issue #56), for example because the
 * backup folder was deleted or the app lost access to it. A tap opens Settings > Backup.
 */
public final class BackupFailureNotice {

    static final String CHANNEL_ID = "backup_status";
    static final int NOTIFICATION_ID = 0x4241;

    private BackupFailureNotice() {
    }

    /** Shows or removes the notice after an automatic backup. */
    public static void update(Context context, boolean ok) {
        if (ok) {
            NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID);
            return;
        }
        if (JsonBackupManager.getFailures(context) < JsonBackupManager.NOTIFY_AFTER_FAILURES) {
            return;
        }
        try {
            if (SdkUtils.isAtLeastAndroid13() && ContextCompat.checkSelfPermission(context,
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                return;
            }
            context.getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(
                CHANNEL_ID, context.getString(R.string.mighty_backup_failed_channel), NotificationManager.IMPORTANCE_LOW));
            final Intent open = new Intent(context, SettingsActivity.class)
                .putExtra(SettingsActivity.EXTRA_OPEN_BACKUP, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            final PendingIntent content = PendingIntent.getActivity(context, NOTIFICATION_ID, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            final String text = context.getString(R.string.mighty_backup_failed_text);
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID,
                new NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_backup_restore)
                    .setContentTitle(context.getString(R.string.mighty_backup_failed_title))
                    .setContentText(text)
                    .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                    .setContentIntent(content)
                    .setAutoCancel(true)
                    .setOnlyAlertOnce(true)
                    .build());
        } catch (RuntimeException e) {
            LogUtils.e("BackupFailureNotice: could not show the notice", e);
        }
    }
}
