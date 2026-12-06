// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.backup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Issue #25: without file dates, the time stamp in the name decides which backups are oldest. */
public class BackupRotationTest {

    @Test
    public void fileDateWinsWhenKnown() {
        assertEquals(1234L, JsonBackupManager.backupTime("MightyCalendarAlarms-backup-Pixel-2026-12-04_10-00-00.zip", 1234L));
    }

    @Test
    public void nameStampIsUsedWithoutFileDate() {
        final long older = JsonBackupManager.backupTime("MightyCalendarAlarms-backup-Pixel 8-2026-12-03_23-59-59.zip", 0);
        final long newer = JsonBackupManager.backupTime("MightyCalendarAlarm-backup-2026-12-04_00-00-00.zip", 0);
        assertTrue(older > 0);
        assertTrue(newer > older);
    }

    @Test
    public void unknownNameCountsAsOldest() {
        assertEquals(0, JsonBackupManager.backupTime("MightyCalendarAlarms-backup-latest.zip", 0));
        assertEquals(0, JsonBackupManager.backupTime("x.zip", 0));
    }

    @Test
    public void backupBeforeResetIsNeverRotated() {
        assertTrue(JsonBackupManager.isRotated("MightyCalendarAlarms-backup-Pixel-2026-12-04_10-00-00.zip"));
        assertFalse(JsonBackupManager.isRotated("MightyCalendarAlarms-backup-latest.zip"));
        assertFalse(JsonBackupManager.isRotated(
            JsonBackupManager.BEFORE_RESET_PREFIX + "Pixel-2026-12-04_10-00-00.zip"));
    }
}
