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
