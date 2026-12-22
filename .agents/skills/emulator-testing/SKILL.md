---
name: emulator-testing
description: >
  Verify a fix of Mighty Calendar Alarms: Robolectric unit tests, then real runs
  on headless emulators (Android 8, 12, 14, 16 and 17) with adb for Doze, Wi-Fi, force stop,
  orientation and screen size, then the user tests the downloaded debug build
  on the phone. No phone is connected.
---

# Verify: tests, emulator, user

Say for each fix which layers were done.

## 1. Unit tests (always)

- Locally run only the tests you wrote or that failed: `./gradlew :app:testDebugUnitTest --tests '<class or pattern>'` (JDK 21, Robolectric).
- The full suite runs on GitHub, not locally: push the branch and read its check runs (`tests.yml`). The release workflow runs it again.
- Write a test that fails before the fix and passes after it. Style: `app/src/test/java/com/best/deskclock/mighty/calendar/CalendarAlarmReproTest.java`.

## 2. Emulator (behaviour on a real Android)

Only on a machine with hardware acceleration (KVM, or a Mac/PC with the emulator's hypervisor). Cloud containers have none: there the emulator is too slow to be useful, so skip this layer and say so. One-time setup, ask the user first (about 3 GB). `sdkmanager`, `avdmanager`, `emulator` and `adb` come from the Android SDK of this machine. `<abi>` is the host's: `arm64-v8a` on ARM, `x86_64` on Intel/AMD.

```sh
sdkmanager "emulator" "platform-tools" \
  "system-images;android-26;default;<abi>" \
  "system-images;android-31;default;<abi>" \
  "system-images;android-34;default;<abi>" \
  "system-images;android-36;default;<abi>"
for v in 26 31 34 36; do avdmanager create avd -n mca$v -k "system-images;android-$v;default;<abi>"; done
```

Default images: AOSP without Google services, which matches a FOSS app.

Run headless, in the background (the output is long):

```sh
emulator -avd mca36 -no-window -no-audio -no-boot-anim &
adb wait-for-device; adb shell getprop sys.boot_completed   # 1 = ready
adb install -r app/build/outputs/apk/debug/*.apk
```

Useful adb commands:

- Doze: `adb shell dumpsys deviceidle force-idle` / `unforce`
- Screen off: `adb shell input keyevent KEYCODE_SLEEP`
- Force stop: `adb shell am force-stop redpantyhose.claude.mightycalendaralarm.debug`
- Wi-Fi: the emulator's network is "AndroidWifi"; `adb shell svc wifi disable` / `enable`
- Small screen (360x640 dp): `adb shell wm size 720x1280 && adb shell wm density 320`
- Large font: `adb shell settings put system font_scale 1.3`
- Sideways: `adb shell settings put system accelerometer_rotation 0 && adb shell settings put system user_rotation 1`
- Screenshot: `adb exec-out screencap -p > build/shot.png`, then look at it
- Log: `adb logcat -d -s AlarmStateManager CalendarWifiGate CalendarWifiPrescan | tail -50`
- Planned alarms: `adb shell dumpsys alarm | grep -A3 redpantyhose.claude.mightycalendaralarm.debug`

Which emulator for what (Android 17 is `mca37`, `system-images;android-37.0;default;<abi>`):

| AVD | Android | Why it is in the set |
|---|---|---|
| `mca26` | 8 | minSdk: oldest APIs, no exact-alarm permission |
| `mca31` | 12 | exact alarms become a permission; foreground-service starts from the background restricted; widgets round their corners |
| `mca34` | 14 | exact alarms off by default for new installs; full-screen intent can be revoked; foreground-service types |
| `mca36` | 16 | edge to edge; large screens ignore orientation locks |
| `mca37` | 17 | current target: background audio only `USAGE_ALARM` |

Every change: `mca36`. Version-dependent code: all five. Several emulators run at once (32 GB RAM is enough for five): give each its own port (`emulator -avd mca31 -port 5566 …`) and its serial (`export ANDROID_SERIAL=emulator-5566`) before every `adb` call, so the scripts of `.agents/skills/emulator-parallel` and `adb` reach the right one; never `adb emu kill` without `-s`. Long checks run in the background, one agent per emulator, so the conversation stays free: `.agents/skills/emulator-parallel` (ports, scripts, brief, report). Wait 60 s after `sys.boot_completed`: the emulator corrects its clock after boot, and the `TIME_SET` marks a pending alarm missed (state 6 or 4), which is not an app bug. `pm clear` the debug app before each check: left-over test data (a Global mute) makes an alarm vibrate only. Afterwards reset `wm size`, `wm density` and `font_scale`, and stop the emulator (`adb emu kill`).

A calendar alarm in the background without the UI, the test that found three silent-alarm bugs:

- Local calendar: `content insert --uri 'content://com.android.calendar/calendars?caller_is_syncadapter=true&account_name=Test&account_type=LOCAL'` with `account_name`, `account_type`, `name`, `calendar_displayName`, `calendar_access_level:i:700`, `ownerAccount`, `visible:i:1`, `sync_events:i:1`.
- Profile: the database is in device-protected storage, `run-as <pkg> sqlite3 /data/user_de/0/<pkg>/databases/alarms.db "insert into calendar_profiles (name, enabled, calendar_id, calendar_name, title_regex, ring_at_start, snooze_duration, auto_silence_duration) values (...)"`; `auto_silence_duration` is in seconds.
- Event on a full minute (titles without `:`, `content insert` splits at it), then `am start -n <pkg>/com.best.deskclock.DeskClock` to check at once (`monkey` doesn't start it on 37), then `KEYCODE_HOME`, `KEYCODE_SLEEP`, wait.
- Ringing: `alarm_instances.alarm_state` 3 (FIRED); `dumpsys audio` lists a `MediaPlayer` of the app's uid (`appId` on 26/36, `userId` on 37) with `state:started usage=USAGE_ALARM`; `logcat` has no `FATAL EXCEPTION`, no `Background start not allowed`.
- The emulators have battery optimization on for the app: that is the case to test. `dumpsys deviceidle whitelist +<pkg>` turns it off.
- Bluetooth and headphones can't be tested on the emulator.

On API 26 `KEYCODE_SLEEP` works (`mWakefulness=Asleep`); `logcat -c` fails, read from a time mark instead; the clock can stay at 1970 without network time. Not yet checked on API 26: the "AndroidWifi" network.

## 3. User test on the phone (what the emulator can't show)

OEM battery savers, a real night of Doze, real Wi-Fi networks.

- Build the debug APK and hand it over as in the `release` skill (Debug build). It installs next to the normal app.
- Give the user a test plan as in `.agents/skills/test-plans`.
- Say clearly what stays unverified until the user reports back.
