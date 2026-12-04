---
name: android-review
description: >
  Checklist of Android version differences (8 to 16) that break alarms in
  Mighty Calendar Alarms. Use for code reviews, new features and bug causes.
---

# Android review checklist

For each point: does the change touch it, and is it handled on Android 8 and on 16?

- Exact alarms: `SCHEDULE_EXACT_ALARM` can be turned off on 12/12L and is denied by default on 14+ for new installs, unless `USE_EXACT_ALARM` applies. Check `canScheduleExactAlarms` and the `ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED` receiver.
- Doze and App Standby: only `setAlarmClock` / `setExactAndAllowWhileIdle`. No Wi-Fi scans and no network in Doze. Anything that must happen at alarm time happens under the alarm's own wake lock.
- Force stop: all alarms are gone until the app runs again (#23).
- Boot and update: `BOOT_COMPLETED`, `LOCKED_BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`, `TIME_SET`, `TIMEZONE_CHANGED` reschedule everything.
- Background location (10+): Wi-Fi names need "Allow all the time" and location on. Missing means "can't check", not "away".
- Full-screen intent (14+): `USE_FULL_SCREEN_INTENT` can be revoked; fall back to a heads-up notification that still rings.
- Notifications (13+): `POST_NOTIFICATIONS` can be denied; the alarm must still ring.
- Foreground services (14+): type declared (`specialUse`), started only while allowed.
- Large screens (16, targetSdk 36): orientation locks are ignored at a smallest width of 600dp or more.
- Screen off: anything that only runs while a screen is open doesn't run in the background (#8).
- minSdk 26: no code paths for Android 6 and 7 (#20).

## Project rules for every change

- Functionality comes before battery. Never lengthen sync or check intervals and never remove features to save battery: make each cycle cheaper instead.
- Every setting, including each new one, is in the backup and restored on restore.
- All user-facing text in English and German.
- Settings: main menu and submenu entries sorted alphabetically by English title, fixed in XML (German keeps the English order; the permission warning stays on top). A new submenu follows exactly the pattern of the existing ones.
