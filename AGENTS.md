# Mighty Calendar Alarms: notes for agents

Android app, FOSS (GPL-3.0). Repo `denisimmoos/mighty-calendar-alarms`, default branch `feature/calendar-only`.

## Environment

Machine-specific settings (SDK location, JDK path, git and gh credentials) belong to the local setup, never to this repo.

- `gh` and `git push` must act as the repo owner. Check with `gh auth status` before writing to GitHub.
- JDK 21 is needed (Robolectric). Check with `java -version`.
- Android SDK: set by `local.properties` (not committed) or `ANDROID_HOME`.
- Tests: `./gradlew :app:testDebugUnitTest`. Debug APK: `./gradlew :app:assembleDebug`.

## Rules

- Work token-efficiently, always: follow `.agents/skills/token-budget`.
- Android 8+ (minSdk 26). One phone per user: no multi-device features.
- FOSS only: no proprietary services, SDKs or Gradle plugins.
- Never overwrite user settings on update.
- No phone is connected. Verify as in `.agents/skills/emulator-testing`: unit tests, emulator, then the user tests the downloaded debug build.
- Push only after the user's ok, to the current branch. Never force.
- Close issues only when the user says so, always with a comment.
- Bug first: when working through issues, suggest fixing bugs before features, and fix very small bugs in the same pass as bigger fixes in the same place (one commit per issue).
- Dependabot: one weekly group PR (`all-updates`). Run the tests, check that nothing proprietary came in, then ask before merging.

## Skills

Read the matching `SKILL.md` before starting:

- `.agents/skills/token-budget`: always.
- `.agents/skills/github-issues`: "GitHub issues", "open issues", check or analyse issues, write or edit an issue.
- `.agents/skills/release`: debug build, release, version bump.
- `.agents/skills/emulator-testing`: testing a fix, the "Done when" of an issue.
- `.agents/skills/android-review`: code review, new features, Android version differences.
