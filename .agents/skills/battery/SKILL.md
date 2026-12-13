---
name: battery
description: >
  Find and fix battery hogs in Mighty Calendar Alarms without losing any
  function: what never changes (intervals, expedited sync, features), the
  patterns that waste battery, and how to check a fix. Use for a battery
  review, a "battery hogs" check, and for any change to calendar checks,
  widgets, alarms or background work.
---

# Battery hogs

## Never

- Never lengthen a sync or check interval, and never drop `SYNC_EXTRAS_EXPEDITED`: short, near-immediate calendar checks are the point of the app.
- Never remove or weaken a feature to save battery. Functionality before battery: make each cycle **cheap**, not rarer.
- Never weaken the force-stop protection (#23) or the alarm's own wake lock.

## What to look for

Each point: the pattern, then the issue where it was found.

1. **One refresh per item instead of one per burst.** A loop (calendar check, restore, profile edit) that calls `updateNextAlarm` or a widget refresh for every alarm it sets. Pass "no refresh" inside the loop, refresh once at the end, and debounce delayed posts (`removeCallbacks` before `postDelayed`). (#86)
2. **The same result computed again and again.** `getNextRingingAlarm`, `CalendarAlarmInfo.forAlarm`, profile lists or events looked up several times in one widget round or per orientation. Compute once per round and pass it down; look up rows in one query, not one per instance. (#87)
3. **Work on every process start.** The process starts many times a day (workers, calendar triggers, widget broadcasts). Anything in `DeskClockApplication` or a static `start()` must first check whether it is needed (e.g. `PendingIntent` with `FLAG_NO_CREATE` to see whether Android dropped the alarms), not re-set all alarms or refresh widgets every time. (#88)
4. **Sticky broadcasts and "first value differs".** A receiver for a sticky broadcast fires at once on registration; a "last shown" value that starts empty makes the first check always count as a change. Skip `isInitialStickyBroadcast()`, keep the last value across process starts, react only to real changes. (#89)
5. **Reads nobody needs.** Projections with `DESCRIPTION` or other large columns when no profile uses them; attendee or room queries before a cheaper check (the title) has already decided; the calendar list read once per profile instead of once per check. (#90)
6. **Needless exact wakes.** `setExactAndAllowWhileIdle` or `setAlarmClock` for something that may not exist (a widget that is not on the home screen, a notification that is not showing). Schedule only while it is needed, cancel otherwise, re-plan when it appears. (#91)
7. **Main-thread work.** Database or calendar reads in widget builds or on `getMainThread()` posts. Move them to `AppExecutors.getDiskIO()` as the Today widget does (see `.agents/skills/android-review`).

## How to check

- Read the paths that run often: `CalendarAlarmSync`, `CalendarReader`/`DeviceCalendars`, `AlarmStateManager.updateNextAlarm`, the widget providers, `DeskClockApplication`, receivers registered at start (`NextAlarmWifiRefresher`), `MorningAgenda.schedule`, the Wi-Fi prescan.
- For each: how often does it run a day, how much does one run read or set, and does it repeat work that an earlier step already did?
- Prove the fix with a Robolectric test that **counts** (refreshes, queries, alarms set, a counting fake) before and after, plus a test that the visible result is unchanged.
- Alarms: `ShadowAlarmManager` in tests; on an emulator (`.agents/skills/emulator-testing`) `adb shell dumpsys alarm | grep <package>` for pending wakes, `adb shell dumpsys batterystats --reset` / `--charged <package>` for wake locks.
- Not measured on a phone: say so in the issue ("found in a code review").

## Reporting

One issue per hog, `minor: battery: …`, body as in `.agents/skills/github-issues` (What happens / Expected / Cause / Fix / Done when). The fix keeps every function and the same visible result.
