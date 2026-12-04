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
  - In a Claude project thread: copy it to `/mnt/project-files/calendar-alert/` as `MightyCalendarAlarms_<versionName>-debug-<short sha>.apk` and attach it to the reply.
  - Locally: give the user the path.
- The debug build uses the committed `app/debug.keystore`, so every debug build installs over the previous one.

## Release

1. Raise `versionName` and `versionCode` in `app/build.gradle`. Both stay literal values (F-Droid reads them). Code = (major*10000 + minor*100 + patch)*100 + stage; stage beta = 30+n, rc = 50+n, final = 90. Example: 0.10.2-beta → 100230. The build stops with the right code if they don't match.
2. `docs/release-notes/v<version>.md`: short, for users, what changed.
3. `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt` and the same in `de-DE` (German). Max 500 characters.
4. One commit, push after ok, to the release branch (see Branches). `release.yml` sees the new version, runs the tests, builds the signed APK, creates the tag and the release.
5. Check the run: `gh run list --workflow release.yml --limit 1` (REST: `gh api 'repos/denisimmoos/mighty-calendar-alarms/actions/workflows/release.yml/runs?per_page=1'`).
6. Deliver only the release APK (`MightyCalendarAlarms-v<version>.apk` from the release), no debug APK.

## Branches

- Today: `feature/calendar-only` is the default branch and the only branch `release.yml` releases from.
- Planned (not set up yet; the user switches the default branch on GitHub): `main` gets major releases only, starting with v1.0.0 "First Light"; `minors`, branched from `main`, gets all other work and the beta/minor releases. `release.yml` must then run on `main` and `minors`.
- A major release (minors merged into main) gets a codename and a real classic haiku, credited, on top of its release notes (v1.0.0: Issa, "yuki tokete"). Never invent a haiku. Betas and minor releases get no haiku.

## Traps

- A dash in the version (0.10.3-beta) makes a pre-release.
- The GitHub release list can hide new releases. The README badge uses the tag and links to `/tags`. Check with `gh release view v<version>`.
- Never reuse or move an existing tag. A failed release gets a new version.
- A run that fails with HTTP 429 from Maven Central (Tests and Release at once), or on the flaky `CalendarAlarmReproTest.deleteButtonDeletesTheProfileAndItsAlarms`, is rerun: `gh run rerun <id> --failed` (REST: `gh api -X POST repos/denisimmoos/mighty-calendar-alarms/actions/runs/<id>/rerun-failed-jobs`). Never skip the test.
- Every setting, including each new one, must be in the backup and come back on restore. A new setting without backup is a bug.
- Settings, profiles and alarms must survive the update: no destructive database migration, no renamed preference keys without a migration.
- Every new `DATABASE_VERSION` in `ClockDatabaseHelper` comes with a test for its upgrade step (see `CalendarProfileUpgradeTest`, #33).
