// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** The stores cut off longer texts, so every store text and changelog stays within the limits. */
public class StoreTextLimitsTest {

    private static final File METADATA =
        new File(new File("fastlane").exists() ? "." : "..", "fastlane/metadata/android");

    @Test
    public void everyStoreTextFitsTheLimits() throws IOException {
        final List<String> wrong = new ArrayList<>();
        for (String language : new String[]{"en-US", "de-DE"}) {
            final File folder = new File(METADATA, language);
            check(new File(folder, "title.txt"), 30, wrong);
            check(new File(folder, "short_description.txt"), 80, wrong);
            check(new File(folder, "full_description.txt"), 4000, wrong);
            final File[] changelogs = new File(folder, "changelogs").listFiles();
            assertNotNull(folder.getPath(), changelogs);
            assertTrue(folder.getPath(), changelogs.length > 0);
            for (File changelog : changelogs) {
                check(changelog, 500, wrong);
            }
        }
        assertEquals("Wrong length:\n" + String.join("\n", wrong), 0, wrong.size());
    }

    private static void check(File file, int limit, List<String> wrong) throws IOException {
        final String text = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8).trim();
        final int length = text.codePointCount(0, text.length());
        if (length == 0 || length > limit) {
            wrong.add(file.getPath() + ": " + length + " of " + limit);
        }
    }
}
