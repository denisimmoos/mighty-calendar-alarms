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
- The user has no cable: publish a temporary GitHub pre-release with only the debug APK attached, for example tag `debug-<short sha>`. Delete it (release and tag) once the user has tested it. Not checked yet: whether the README tag badge (`sort=semver`, with pre-releases) shows such a tag. Check on the first debug build and correct this skill.

## Release

1. Raise `versionName` and `versionCode` in `app/build.gradle`. Both stay literal values (F-Droid reads them). Code = (major*10000 + minor*100 + patch)*100 + stage; stage beta = 30+n, rc = 50+n, final = 90. Example: 0.10.2-beta → 100230. The build stops with the right code if they don't match.
2. `docs/release-notes/v<version>.md`: short, for users, what changed.
3. `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt` and the same in `de-DE` (German). Max 500 characters.
4. One commit, push after ok. `release.yml` sees the new version, runs the tests, builds the signed APK, creates the tag and the release.
5. Check the run: `gh run list --workflow release.yml --limit 1`

## Traps

- A dash in the version (0.10.3-beta) makes a pre-release.
- The GitHub release list can hide new releases. The README badge uses the tag and links to `/tags`. Check with `gh release view v<version>`.
- Never reuse or move an existing tag. A failed release gets a new version.
- Settings, profiles and alarms must survive the update: no destructive database migration, no renamed preference keys without a migration.
- Every new `DATABASE_VERSION` in `ClockDatabaseHelper` comes with a test for its upgrade step (see `CalendarProfileUpgradeTest`, #33).
