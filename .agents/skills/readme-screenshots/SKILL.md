---
name: readme-screenshots
description: >
  Make README images of Mighty Calendar Alarms that look like the existing ones:
  dark mode, 720x1600, demo data, no personal data. Use for new or changed
  screenshots in docs/screenshots/.
---

# README screenshots

The README images are 720x1600 JPEGs in dark mode with demo data. Show new images to the user before pushing (see `AGENTS.md`).

## Look

- Demo data only: account "Demo", calendars "Personal" and "Work", profiles such as "Alarms" (`^Alarm:`), "Stand-up", "Meetings". No real names, no e-mail addresses (pixelate any that slip in, and the user's surname).
- English (US), dark mode, accent Blue (the release default).
- One idea per image; captions in the README say what to look at.

## Without an emulator: Robolectric

Works in cloud containers too (no KVM needed).

- A screenshot test class with `@GraphicsMode(GraphicsMode.Mode.NATIVE)`, saving only when `-DscreenshotDir` is set (`Assume`), so CI skips it. Example: `SilenceBellScreenshotTest` (`readme*` tests).
- Qualifiers for README images: `@Config(qualifiers = "en-rUS-w360dp-h800dp-night-xhdpi")` gives 720x1600. Order matters: size, then `night`, then density.
- Pass the directory with an init script: `tasks.withType(Test) { systemProperty "screenshotDir", "/tmp/shots" }`, and create the directory first.
- Fake calendars: `CalendarAlarmSyncTest.CALENDARS` (account) and `CALENDAR_NAMES` (display name).
- Host a fragment in an `AppCompatActivity` with `Theme_DeskClock` + `BlueAccentColor`; the DeskClock activity itself fails in Robolectric. Let background work finish (executor + `ShadowLooper.idleMainLooper()`) before drawing.
- `ReadmeScreenshotTest` makes `calendar-tab.jpg` and `editor-calendar.jpg`; `QuietTimeScreenshotTest.readmeQuietTime` makes `quiet-time.jpg`; `TaskListScreenshotTest` makes `task-list-popup.jpg` (`4-popup`) and `task-list-apps-editor.jpg` (`11-apps-editor`). Robolectric can't allow full screen notifications, so drop the red permission warning from the toolbar before drawing.
- Convert to JPEG (quality 85) into `docs/screenshots/<topic>.jpg`, and look at every image before using it.

Robolectric shows no status bar or navigation bar. For whole-screen shots with them (as most older images have), use the emulator (`.agents/skills/emulator-testing`, `wm size 720x1600`, density 280, SystemUI demo mode).
