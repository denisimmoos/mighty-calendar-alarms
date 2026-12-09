// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.backup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.Application;
import android.app.NotificationManager;
import android.content.Context;
import android.net.Uri;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.backup.DeskClockBackupAgent;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

/**
 * Issue #56: a failing automatic backup is remembered and, after a few failures in a row,
 * shown as a notice; Android's own restore drops a backup folder this phone can't write to.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class BackupFailureTest {

    private final Context mContext = ApplicationProvider.getApplicationContext();
    private NotificationManager mNm;

    @Before
    public void setUp() {
        Shadows.shadowOf((Application) mContext).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
        mNm = mContext.getSystemService(NotificationManager.class);
    }

    private boolean noticeShown() {
        return Shadows.shadowOf(mNm).getNotification(BackupFailureNotice.NOTIFICATION_ID) != null;
    }

    @Test
    public void aFailedBackupIsRememberedAndASuccessResetsIt() {
        JsonBackupManager.setTreeUri(mContext, null);
        assertFalse(JsonBackupManager.exportNow(mContext));
        assertFalse(JsonBackupManager.wasLastBackupOk(mContext));
        assertTrue(JsonBackupManager.getLastBackupTime(mContext) > 0);
        assertEquals(1, JsonBackupManager.getFailures(mContext));

        JsonBackupManager.recordResult(mContext, true, System.currentTimeMillis());
        assertTrue(JsonBackupManager.wasLastBackupOk(mContext));
        assertEquals(0, JsonBackupManager.getFailures(mContext));
    }

    @Test
    public void theNoticeComesAfterSomeFailuresInARowAndGoesAfterASuccess() {
        for (int i = 1; i < JsonBackupManager.NOTIFY_AFTER_FAILURES; i++) {
            JsonBackupManager.recordResult(mContext, false, i);
            BackupFailureNotice.update(mContext, false);
            assertFalse("too early after " + i, noticeShown());
        }
        JsonBackupManager.recordResult(mContext, false, 99);
        BackupFailureNotice.update(mContext, false);
        assertTrue(noticeShown());

        JsonBackupManager.recordResult(mContext, true, 100);
        BackupFailureNotice.update(mContext, true);
        assertFalse(noticeShown());
    }

    @Test
    public void androidsOwnRestoreDropsAFolderWithoutAccess() {
        JsonBackupManager.setTreeUri(mContext,
            Uri.parse("content://com.android.externalstorage.documents/tree/primary%3ABackups"));
        final DeskClockBackupAgent agent = new DeskClockBackupAgent();
        org.robolectric.util.ReflectionHelpers.callInstanceMethod(agent, "attachBaseContext",
            org.robolectric.util.ReflectionHelpers.ClassParameter.from(Context.class, mContext));
        agent.onRestoreFinished();
        assertNull(JsonBackupManager.getTreeUri(mContext));
    }

    @Test
    public void theLastResultIsNotPartOfTheBackup() throws Exception {
        JsonBackupManager.recordResult(mContext, false, 5);
        final org.json.JSONObject exported = JsonBackupManager.exportSettings(mContext);
        assertFalse(exported.toString().contains("backup_last"));
        assertFalse(exported.toString().contains("backup_failures"));
        Robolectric.flushForegroundThreadScheduler();
    }
}
