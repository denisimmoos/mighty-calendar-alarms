# Mighty Calendar Alarms: notes for agents

Android app, FOSS (GPL-3.0). Repo `denisimmoos/mighty-calendar-alarms`, default branch `feature/development` (betas, always kept), `main` for full releases (see `.agents/skills/branches`). App ID `redpantyhose.claude.mightycalendaralarm`, debug `….debug`.

## Environment

Machine-specific settings (SDK location, JDK path, git and gh credentials) belong to the local setup, never to this repo.

- `gh` and `git push` must act as the repo owner. Check with `gh auth status` before writing to GitHub (in Claude cloud sessions it can misreport; there only `gh api` REST works, see `.agents/skills/github-issues`).
- JDK 21 is needed (Robolectric). Check with `java -version`.
- Android SDK: set by `local.properties` (not committed) or `ANDROID_HOME`.
- Tests: `./gradlew :app:testDebugUnitTest --tests '<pattern>'` for the tests you touch; the full suite runs on GitHub (`tests.yml`, push the branch). Debug APK: `./gradlew :app:assembleDebug`.

## Rules

- Work token-efficiently, always: follow `.agents/skills/token-budget`.
- Android 8+ (minSdk 26). One phone per user: no multi-device features.
- FOSS only: no proprietary services, SDKs or Gradle plugins.
- Never overwrite user settings on update.
- Every setting, including each new one, is in the backup and restored on restore.
- All user-facing text in English and German.
- Every new `DATABASE_VERSION` comes with a test of its upgrade step (`CalendarProfileUpgradeTest`).
- Functionality before battery: never lengthen sync or check intervals, never remove features.
- README and its images: show them to the user before pushing. Email addresses and the user's surname are always pixelated in images.
- No phone is connected. Verify as in `.agents/skills/emulator-testing`: unit tests, emulator, then the user tests the downloaded debug build.
- Every debug APK for the user comes with a test plan of at most 6 steps, committed in `docs/test-plans/` (see `.agents/skills/test-plans`).
- Push only after the user's ok, to the current branch. Never force. A push that raises `versionName` makes a release: betas from `feature/development`, full versions from `main` (see `.agents/skills/branches`). Never delete `feature/development`.
- Close issues only when the user says so, always with a comment.
- Issue order: safety net, silent failures, cleanup, other bugs, features, umbrella issues last (see `.agents/skills/github-issues`).
- Dependabot: one weekly group PR (`all-updates`). Run the tests, check that nothing proprietary came in, then ask before merging.

## Skills

Read the matching `SKILL.md` before starting:

- `.agents/skills/token-budget`: always.
- `.agents/skills/github-issues`: "GitHub issues", "open issues", check or analyse issues, write or edit an issue.
- `.agents/skills/release`: debug build, release, version bump.
- `.agents/skills/branches`: which branch gets work, betas and full releases; merging, pushing `main`.
- `.agents/skills/emulator-testing`: testing a fix, the "Done when" of an issue.
- `.agents/skills/test-plans`: a debug APK for the user, "test plan", what to test.
- `.agents/skills/android-review`: code review, new features, Android version differences.
