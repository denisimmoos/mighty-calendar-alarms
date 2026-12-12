# F-Droid

F-Droid ships **only full releases** (tags without a dash, `v1.0.2`, `v1.2.0`), never betas.

`redpantyhose.claude.mightycalendaralarm.yml` is a copy of the metadata file in
[fdroiddata](https://gitlab.com/fdroid/fdroiddata) (`metadata/redpantyhose.claude.mightycalendaralarm.yml`).
F-Droid keeps its own copy; this one is for reference and names the latest full release
(`Builds` with the full commit hash of its tag, as fdroiddata requires; `CurrentVersion`).

- `UpdateCheckMode: Tags ^v[0-9]+\.[0-9]+\.[0-9]+$`: only tags without a dash count, so
  `v1.1.1-beta` is ignored and `v1.2.0` is picked up. With even minor = stable on `main`
  and odd minor = beta on `feature/development` (see `.agents/skills/branches`), only `main`
  releases reach F-Droid.
- `AutoUpdateMode: Version`: F-Droid adds a build for each new full tag by itself.
- Reproducible build: F-Droid builds from source and publishes the APK from the GitHub
  release (`Binaries`) only when its own build matches it. `AllowedAPKSigningKeys` is the
  SHA-256 of the release key, so F-Droid and GitHub APKs install over each other.
- F-Droid reads the literal `versionCode`/`versionName` in `app/build.gradle` at the tag and
  shows `fastlane/metadata/android/<lang>/changelogs/<versionCode>.txt`, so every full
  release needs those changelogs (EN and DE).
