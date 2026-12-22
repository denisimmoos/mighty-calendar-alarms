// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.settings;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Issue #55: the restore checks the file before it changes anything. A ZIP that isn't a backup of
 * this app, or a cut-off one, is refused; a real backup is accepted.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class RestoreFileCheckTest {

    private static final String SETTINGS = "{\"Boolean settings\":{},\"String settings\":{},"
        + "\"Integer settings\":{},\"Long settings\":{}}";

    private static byte[] zip(String name, String text, String otherName, int otherSize) throws IOException {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            if (otherName != null) {
                zip.putNextEntry(new ZipEntry(otherName));
                zip.write(new byte[otherSize]);
                zip.closeEntry();
            }
            if (name != null) {
                zip.putNextEntry(new ZipEntry(name));
                zip.write(text.getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return out.toByteArray();
    }

    private static boolean check(byte[] bytes) {
        return BackupRestoreFragment.isReadableBackup(new ByteArrayInputStream(bytes));
    }

    @Test
    public void aRealBackupIsAccepted() throws IOException {
        assertTrue(check(zip("settings.json", SETTINGS, "ringtones/1", 1000)));
    }

    @Test
    public void aZipWithoutSettingsIsRefused() throws IOException {
        assertFalse(check(zip(null, null, "photo.jpg", 1000)));
    }

    @Test
    public void anotherAppsSettingsFileIsRefused() throws IOException {
        assertFalse(check(zip("settings.json", "{\"theme\":\"dark\"}", null, 0)));
        assertFalse(check(zip("settings.json", "not json", null, 0)));
    }

    @Test
    public void aCutOffBackupIsRefused() throws IOException {
        final byte[] full = zip("settings.json", SETTINGS, "ringtones/1", 50_000);
        assertFalse(check(Arrays.copyOf(full, full.length / 3)));
    }

    /** Issue #132: a section of the wrong kind would stop the restore halfway. */
    @Test
    public void aBrokenSectionIsRefused() throws IOException {
        assertFalse(check(zip("settings.json", SETTINGS.replace("\"String settings\":{}", "\"String settings\":5"), null, 0)));
        assertFalse(check(zip("settings.json", SETTINGS.replaceFirst("}$", ",\"Timers IDs\":\"0\"}"), null, 0)));
        assertFalse(check(zip("settings.json", SETTINGS.replaceFirst("}$", ",\"Mighty settings\":[]}"), null, 0)));
    }

    /** Issue #132: settings nested so deep that reading them runs out of stack. */
    @Test
    public void endlesslyNestedSettingsAreRefused() throws IOException {
        assertFalse(check(zip("settings.json", "{\"a\":" + "[".repeat(200_000), null, 0)));
    }

    /** Issue #132: huge files are refused, not read into memory or onto the phone. */
    @Test
    public void aBackupAboveTheLimitsIsRefused() throws IOException {
        final byte[] backup = zip("settings.json", SETTINGS, "ringtones/1", 50_000);
        assertTrue(BackupRestoreFragment.isReadableBackup(new ByteArrayInputStream(backup), 1000, 50_000, 60_000, 2));
        assertFalse(BackupRestoreFragment.isReadableBackup(new ByteArrayInputStream(backup), 50, 50_000, 60_000, 2));
        assertFalse(BackupRestoreFragment.isReadableBackup(new ByteArrayInputStream(backup), 1000, 49_999, 60_000, 2));
        assertFalse(BackupRestoreFragment.isReadableBackup(new ByteArrayInputStream(backup), 1000, 50_000, 50_000, 2));
        assertFalse(BackupRestoreFragment.isReadableBackup(new ByteArrayInputStream(backup), 1000, 50_000, 60_000, 1));
    }

    @Test
    public void aFileThatIsNotAZipIsRefused() {
        assertFalse(check("hello".getBytes(StandardCharsets.UTF_8)));
        assertFalse(BackupRestoreFragment.isReadableBackup(null));
    }
}
