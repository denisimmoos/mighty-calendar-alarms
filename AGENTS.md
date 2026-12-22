# Mighty Calendar Alarms: notes for agents

Android app, FOSS (GPL-3.0). Repo `denisimmoos/mighty-calendar-alarms`, default branch `feature/development` (betas, always kept), `main` for full releases (see `.agents/skills/branches`). App ID `redpantyhose.claude.mightycalendaralarm`, debug `….debug`.

## Environment

Machine-specific settings (SDK location, JDK path, git and gh credentials) belong to the local setup, never to this repo.

- `gh` and `git push` must act as the repo owner. Check with `gh auth status` before writing to GitHub (in Claude cloud sessions it can misreport; there only `gh api` REST works, see `.agents/skills/github-issues`).
- JDK 21 is needed (Robolectric). Check with `java -version`.
- Android SDK: set by `local.properties` (not committed) or `ANDROID_HOME`.
- Tests: `./gradlew :app:testDebugUnitTest --tests '<pattern>'` for the tests you touch; the full suite runs on GitHub (`tests.yml`, push the branch). Debug APK: `./gradlew :app:assembleDebug`.

## Project layout

- `app/src/main/java/com/best/deskclock/`: the app's code. Calendar alarm features live under `mighty/` (`mighty/calendar`, `mighty/backup`, `mighty/mute`, …); the rest is the inherited clock app (`alarms/`, `timer/`, `widgets/`, `settings/`, `provider/`, …).
- `app/src/main/res/`: layouts, drawables and texts (`values/` English, `values-de/` German).
- `app/src/test/java/…`: unit tests (Robolectric, run on the computer); never part of the APK. Same package names as the app on purpose, so tests reach package-private code. Test files end in `Test`; test helpers (fakes) live here too.
- `app/src/androidTest/java/…`: tests for a device; not run in CI.
- `docs/`: `guide/` (deep help pages linked from the README), `release-notes/` (one file per version), `test-plans/` (one per debug build), `screenshots/` (README images), `mockups/` (drafts of new features), `video/` (README videos), `fdroid/`.
- `fastlane/metadata/android/{en-US,de-DE}/`: store texts and changelogs per `versionCode`.
- `THIRD-PARTY-NOTICES.md`: libraries, font and map data with their licenses; About links to it. A new library gets a row there (`ProjectUrlsTest` checks it).
- `.github/`: `workflows/` (`tests.yml`, `security.yml`, `release.yml`), `scripts/`, issue templates, `dependabot.yml`.
- `.agents/skills/`: the skills listed below. `tools/tasker/`: Tasker tasks (MCA Issues; MCA Tasker Test, MCA Daily Quote, MCA Spruch des Tages for the profile option "Run a Tasker task"), each `<name>.tsk.xml` with its own `<name>.md`, listed in `tools/tasker/README.md`.

## Rules

