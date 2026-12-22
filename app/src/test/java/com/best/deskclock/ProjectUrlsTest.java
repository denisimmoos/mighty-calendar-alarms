// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The "main features" link in About and on first launch jumps to a README heading: it must exist.
 */
public class ProjectUrlsTest {

    @Test
    public void featuresLinkPointsToAnExistingReadmeHeading() throws Exception {
        File readme = new File("README.md");
        if (!readme.exists()) {
            readme = new File("../README.md");
        }
        assertTrue("README.md not found", readme.exists());
        final String text = new String(Files.readAllBytes(readme.toPath()), StandardCharsets.UTF_8);
        final Matcher m = Pattern.compile("(?m)^#{1,6} (.+)$").matcher(text);
        boolean found = false;
        while (m.find()) {
            if (ProjectUrls.FEATURES_ANCHOR.equals(anchor(m.group(1)))) {
                found = true;
            }
        }
        assertTrue("README has no heading for #" + ProjectUrls.FEATURES_ANCHOR, found);
        // main for a full release, feature/development for a pre-release.
        final String branch = ProjectUrls.branchFor(BuildConfig.VERSION_NAME);
        assertEquals(ProjectUrls.GITHUB_REPO + "/blob/" + branch + "/README.md#" + ProjectUrls.FEATURES_ANCHOR,
            ProjectUrls.GITHUB_FEATURES);
        assertEquals(ProjectUrls.GITHUB_REPO + "/tree/" + branch, ProjectUrls.GITHUB_HOME);
        assertTrue(ProjectUrls.GITHUB_LICENSE.contains("/blob/" + branch + "/"));
    }

    /** About links to the notices: the file is there and names every library of the app. */
    @Test
    public void theNoticesNameEveryLibrary() throws Exception {
        final File root = new File("README.md").exists() ? new File(".") : new File("..");
        final String name = ProjectUrls.GITHUB_NOTICES.substring(ProjectUrls.GITHUB_NOTICES.lastIndexOf('/') + 1);
        final String notices = new String(
            Files.readAllBytes(new File(root, name).toPath()), StandardCharsets.UTF_8);
        final Matcher m = Pattern.compile("(?m)^\\s+implementation '([^:']+:[^:']+):").matcher(new String(
            Files.readAllBytes(new File(root, "app/build.gradle").toPath()), StandardCharsets.UTF_8));
        int libraries = 0;
        while (m.find()) {
            libraries++;
            assertTrue(name + " does not name " + m.group(1), notices.contains("`" + m.group(1) + "`"));
        }
        assertTrue("no libraries found in app/build.gradle", libraries > 0);
    }

    @Test
    public void whatsNewOpensTheReleaseOfThisVersion() {
        final String repo = ProjectUrls.GITHUB_REPO;
        assertEquals(repo + "/releases/tag/v1.0.0", ProjectUrls.githubReleaseTag("1.0.0"));
        assertEquals(repo + "/releases/tag/v0.10.4-beta", ProjectUrls.githubReleaseTag("0.10.4-beta"));
        assertEquals(repo + "/releases/tag/v1.1.0-rc1", ProjectUrls.githubReleaseTag("1.1.0-rc1"));
        assertEquals(repo + "/releases", ProjectUrls.githubReleaseTag("nightly-12"));
        assertEquals(repo + "/releases", ProjectUrls.githubReleaseTag(null));
    }

    /** GitHub's heading anchor: lower case, punctuation and emoji dropped, spaces become dashes. */
    private static String anchor(String heading) {
        return heading.trim().toLowerCase(Locale.ROOT)
            .replaceAll("[^\\p{L}\\p{N} _-]", "")
            .replace(' ', '-');
    }
}
