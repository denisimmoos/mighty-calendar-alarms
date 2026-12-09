---
name: branches
description: >
  Which branch work, betas and full releases go to in Mighty Calendar
  Alarms (feature/development and main), and how a full release reaches
  main without force, and which branches must never be deleted. Read it before any merge,
  push, release or branch deletion.
---

# Branches and the release flow

## The two long-lived branches

- `feature/development`: default branch, all work lands here. Pre-releases only (`1.1.0-beta`, `1.1.1-beta`). **Always kept: never delete, rename or rewrite it.**
- `main`: full releases only (`1.0.0`, `1.2.0`, `2.0.0`). Nothing is committed on `main` directly; it only moves forward to a commit of `feature/development`.
- Release branches (`release/v<version>`, for example `release/v1.0.0`, `release/v1.2.1`): one for **every full release** (no dash, released from `main`), at the commit of its tag, kept for a fix of the stable line. **Always kept: never delete, rename or rewrite them, also not in a branch cleanup.**
- Pre-releases (`-beta`, `-rc`) get **no** branch: their tag is the record. A branch for one is made from its tag only when the user asks.
- Work branches (`fix/...`, `feature/...`) start from `feature/development` and are merged back into it. The user deletes them on GitHub; cloud sessions can't.

## Deleting branches

- Never delete `main`, `feature/development` or a `release/*` branch, and never put them into a delete command, also when the user asks to "keep only main and development".
- Before any delete (a command for the user, `git push --delete`, `git branch -D`, the GitHub API): list every branch that would go, mark those with commits that are in no kept branch, and ask the user whether they are really sure. Delete only after a clear yes to that list.
- Prefer `git branch -d` (refuses unmerged branches) over `-D`. For unmerged work, offer an archive tag (`archive/<name>`, no `v`, so no release) first.
- A branch deleted by mistake: recreate it from its tag or last commit (`gh api -X POST repos/{owner}/{repo}/git/refs`, or `git push origin <sha>:refs/heads/<name>`); with workflow changes only the user's push works.

`release.yml` enforces this: on `main` a version with a dash is skipped, on `feature/development` a version without a dash is skipped (both with a notice). The release itself follows `.agents/skills/release`.

## Version numbers: even minor stable, odd minor pre-release

The minor number says what a version is (since 2026-12-05):

| Line | Kind | Branch | Example |
|---|---|---|---|
| `1.0.x` | stable | `main` | 1.0.0, 1.0.1, 1.0.2 |
| `1.1.x` | pre-release | `feature/development` | 1.1.0-beta, 1.1.1-beta, 1.1.2-beta |
| `1.2.x` | next stable | `main` | 1.2.0, 1.2.1 |
| `1.3.x` | next pre-release | `feature/development` | 1.3.0-beta, … |

- **Even minor = stable** on `main`, no dash. **Odd minor = pre-release** on `feature/development`, always with a dash (`-beta`, `-rc1`), so `release.yml` makes it a pre-release.
- A pre-release line continues from the last stable: after `1.0.2` the betas are `1.1.0-beta`, `1.1.1-beta`, …; each new beta raises the patch.
- When the user is happy with a pre-release line, it goes to `main` as the **next even minor, `.0`**: the `1.1.x` betas become `1.2.0`. Never a stable `1.1.0`.
- Right after a stable `1.2.0`, `feature/development` continues with `1.3.0-beta`.
- A fix for the stable line only (`1.2.1`) is the exception: branched from the stable commit, released on `main`, then merged into `feature/development`.
- A major step works the same: `2.0.x` stable, `2.1.x` pre-release.
- `versionCode` keeps the formula of `.agents/skills/release`: 1.1.1-beta → 1010130, 1.2.0 → 1020090.

## A beta (pre-release)

1. Work branch green on CI (`tests.yml`).
2. Fast-forward `feature/development` to it (`git merge --ff-only`, or a merge commit when it has moved), with the version bump to `<next>-beta` in the same push. Push after the user's ok.
3. After the green Tests run of that commit, `release.yml` releases it as a pre-release.

## A full release

1. The beta it comes from was tested by the user on the phone.
2. On `feature/development` (or a `release/v<version>` branch from it): one commit that sets the full version, the next even minor (`1.2.0`, code `…90`), its release notes and fastlane changelogs EN/DE. Push the branch, wait for green CI.
3. Check the links with `.agents/skills/release-urls` (see also below), then show the user the release notes before pushing `main`. Every full release on `main` gets a real classic, positive haiku on top of its notes: the romanized original, an English translation and the poet with years, a different one each time. A major release (x.0.0) also gets a codename. Never invent a haiku. Betas get none. So far: 1.0.0 Issa "yuki tokete", 1.0.1 Buson "na no hana ya", 1.0.2 Buson "osoki hi no", 1.2.0 Bashō "ume ga ka ni", 1.2.1 Issa "yasegaeru".
4. After the user's ok: push that commit to `main` as a fast-forward (`git push origin <sha>:main`). Never force: if `main` is not an ancestor, stop and ask.
5. After the green Tests run on `main`, `release.yml` creates the tag and the full release (not a pre-release).
6. Fast-forward `feature/development` to the same commit (the tag exists, so nothing is released twice). Next betas start the next odd minor, for example `1.3.0-beta` (code 1030030) after `1.2.0`.
7. Create the release branch at the tag, after the release is out: `git push origin v<version>^{commit}:refs/heads/release/v<version>` (the user's push; the API route fails when workflow files differ). It starts no workflow.

## Links must point to main

A release on `main` is what users install, so **every link in the app, the README and the store texts must point to `main`** (`/tree/main`, `/blob/main/...`) or to a page without a branch (`/releases`, `/releases/latest`, `/tags`, `/issues`). Never to `feature/development`, a work branch or the plain repository page (it shows the default branch, `feature/development`). Relative links in the README are fine.

- `LinksPointToMainTest` checks this on every test run (CI and `release.yml`): it fails on any other link to this repository, and on `ProjectUrls.GITHUB_REPO` used outside `ProjectUrls`.
- A new link goes through `ProjectUrls` (`GITHUB_HOME`, `GITHUB_FEATURES`, `GITHUB_LICENSE`, `githubReleaseTag`).
- Before pushing `main`, also open the release notes and check their links.

## Links that depend on this

- README: the release badge and the install link point to `releases/latest` (full releases); betas are under Tags.
- `ProjectUrls`: `BRANCH = "main"`: View on GitHub (`/tree/main`), Main features (`/blob/main/README.md#contents`) and the license point to `main`; What's new opens `releases/tag/v<version>`. Never link the plain repository page: it shows the default branch (`feature/development`).
- F-Droid ships only full releases: its update check matches only tags without a dash (`^v[0-9]+\.[0-9]+\.[0-9]+$`), so betas never reach it. It reads the literal `versionCode`/`versionName` and the fastlane changelogs at the tag. Metadata copy and notes: `docs/fdroid/`.
