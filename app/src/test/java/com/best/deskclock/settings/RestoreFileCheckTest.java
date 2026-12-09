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

    @Test
    public void aFileThatIsNotAZipIsRefused() {
        assertFalse(check("hello".getBytes(StandardCharsets.UTF_8)));
        assertFalse(BackupRestoreFragment.isReadableBackup(null));
    }
}
