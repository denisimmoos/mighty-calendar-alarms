---
name: emulator-parallel
description: >
  Run the emulator checks of Mighty Calendar Alarms in the background and in
  parallel, one agent per Android version, so the conversation stays free:
  ports, the scripts (start, alarm, timer, Settings), the brief for each
  background agent, the report format and the known false alarms. Use when a
  debug APK needs checking on several emulators, or the user asks for
  background or parallel emulator tests.
---

# Emulator checks in the background, in parallel

The emulator set, its setup and what each version is for are in `.agents/skills/emulator-testing`. This skill only runs them: one background agent per emulator, all at once, each writes a report, the main conversation reads the reports.

## Before launching

1. Build the debug APK once (`./gradlew :app:assembleDebug`). All agents test the same file; none of them builds.
2. Pick the emulators: every change `mca36`; code that differs by Android version all five.
3. Check the AVDs exist (`emulator -list-avds`). A missing one: its agent installs the image and creates the AVD first (about 1 GB each, ask the user once).
4. 32 GB RAM carries five emulators at once. With less, run at most three together.

## Ports (fixed, so runs never collide)

| AVD | Android | Port | Serial |
|---|---|---|---|
| `mca26` | 8 | 5560 | `emulator-5560` |
| `mca36` | 16 | 5562 | `emulator-5562` |
| `mca37` | 17 | 5564 | `emulator-5564` |
| `mca31` | 12 | 5566 | `emulator-5566` |
| `mca34` | 14 | 5568 | `emulator-5568` |

## Scripts (`scripts/`, run from the repo root)

Every script reads `ANDROID_SERIAL`; set it before each call, never run `adb` without it while several emulators are up.

- `emu_start.sh <avd> <port>`: headless cold boot (`-no-snapshot`), waits for boot plus 60 s (clock correction, see below).
- `alarm_test.sh <apk>`: installs, `pm clear`, local calendar, profile, event on the next full minute, screen off; prints the alarm state (3 = ringing), the player (`state:started usage=USAGE_ALARM`, on API 26 `usage=4`), how often `AlarmActivity` was started (events log), `TIME_SET` count, app crashes, and saves `build/emu-<api>-alarm.png`.
- `timer_test.sh`: 15 s timer (a plain `am start` first; `run-as` as fallback for API 26, where the shell lacks `SET_ALARM`; API 36/37 refuse `run-as am start`), expires with the screen off; prints how often `ExpiredTimersActivity` was started, the activity on top, the player, app crashes, saves `build/emu-<api>-timer.png`.

Log reads start at a mark (`mark` in `env.sh`), because `logcat -c` fails on API 26. Commands with spaces go to `adb shell` as one quoted string, or the device shell splits them. `started` counts `am_create_activity` (API 26-35) and `wm_create_activity` (API 36+). `crashes` counts only the app's own crashes.
- `settings_test.sh`: Settings opens and closes; prints the activity on top before and after Back, crashes, saves `build/emu-<api>-settings.png`.

`build/` is git-ignored: reports and screenshots never get committed.

## Launch: one background agent per emulator

In Kiro: one `run_workflow` per emulator with `workflowPath: "agent://wf-coder"`, `runLabel: "emulator-check-android<N>"`, `report_path` = the report, and this brief as `prompt` (fill in the brackets). In other tools: one background sub-agent per emulator with the same brief. Launch all of them in the same turn, then keep talking with the user; the runs report back by themselves, don't poll.

```text
Emulator check of Mighty Calendar Alarms on <avd> (Android <N>, API <level>), port <port>.
Repo: <repo root>. APK: <apk path>. Do not build, do not change code, do not commit.
Read .agents/skills/emulator-testing and .agents/skills/emulator-parallel first.
Always export ANDROID_SERIAL=emulator-<port>; never touch another emulator.
1. <If the AVD is missing: install the image and create it as in emulator-testing.>
   .agents/skills/emulator-parallel/scripts/emu_start.sh <avd> <port>
2. alarm_test.sh <apk>: PASS when state 3, player started with USAGE_ALARM (usage=4 on API 26),
   alarm screen started 1, 0 crashes. Rings but no screen: report it as its own finding.
3. timer_test.sh: PASS when ExpiredTimersActivity was started and shows a Stop button, 0 crashes.
4. settings_test.sh: PASS when SettingsActivity was on top and Back left it, 0 crashes.
<Extra checks for this version, e.g. exact-alarm permission denied, full-screen intent denied.>
Look at every screenshot. A FAIL: rerun once; if it holds, collect logcat and dumpsys alarm.
Write build/emu-<level>-report.md (format in the skill), then stop the emulator with
adb -s emulator-<port> emu kill. Reply in one line: PASS/FAIL per check and the report path.
```

## Report format (`build/emu-<level>-report.md`)

```markdown
# Emulator check: <avd> (Android <N>, API <level>), emulator-<port>

APK: <file name>. <Boot and setup notes.>

1. Calendar alarm in background, screen off: PASS|FAIL
   - <script output that proves it, screenshot and what it shows>
2. Expired timer screen: PASS|FAIL
3. Settings opens and closes: PASS|FAIL
<4. Extra checks.>

Not checked: <what this run could not show>.
```

## Afterwards (main conversation)

- Read each report as it arrives; tell the user in a few lines: PASS/FAIL per check, anything odd.
- A real FAIL: fix, new APK, rerun only the affected emulators.
- All in: say which versions passed, then hand over the APK as in `.agents/skills/test-plans`.

## Known false alarms

- Alarm state 4 or 6 right after boot: the emulator's clock correction sent `TIME_SET`, which marks the alarm missed. `emu_start.sh` waits 60 s; if `time set` is above 0, rerun.
- Vibrate only, no player: left-over Global mute from an earlier run. The scripts `pm clear` first.
- Timer opens a chooser: the AOSP clock app also handles `SET_TIMER`; `timer_test.sh` uses `-p <package>`.
- Screen on and unlocked: an expired timer shows only a heads-up notification, no full screen. Normal.
- Android 16+: the one-time "Viewing full screen" system hint can cover the first screenshot; tap "Got it" and take it again.
- Android 8: System UI crashes (`NavigationBarFragment` NPE) come after a full-screen activity covers the lock screen; they are the image's, not the app's, and they don't stop the screen from opening. `settings_test.sh` closes the leftover dialog first.
- Android 8, known app bug (not a test problem): a calendar alarm rings with the screen off but its screen does not open, also in v1.7.2-beta. The "Alarm check" foreground notice and the firing notification share one id, and Android 8 sends a full-screen intent only for a new notification, not an update.
- `AudioHardening ... would be muted` in the log on 36/37: log only, as long as the player says `USAGE_ALARM`.
- Turning off automatic time on `mca26` hangs the alarm script: leave it on.
