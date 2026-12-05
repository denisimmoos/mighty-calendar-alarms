---
name: branches
description: >
  Which branch work, betas and full releases go to in Mighty Calendar
  Alarms (feature/development and main), and how a full release reaches
  main without force. Read it before any merge, push or release.
---

# Branches and the release flow

## The two long-lived branches

- `feature/development`: default branch, all work lands here. Pre-releases only (`1.1.0-beta`, `1.1.0-rc1`). **Always kept: never delete, rename or rewrite it.**
- `main`: full releases only (`1.0.0`, `1.1.0`, `2.0.0`). Nothing is committed on `main` directly; it only moves forward to a commit of `feature/development`.
- Work branches (`fix/...`, `feature/...`) start from `feature/development` and are merged back into it. The user deletes them on GitHub; cloud sessions can't.

`release.yml` enforces this: on `main` a version with a dash is skipped, on `feature/development` a version without a dash is skipped (both with a notice). The release itself follows `.agents/skills/release`.

## A beta (pre-release)

1. Work branch green on CI (`tests.yml`).
2. Fast-forward `feature/development` to it (`git merge --ff-only`, or a merge commit when it has moved), with the version bump to `<next>-beta` in the same push. Push after the user's ok.
3. `release.yml` releases it as a pre-release.

## A full release

1. The beta it comes from was tested by the user on the phone.
2. On `feature/development` (or a `release/v<version>` branch from it): one commit that sets the full version (`1.0.0`, code `…90`), its release notes and fastlane changelogs EN/DE. Push the branch, wait for green CI.
3. Check the links (see below), then show the user the release notes before pushing `main`. Every full release on `main` gets a real classic, positive haiku on top of its notes: the romanized original, an English translation and the poet with years, a different one each time. A major release (x.0.0) also gets a codename. Never invent a haiku. Betas get none. So far: 1.0.0 Issa "yuki tokete", 1.0.1 Buson "na no hana ya", 1.0.2 Buson "osoki hi no".
4. After the user's ok: push that commit to `main` as a fast-forward (`git push origin <sha>:main`). Never force: if `main` is not an ancestor, stop and ask.
5. `release.yml` on `main` creates the tag and the full release (not a pre-release).
6. Fast-forward `feature/development` to the same commit (the tag exists, so nothing is released twice). Next betas raise to the next minor, for example `1.1.0-beta` (code 1010030).

## Links must point to main

A release on `main` is what users install, so **every link in the app, the README and the store texts must point to `main`** (`/tree/main`, `/blob/main/...`) or to a page without a branch (`/releases`, `/releases/latest`, `/tags`, `/issues`). Never to `feature/development`, a work branch or the plain repository page (it shows the default branch, `feature/development`). Relative links in the README are fine.

- `LinksPointToMainTest` checks this on every test run (CI and `release.yml`): it fails on any other link to this repository, and on `ProjectUrls.GITHUB_REPO` used outside `ProjectUrls`.
- A new link goes through `ProjectUrls` (`GITHUB_HOME`, `GITHUB_FEATURES`, `GITHUB_LICENSE`, `githubReleaseTag`).
- Before pushing `main`, also open the release notes and check their links.

## Links that depend on this

- README: the release badge and the install link point to `releases/latest` (full releases); betas are under Tags.
- `ProjectUrls`: `BRANCH = "main"`: View on GitHub (`/tree/main`), Main features (`/blob/main/README.md#contents`) and the license point to `main`; What's new opens `releases/tag/v<version>`. Never link the plain repository page: it shows the default branch (`feature/development`).
- F-Droid reads the literal `versionCode`/`versionName` and the fastlane changelogs; only full releases are meant for it.