- Work token-efficiently, always: follow `.agents/skills/token-budget`.
- Android 8+ (minSdk 26). One phone per user: no multi-device features.
- FOSS only: no proprietary services, SDKs or Gradle plugins.
- Never overwrite user settings on update.
- Every setting, including each new one, is in the backup and restored on restore.
- All user-facing text in English and German.
- Settings: main menu and submenu entries sorted alphabetically by English title, fixed in XML (German keeps the English order; the permission warning stays on top). A new submenu follows exactly the pattern of the existing ones.
- Every new `DATABASE_VERSION` comes with a test of its upgrade step (`CalendarProfileUpgradeTest`). Never add columns to a version that a debug APK already took to the user's phone: raise it again, or the next install crashes.
- Settings, profiles and alarms survive every update: no destructive database migration, no renamed preference keys without a migration.
- Functionality before battery: never lengthen sync or check intervals, never remove features; make each cycle cheap instead (see `.agents/skills/battery`).
- Everything that can be switched off can also be switched off until a set time: a long press on its switch opens the same "Off until" sheet (`CalendarPauseSheet`, same presets), and it turns back on by itself. Its end time is a setting too (backup).
- Security Scan (`security.yml`): Semgrep and Trivy run on GitHub, never locally, on every push to `feature/development` that changes more than docs (`*.md`, `docs/`, `fastlane/`), every Monday and by hand. After each such push, check the result (`gh api "repos/{owner}/{repo}/actions/workflows/security.yml/runs?per_page=1"`, then the log of a failed job) and fix every finding right away; the push of the fix still needs the user's ok. "Did not read" in the log means the scan itself is broken: repair it, never remove the check. A false alarm is explained to the user before it is silenced, with the reason next to it (`// nosemgrep: <rule>` in the code, or `.trivyignore`). A release needs no second scan.
- README and its images: show them to the user before pushing. Email addresses and the user's surname are always pixelated in images.
- No phone is connected. Verify as in `.agents/skills/emulator-testing`: unit tests, emulator, then the user tests the downloaded debug build.
- Every debug APK for the user comes with a test plan of at most 6 steps, committed in `docs/test-plans/` (see `.agents/skills/test-plans`).
- Push only after the user's ok, to the current branch. Never force. A push that raises `versionName` makes a release: betas from `feature/development`, full versions from `main` (see `.agents/skills/branches`). Never delete `feature/development`, `main` or a `release/*` branch. Before deleting any branch, list what would go and ask the user whether they are really sure (see `.agents/skills/branches`).
- Never put personal information into the repo (code, skills, commits, issues, comments, docs, images): see `.agents/skills/privacy`.
- Close issues only when the user says so, always with a comment. Exception: the STALE step of `.agents/skills/issue-replies` (no answer for 4 weeks), shown to the user like every reply draft.
- Issue order: safety net, silent failures, cleanup, other bugs, features, umbrella issues last (see `.agents/skills/github-issues`).
- Dependabot: one weekly group PR (`all-updates`). Run the tests, check that nothing proprietary came in, then ask before merging.

## Skills

Read the matching `SKILL.md` **before each of these steps**, not once per session: rules change, and memory of them drifts. In particular, read it again before every debug APK for the user (`release`, `test-plans`), every version bump or push to `feature/development` or `main` (`release`, `branches`), and every README image (`readme-screenshots`).

- `.agents/skills/token-budget`: always.
- `.agents/skills/privacy`: before every commit, issue or comment, and every skill change.
- `.agents/skills/github-issues`: "GitHub issues", "open issues", check or analyse issues, write or edit an issue, a new feature (mockup, issue, debug APK, close after release).
- `.agents/skills/issue-replies`: answer an issue or the open issues ("Ask Claude" from the MCA Issues Tasker task): summary to confirm with OK, guardrails.
- `.agents/skills/release`: debug build, release, version bump.
- `.agents/skills/branches`: which branch gets work, betas and full releases; merging, pushing `main`; before deleting any branch.
- `.agents/skills/test-coverage`: whenever you work on code: add easy tests for nearby untested logic.
- `.agents/skills/duplicate-code`: a cleanup or "duplicate code" request, before adding code that looks like code elsewhere, and in reviews.
- `.agents/skills/emulator-testing`: testing a fix, the "Done when" of an issue.
- `.agents/skills/emulator-parallel`: emulator checks in the background and in parallel, one agent per Android version.
- `.agents/skills/test-plans`: a debug APK for the user, "test plan", what to test.
- `.agents/skills/android-review`: code review, new features, Android version differences.
- `.agents/skills/battery`: battery review ("battery hogs"), and changes to calendar checks, widgets, alarms or background work.
- `.agents/skills/docs-style`: before writing or changing the README, docs/guide pages or in-app help texts (hints, Good to know).
- `.agents/skills/readme-screenshots`: new or changed images for the README.
- `.agents/skills/release-urls`: before every push to `main` (full release): check all URLs.
- `.agents/skills/task-lists`: task list import or export (`.txt` format).
- `.agents/skills/widgets`: before changing a home-screen widget.
