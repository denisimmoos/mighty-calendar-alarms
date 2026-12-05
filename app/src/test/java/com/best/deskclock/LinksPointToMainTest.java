// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock;

import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Full releases come from {@code main} (see .agents/skills/branches), so every link to this
 * repository in the app, the README and the store texts must point to main or to a page without
 * a branch (releases, tags, issues). The plain repository page shows the default branch
 * (feature/development), so only {@link ProjectUrls} may build on it.
 */
public class LinksPointToMainTest {

    private static final Pattern LINK =
        Pattern.compile("github\\.com/denisimmoos/mighty-calendar-alarms([^\\s\"'<>)\\]]*)");

    /** What may follow the repository address. */
    private static final Pattern ALLOWED = Pattern.compile(
        "/(tree|blob|raw)/main(/.*)?|/releases(/.*)?|/tags|/issues(/.*)?|/pulls(/.*)?|/actions(/.*)?|/wiki(/.*)?");

    @Test
    public void everyLinkToThisRepositoryPointsToMain() throws IOException {
        final File root = projectRoot();
        final List<File> files = new ArrayList<>();
        collect(new File(root, "app/src/main"), files);
        collect(new File(root, "fastlane"), files);
        files.add(new File(root, "README.md"));
        final List<String> wrong = new ArrayList<>();
        for (File f : files) {
            if (f.getName().equals("ProjectUrls.java")) {
                continue;
            }
            final String text = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            final Matcher m = LINK.matcher(text);
            while (m.find()) {
                if (!ALLOWED.matcher(m.group(1)).matches()) {
                    wrong.add(f.getPath() + ": " + m.group());
                }
            }
            if (f.getName().endsWith(".java") && text.contains("ProjectUrls.GITHUB_REPO")) {
                wrong.add(f.getPath() + ": ProjectUrls.GITHUB_REPO (shows the default branch; use GITHUB_HOME)");
            }
        }
        assertTrue("Links that don't point to main:\n" + String.join("\n", wrong), wrong.isEmpty());
    }

    private static File projectRoot() {
        return new File("README.md").exists() ? new File(".") : new File("..");
    }

    private static void collect(File dir, List<File> out) {
        final File[] children = dir.listFiles();
        if (children == null) {
            return;
        }
        for (File c : children) {
            if (c.isDirectory()) {
                collect(c, out);
            } else if (c.getName().matches(".*\\.(java|xml|txt|md)")) {
                out.add(c);
            }
        }
    }
}
