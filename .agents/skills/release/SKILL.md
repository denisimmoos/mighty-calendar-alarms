---
name: release
description: >
  Build a debug APK for the user's phone or publish a release of Mighty
  Calendar Alarms: version scheme, release notes, fastlane changelogs,
  release.yml, and the known traps.
---

# Debug build or release

Ask the user which one. Never release without an explicit ok.

## Debug build

- `./gradlew :app:assembleDebug` → `app/build/outputs/apk/debug/`
- It installs next to the normal app (applicationId `.debug`), so the settings of the normal app stay untouched.
- The user has no cable. Hand over the file, never a GitHub release or tag (a tag would show in the README badge, and cloud sessions can't push or delete tags):
  - In a Claude project thread: copy it to the project's shared files folder as `MCA-debug-<topic>-<short sha>.apk` (for example `MCA-debug-v1.1-features-8d38a3a.apk`) and attach it to the reply, with its test plan (`.agents/skills/test-plans`).
  - Locally: give the user the path.
- The debug build uses the committed `app/debug.keystore`, so every debug build installs over the previous one.

## Release

0. Review and clean up first, every time: read the whole diff since the last release and
   - review it for bugs and inconsistencies (texts EN/DE, settings, backup, the checklist in `.agents/skills/android-review`) and fix them;
   - fix messy code (dead code, duplicates, unclear names, stale comments, leftovers from earlier attempts);
   - write tests for the changed logic (`.agents/skills/test-coverage`);
   - then run the **full** unit suite (`./gradlew :app:testDebugUnitTest`, about 5 min) and `:app:lintRelease` locally, also for a small release. CI fails on lint errors. A test that passes alone can fail in the full run, because tests share app-wide state (1.7.4-beta: a test relied on WorkManager not being started; an earlier test started it, and the release failed on CI).
   - Check the release build itself: `./gradlew :app:assembleRelease` (unsigned without the keystore), install it on `mca36` (`adb install -r app/build/outputs/apk/release/*.apk`, uninstall the release app first if the signature differs), open it and let one alarm ring. R8 shrinks only the release build; a missing keep rule in `app/proguard-rules.pro` crashed the release app at launch (2026-11-28) while every debug check passed.
   - When the user asks for it, also test on Android 8, 12, 14, 16 and 17 (emulators `mca26`, `mca31`, `mca34`, `mca36`, `mca37` of `.agents/skills/emulator-testing`; in the cloud, Robolectric with `@Config(sdk = …)` and say that no emulator ran).
1. Raise `versionName` and `versionCode` in `app/build.gradle`. Both stay literal values (F-Droid reads them). Code = (major*10000 + minor*100 + patch)*100 + stage; stage beta = 30+n, rc = 50+n, final = 90. Examples: 1.1.0-beta → 1010030, 1.2.0 → 1020090. Which minor (even stable, odd pre-release) comes from `.agents/skills/branches`. The build stops with the right code if they don't match.
2. `docs/release-notes/v<version>.md`: short, for users, what changed.
3. `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt` and the same in `de-DE` (German). Max 500 characters.
4. Add the new version on top of the **App version** dropdown in `.github/ISSUE_TEMPLATE/bug_report.yml` and `feature_request.yml` (same list in both; check the YAML parses, a broken form disappears without an error).
5. One commit, push after ok, to the release branch (see Branches). `tests.yml` tests the commit; when it is green on `feature/development` or `main`, it starts `release.yml`, which sees the new version, builds the signed APK (no second test run), creates the tag and the release. A red Tests run means no release: fix, push again.
6. Check the run: `gh run list --workflow release.yml --limit 1` (REST: `gh api 'repos/{owner}/{repo}/actions/workflows/release.yml/runs?per_page=1'`).
7. Never upload R8's `mapping.txt`, neither to a release (beta or full) nor anywhere else; a release carries only its APK. For a stack trace from a user's release app: build the release at its tag locally (`git checkout v<version>`, `./gradlew :app:assembleRelease`), then `retrace` from the Android SDK (`cmdline-tools/latest/bin/retrace app/build/outputs/mapping/release/mapping.txt trace.txt`) turns it back into real class names and lines.
8. Deliver only the release APK (`MightyCalendarAlarms-v<version>.apk` from the release), no debug APK.

## Branches

Which branch, which version number, the haiku for full releases: `.agents/skills/branches`.

## Traps

- A dash in the version (0.10.3-beta) makes a pre-release.
- The GitHub release list can hide new releases. The README's release badge links to `releases/latest` (full releases), the beta badge to `/tags`. Check with `gh release view v<version>`.
- Never reuse or move an existing tag. A failed release gets a new version.
- Every Robolectric test runs with `TestDeskClockApplication` (`app/src/test/resources/robolectric.properties`): it waits for the app's executors after each test. A new app-wide executor or background thread must be added there, or its work leaks into the next test (random NullPointerException in `addProfile`/`addAlarm`, wrong counts).
- A run that fails with HTTP 429 from Maven Central, or on a test that passes on rerun, is rerun: `gh run rerun <id> --failed` (REST: `gh api -X POST repos/{owner}/{repo}/actions/runs/<id>/rerun-failed-jobs`). Never skip the test.
- In scripts that read `gh` output (waiting for a run or release): `gh` can add a "Working..." line to its output. Add `2>/dev/null | grep -v Working` before testing the output for non-empty, or a script takes it for a failure or a result. Run the script's check once by hand before leaving it in the background.
- Cloud sessions can't create or edit GitHub release pages (HTTP 403). The text comes from `docs/release-notes/`; for a change after the release, give the user the text to paste into the release on GitHub.
- The project rules in `AGENTS.md` (backup, database upgrades, settings surviving updates) apply to every release.
