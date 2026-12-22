---
name: android-review
description: >
  Checklist of Android version differences (8 to 16) that break alarms in
  Mighty Calendar Alarms. Use for code reviews, new features and bug causes.
---

# Android review checklist

For each point: does the change touch it, and is it handled on Android 8, 12, 14 and 16 (and 17 for background audio)?

- Exact alarms: `SCHEDULE_EXACT_ALARM` can be turned off on 12/12L and is denied by default on 14+ for new installs, unless `USE_EXACT_ALARM` applies. Check `canScheduleExactAlarms` and the `ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED` receiver.
- Doze and App Standby: only `setAlarmClock` / `setExactAndAllowWhileIdle`. No Wi-Fi scans and no network in Doze. Anything that must happen at alarm time happens under the alarm's own wake lock.
- Force stop: all alarms are gone until the app runs again (#23).
- Boot and update: `BOOT_COMPLETED`, `LOCKED_BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`, `TIME_SET`, `TIMEZONE_CHANGED` reschedule everything.
- Background location (10+): Wi-Fi names need "Allow all the time" and location on. Missing means "can't check", not "away".
- Wi-Fi "near" = connected or seen in range within the time set in Settings > Wi-Fi (default 30 min, remembered across scans). `startScan` needs `CHANGE_WIFI_STATE` (Robolectric does not enforce it; a test checks the manifest), and in the background Android allows about one scan per 30 min: don't waste it. Connected to one network says nothing about another ("Home" can be in range while connected to "Home2"). No recent scan: ask for one and wait up to 8 s off the main thread under the alarm's wake lock; still unknown means ring and log it.
- Per-ring decisions (Wi-Fi condition, quiet Wi-Fi, bell) are made when each alarm starts, for all four ring times (before start, start, before end, end) and every snooze. A snoozed alarm always rings again; only the first ring checks "Only ring near".
- Full-screen intent (14+): `USE_FULL_SCREEN_INTENT` can be revoked; fall back to a heads-up notification that still rings.
- Notifications (13+): `POST_NOTIFICATIONS` can be denied; the alarm must still ring.
- Foreground services (14+): type declared (`specialUse`), started only while allowed.
- Large screens (since 16, current target 37): orientation locks are ignored at a smallest width of 600dp or more.
- Screen off: anything that only runs while a screen is open doesn't run in the background (#8).
- The moment an alarm rings: `setAlarmClock` with a `PendingIntent.getForegroundService` for `AlarmService`. A plain service start was refused with battery optimization on ("Background start not allowed"), and `setExactAndAllowWhileIdle` allows the foreground start only in Doze (awake: `ForegroundServiceStartNotAllowedException`, crash, silent alarm). Every `startForeground` from the background is in a try/catch with a fallback.
- Background audio (17+, target 37): in the background only `USAGE_ALARM` may play and change its volume (with the exact alarm permission). No media playback, no `STREAM_MUSIC` volume changes, no other focus usage outside a visible activity; they fail silently.
- Widgets (target 37): a `RemoteViews` update over the bitmap budget throws. Keep widget bitmaps small.
- minSdk 26: no code paths for Android 6 and 7 (#20).
- Exported components: a widget provider must be exported, so any app can send it any action. Custom actions (a widget button) go to a receiver with `android:exported="false"`.

## Code structure (#57)

- A bug fix comes with a test of the path it broke.
- A new feature gets its own class when it has its own job (screen, receiver, data or rules) and would otherwise make a large class grow noticeably (`AlarmSeries`, `AlarmStateManager`, `CalendarProfileEditActivity`, `CalendarAlarmSync`, `DeskClock`, `SettingsDAO`, `CalendarAlarmLog`). A small addition that belongs to an existing class stays there.
- A large class is split only when an issue touches it: a pure move without behaviour change, tests before and after. The split plan is in #57.
- A broad catch (`Exception`, `Throwable`, `RuntimeException`) on a user-visible action reports the failure: toast, notification or alarm log entry, not only the log file.
- Methods that read the database or the calendar say in their comment that they run off the main thread; main-thread callers are fixed.
- Fully qualified class names inside code are replaced by imports when a file is touched.

## Project rules

The project rules in `AGENTS.md` apply to every change (backup, EN/DE, battery, settings order, database upgrades).
