---
name: emulator-testing
description: >
  Verify a fix of Mighty Calendar Alarms: Robolectric unit tests, then real runs
  on headless emulators (Android 8 and 16) with adb for Doze, Wi-Fi, force stop,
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
  "system-images;android-36;default;<abi>"
avdmanager create avd -n mca26 -k "system-images;android-26;default;<abi>"
avdmanager create avd -n mca36 -k "system-images;android-36;default;<abi>"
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

Test on `mca36` and, for version-dependent code, on `mca26`. Afterwards reset `wm size`, `wm density` and `font_scale`, and stop the emulator (`adb emu kill`).

Not yet checked on API 26: the "AndroidWifi" network and `KEYCODE_SLEEP`. Check them on the first run and correct this skill if needed.

## 3. User test on the phone (what the emulator can't show)

OEM battery savers, a real night of Doze, real Wi-Fi networks.

- Build the debug APK and hand it over as in the `release` skill (Debug build). It installs next to the normal app.
- Give the user a test plan, max 6 steps: set up, do, expected, then check Settings → Alarm log.
- Say clearly what stays unverified until the user reports back.
