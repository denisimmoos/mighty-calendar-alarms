---
name: release-urls
description: >
  Check every URL before a full release on main: app links, README, store texts,
  release notes and F-Droid metadata point to main, a tag or a page without a
  branch. Run it before each push to main.
---

# URL check before a full release

A release on `main` is what users install. Its links must not lead to the betas on `feature/development`, a work branch or a page that is gone. `LinksPointToMainTest` checks the app and the README on every test run; this check covers the rest and the links it can't judge.

## Checked on every test run
- `LinksPointToMainTest` (CI and `release.yml`) fails on any other link to this repository, and on `ProjectUrls.GITHUB_REPO` used outside `ProjectUrls`.
- A new app link goes through `ProjectUrls` (`BRANCH = "main"`; `GITHUB_HOME`, `GITHUB_FEATURES`, `GITHUB_LICENSE`, `githubReleaseTag`).
- F-Droid ships only full releases: its update check matches only tags without a dash (`^v[0-9]+\.[0-9]+\.[0-9]+$`), and it reads the literal `versionCode`/`versionName` and the fastlane changelogs at the tag. Metadata copy and notes: `docs/fdroid/`.
## When

Before every push to `main` (each full release, also a patch like 1.2.1), after the release commit is ready and before the user's ok on the notes.

## Steps

1. List all URLs in one command:
   `grep -rhoE "https?://[^ \"')<>\]]+" app/src/main README.md fastlane docs/release-notes/v<version>.md docs/fdroid .github | sort | uniq -c | sort -rn`
2. Links to this repository may only be:
   - `/tree/main`, `/blob/main/...`;
   - pages without a branch: `/releases`, `/releases/latest`, `/releases/tag/v<version>`, `/releases/download/...`, `/tags`, `/issues`, `/actions/workflows/...`;
   - in `docs/fdroid` only: the plain repository URL (`SourceCode`, `Repo`), which F-Droid expects.
   Never `feature/development`, a work branch or the plain repository page in the app, the README or the store texts.
3. App links go through `ProjectUrls` (`BRANCH = "main"`); What's new opens `releases/tag/v<version>`.
4. README: the release badge and the install link point to `releases/latest`, the beta badge to `/tags`, the tests badge to `?branch=main`. Relative links are fine.
5. Release notes and fastlane changelogs: links to tags or issues only; a link to the new tag works once the release exists.
6. Third-party links (upstream projects, campaigns, help pages): still the right target for this app? Upstream links name the upstream project, not this app (for example translations of the original app).
7. No personal information in any URL or link text (see `.agents/skills/privacy`). The repository owner's login in the repository URL itself is unavoidable.
8. Anything wrong: fix it in the release commit before pushing `main`, and tell the user what changed.
