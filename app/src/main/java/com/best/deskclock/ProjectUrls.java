// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock;

/**
 * Public project URLs used in About, first launch, etc.
 */
public final class ProjectUrls {

    /** Repository of this app (no trailing slash). */
    public static final String GITHUB_REPO = "https://github.com/denisimmoos/mighty-calendar-alarms";

    /** Branch the calendar-only app is built from. */
    private static final String BRANCH = "feature/development";

    /** Heading of the README's table of contents; a test checks that the README still has it. */
    static final String FEATURES_ANCHOR = "contents";

    /** Feature list of the app: the README's table of contents on the repository page. */
    public static final String GITHUB_FEATURES = GITHUB_REPO + "#" + FEATURES_ANCHOR;

    public static final String GITHUB_LICENSE = GITHUB_REPO + "/blob/" + BRANCH + "/LICENSE";

    private ProjectUrls() {
    }

    /**
     * What's new: the app has no releases yet, so this is the change history of its branch.
     */
    public static String githubReleaseTag(String versionTag) {
        return GITHUB_REPO + "/commits/" + BRANCH;
    }
}
