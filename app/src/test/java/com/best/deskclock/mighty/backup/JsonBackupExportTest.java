// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.backup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.pm.ProviderInfo;
import android.net.Uri;
import android.provider.DocumentsContract;

import androidx.test.core.app.ApplicationProvider;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.Locale;

/**
 * The automatic backup into a folder the user picked: each run writes a dated backup and the
 * latest backup, keeps the 14 newest dated ones (by name time stamp when the folder reports no
 * dates), never deletes the latest or a backup made before a reset, recovers a latest backup
 * left half-way, and fails cleanly without a folder or without write access.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class JsonBackupExportTest {

    private static final String LATEST = "MightyCalendarAlarms-backup-latest.zip";

    @Rule
    public final TemporaryFolder mTmp = new TemporaryFolder();

    private final Context mContext = ApplicationProvider.getApplicationContext();
    private File mDir;

    @Before
    public void setUp() throws IOException {
        mDir = mTmp.newFolder("backups");
        FakeDocumentsProvider.sDir = mDir;
        FakeDocumentsProvider.sWritable = true;
        FakeDocumentsProvider.sCanRename = true;
        FakeDocumentsProvider.sNoDates = false;
        final ProviderInfo info = new ProviderInfo();
        info.authority = FakeDocumentsProvider.AUTHORITY;
        info.exported = true;
        info.grantUriPermissions = true;
        info.readPermission = android.Manifest.permission.MANAGE_DOCUMENTS;
        info.writePermission = android.Manifest.permission.MANAGE_DOCUMENTS;
        Robolectric.buildContentProvider(FakeDocumentsProvider.class).create(info);
        JsonBackupManager.setTreeUri(mContext,
            DocumentsContract.buildTreeDocumentUri(FakeDocumentsProvider.AUTHORITY, FakeDocumentsProvider.ROOT));
    }

    @After
    public void tearDown() {
        JsonBackupManager.setTreeUri(mContext, null);
    }

    private String[] names() {
        final String[] names = mDir.list();
        Arrays.sort(names);
        return names;
    }

    private int dated() {
        int n = 0;
        for (String name : names()) {
            n += JsonBackupManager.isRotated(name) ? 1 : 0;
        }
        return n;
    }

    private static String datedName(int day) {
        return String.format(Locale.US, "MightyCalendarAlarms-backup-Phone-2026-01-%02d_10-00-00.zip", day);
    }

    private void touch(String name) throws IOException {
        assertTrue(new File(mDir, name).createNewFile());
    }

    @Test
    public void exportWritesADatedAndTheLatestBackup() {
        assertTrue(JsonBackupManager.exportNow(mContext));
        assertTrue(JsonBackupManager.wasLastBackupOk(mContext));
        assertEquals(1, dated());
        final File latest = new File(mDir, LATEST);
        assertTrue(latest.exists());
        assertTrue("latest backup is empty", latest.length() > 0);
        assertEquals(2, names().length);
    }

    @Test
    public void rotationKeepsTheNewestDatedBackupsByTheirNameTimeStamp() throws IOException {
        FakeDocumentsProvider.sNoDates = true;
        for (int day = 1; day <= 16; day++) {
            touch(datedName(day));
        }
        touch("MightyCalendarAlarm-backup-latest.zip");
        touch(JsonBackupManager.BEFORE_RESET_PREFIX + "Phone-2025-01-01_10-00-00.zip");

        assertTrue(JsonBackupManager.exportNow(mContext));

        assertEquals(14, dated());
        // The new backup and days 4..16 stay; days 1..3 are the oldest.
        for (int day = 1; day <= 3; day++) {
            assertFalse(datedName(day) + " kept", new File(mDir, datedName(day)).exists());
        }
        assertTrue(new File(mDir, datedName(4)).exists());
        assertTrue(new File(mDir, "MightyCalendarAlarm-backup-latest.zip").exists());
        assertTrue(new File(mDir, JsonBackupManager.BEFORE_RESET_PREFIX + "Phone-2025-01-01_10-00-00.zip").exists());
        assertTrue(new File(mDir, LATEST).exists());
    }

    @Test
    public void aLatestBackupLeftHalfWayIsRecoveredAndReplaced() throws IOException {
        touch(LATEST + ".part");
        touch(LATEST + ".previous");

        assertTrue(JsonBackupManager.exportNow(mContext));

        assertFalse(new File(mDir, LATEST + ".part").exists());
        assertFalse(new File(mDir, LATEST + ".previous").exists());
        assertTrue(new File(mDir, LATEST).length() > 0);
    }

    @Test
    public void aStalePreviousNextToALatestBackupIsDeleted() throws IOException {
        touch(LATEST);
        touch(LATEST + ".previous");

        assertTrue(JsonBackupManager.exportNow(mContext));

        assertFalse(new File(mDir, LATEST + ".previous").exists());
        assertTrue(new File(mDir, LATEST).length() > 0);
    }

    @Test
    public void aFolderThatCannotRenameStillGetsTheLatestBackup() throws IOException {
        FakeDocumentsProvider.sCanRename = false;
        touch(LATEST);

        assertTrue(JsonBackupManager.exportNow(mContext));

        assertTrue(new File(mDir, LATEST).length() > 0);
        assertFalse(new File(mDir, LATEST + ".part").exists());
        assertEquals(1, dated());
    }

    @Test
    public void aReadOnlyFolderFailsAndIsCounted() {
        FakeDocumentsProvider.sWritable = false;
        assertFalse(JsonBackupManager.exportNow(mContext));
        assertFalse(JsonBackupManager.wasLastBackupOk(mContext));
        assertEquals(1, JsonBackupManager.getFailures(mContext));
        assertNull(JsonBackupManager.exportBeforeReset(mContext));
        assertEquals(0, names().length);
    }

    @Test
    public void backupBeforeResetIsWrittenAndNeverRotated() {
        final String name = JsonBackupManager.exportBeforeReset(mContext);
        assertNotNull(name);
        assertTrue(name.startsWith(JsonBackupManager.BEFORE_RESET_PREFIX));
        assertTrue(new File(mDir, name).length() > 0);
        assertFalse(JsonBackupManager.isRotated(name));

        JsonBackupManager.setTreeUri(mContext, null);
        assertNull(JsonBackupManager.exportBeforeReset(mContext));
    }

    @Test
    public void settingsRoundTripAndTheFolderNeedsAccess() throws Exception {
        JsonBackupManager.setIntervalHours(mContext, 12);
        JsonBackupManager.setScheduleEnabled(mContext, true);
        final JSONObject json = JsonBackupManager.exportSettings(mContext);
        assertEquals(12, json.getInt(JsonBackupManager.KEY_INTERVAL_HOURS));
        assertTrue(json.getBoolean(JsonBackupManager.KEY_SCHEDULE_ENABLED));
        assertTrue(json.has(JsonBackupManager.KEY_TREE_URI));

        JsonBackupManager.setIntervalHours(mContext, 24);
        JsonBackupManager.setScheduleEnabled(mContext, false);
        JsonBackupManager.setTreeUri(mContext, null);
        JsonBackupManager.restoreSettings(mContext, json);
        JsonBackupManager.restoreSettings(mContext, null);

        assertEquals(12, JsonBackupManager.getIntervalHours(mContext));
        assertTrue(JsonBackupManager.isScheduleEnabled(mContext));
        // No persisted permission for the folder on this phone: it is not taken over.
        assertNull(JsonBackupManager.getTreeUri(mContext));
    }

    @Test
    public void restoreWithScheduleOffKeepsItOff() throws Exception {
        JsonBackupManager.setScheduleEnabled(mContext, true);
        JsonBackupManager.restoreSettings(mContext, new JSONObject()
            .put(JsonBackupManager.KEY_SCHEDULE_ENABLED, false)
            .put(JsonBackupManager.KEY_INTERVAL_HOURS, 48));
        assertFalse(JsonBackupManager.isScheduleEnabled(mContext));
        assertEquals(48, JsonBackupManager.getIntervalHours(mContext));
    }

    @Test
    public void noFolderMeansNoExport() {
        JsonBackupManager.setTreeUri(mContext, null);
        assertFalse(JsonBackupManager.exportNow(mContext));
        JsonBackupManager.dropFolderWithoutAccess(mContext);
        assertNull(JsonBackupManager.getTreeUri(mContext));
        assertEquals(0, names().length);
    }

    @Test
    public void backupTimeRejectsAnInvalidStamp() {
        assertEquals(0, JsonBackupManager.backupTime(null, 0));
        assertEquals(0, JsonBackupManager.backupTime("MightyCalendarAlarms-backup-2026-13-45_99-99-99.zip", 0));
        assertTrue(JsonBackupManager.backupTime(datedName(2), 0) > JsonBackupManager.backupTime(datedName(1), 0));
        assertFalse(JsonBackupManager.isRotated(null));
        assertFalse(JsonBackupManager.isRotated(LATEST));
    }
}
