// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.backup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.net.Uri;
import android.provider.DocumentsContract;

import androidx.test.core.app.ApplicationProvider;
import androidx.work.Configuration;
import androidx.work.Data;
import androidx.work.ListenableWorker;
import androidx.work.WorkInfo;
import androidx.work.WorkManager;
import androidx.work.WorkerParameters;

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
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * The scheduled automatic backup: a run with a folder writes the backup and reports success, a
 * run without one reports failure and counts it (issue #56); scheduling keeps one periodic job
 * of at least an hour, and turning it off cancels it.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class BackupWorkerTest {

    private static final String WORK_NAME = "mighty_json_backup";

    @Rule
    public final TemporaryFolder mTmp = new TemporaryFolder();

    private final Context mContext = ApplicationProvider.getApplicationContext();
    private File mDir;

    @Before
    public void setUp() throws Exception {
        mDir = mTmp.newFolder("backups");
        FakeDocumentsProvider.sDir = mDir;
        FakeDocumentsProvider.sWritable = true;
        FakeDocumentsProvider.sCanRename = true;
        FakeDocumentsProvider.sNoDates = false;
        Robolectric.setupContentProvider(FakeDocumentsProvider.class, FakeDocumentsProvider.AUTHORITY);
    }

    @After
    public void tearDown() throws Exception {
        JsonBackupManager.setTreeUri(mContext, null);
        // Other tests expect WorkManager not to be started: forget the instance made here.
        final java.lang.reflect.Field field =
            androidx.work.impl.WorkManagerImpl.class.getDeclaredField("sDefaultInstance");
        field.setAccessible(true);
        field.set(null, null);
    }

    private ListenableWorker.Result run() {
        final WorkerParameters params = new WorkerParameters(UUID.randomUUID(), Data.EMPTY,
            Collections.emptyList(), new WorkerParameters.RuntimeExtras(), 0, 0,
            null, null, null, null, null, null);
        return new BackupWorker(mContext, params).doWork();
    }

    @Test
    public void runWithAFolderWritesTheBackup() {
        final Uri tree = DocumentsContract.buildTreeDocumentUri(FakeDocumentsProvider.AUTHORITY,
            FakeDocumentsProvider.ROOT);
        JsonBackupManager.setTreeUri(mContext, tree);

        assertEquals(ListenableWorker.Result.success(), run());
        assertEquals(2, mDir.list().length);
        assertEquals(0, JsonBackupManager.getFailures(mContext));
    }

    @Test
    public void runWithoutAFolderFailsAndIsCounted() {
        JsonBackupManager.setTreeUri(mContext, null);

        assertEquals(ListenableWorker.Result.failure(), run());
        assertEquals(1, JsonBackupManager.getFailures(mContext));
        assertFalse(JsonBackupManager.wasLastBackupOk(mContext));
    }

    private List<WorkInfo> work() throws Exception {
        return WorkManager.getInstance(mContext).getWorkInfosForUniqueWork(WORK_NAME).get(10, TimeUnit.SECONDS);
    }

    @Test
    public void scheduleKeepsOnePeriodicJobOfAtLeastAnHourAndCancelStopsIt() throws Exception {
        // The app leaves WorkManager to start on its own; here it gets a background thread.
        final java.util.concurrent.ExecutorService background = java.util.concurrent.Executors.newSingleThreadExecutor();
        WorkManager.initialize(mContext, new Configuration.Builder()
            .setExecutor(background).setTaskExecutor(background).build());
        BackupWorker.schedulePeriodic(mContext, 0);
        List<WorkInfo> infos = work();
        assertEquals(1, infos.size());
        assertEquals(TimeUnit.HOURS.toMillis(1), infos.get(0).getPeriodicityInfo().getRepeatIntervalMillis());

        BackupWorker.schedulePeriodic(mContext, 12);
        infos = work();
        assertEquals(1, infos.size());
        assertEquals(TimeUnit.HOURS.toMillis(12), infos.get(0).getPeriodicityInfo().getRepeatIntervalMillis());
        assertFalse(infos.get(0).getState().isFinished());

        BackupWorker.cancel(mContext);
        infos = work();
        assertTrue(infos.isEmpty() || infos.get(0).getState() == WorkInfo.State.CANCELLED);
    }
}
