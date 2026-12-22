// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock;

/**
 * Public project URLs used in About, first launch, etc.
 */
public final class ProjectUrls {

    /** Repository of this app (no trailing slash). */
    public static final String GITHUB_REPO = "https://github.com/denisimmoos/mighty-calendar-alarms";

    /** Branch of the full releases. */
    static final String RELEASE_BRANCH = "main";
    /** Branch of the pre-releases (betas, release candidates) and the default branch. */
    static final String PRE_RELEASE_BRANCH = "feature/development";
    /**
     * Branch the links of this build point to: a full release links to {@code main}, a
     * pre-release (a dash in the version) to {@code feature/development}, where it comes from.
     */
    private static final String BRANCH = branchFor(BuildConfig.VERSION_NAME);

    /** Heading of the README's table of contents; a test checks that the README still has it. */
    static final String FEATURES_ANCHOR = "contents";

    /** The repository at {@link #BRANCH} (the plain repository page shows the default branch). */
    public static final String GITHUB_HOME = GITHUB_REPO + "/tree/" + BRANCH;

    /** Feature list of the app: the table of contents of the README on {@link #BRANCH}. */
    public static final String GITHUB_FEATURES = GITHUB_REPO + "/blob/" + BRANCH + "/README.md#" + FEATURES_ANCHOR;

    public static final String GITHUB_LICENSE = GITHUB_REPO + "/blob/" + BRANCH + "/LICENSE";

    /** Fonts, map data and libraries of others in the app, with their licenses. */
    public static final String GITHUB_NOTICES = GITHUB_REPO + "/blob/" + BRANCH + "/THIRD-PARTY-NOTICES.md";

    private ProjectUrls() {
    }

    /** @return {@link #PRE_RELEASE_BRANCH} for a version with a dash (1.3.13-beta), else main */
    static String branchFor(String version) {
        return version != null && version.contains("-") ? PRE_RELEASE_BRANCH : RELEASE_BRANCH;
    }

    /** A released version name: 1.0.0, 0.10.4-beta, 1.1.0-rc1 (no build suffix). */
    private static final java.util.regex.Pattern RELEASED_VERSION =
        java.util.regex.Pattern.compile("\\d+\\.\\d+\\.\\d+(-(alpha|beta|rc)\\d*)?");

    /**
     * What's new: the release of this version, or the list of releases for a build that was
     * never released (nightly, or a version name that isn't one).
     */
    public static String githubReleaseTag(String version) {
        if (version != null && RELEASED_VERSION.matcher(version).matches()) {
            return GITHUB_REPO + "/releases/tag/v" + version;
        }
        return GITHUB_REPO + "/releases";
    }
}
