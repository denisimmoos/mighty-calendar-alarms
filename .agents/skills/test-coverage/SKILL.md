---
name: test-coverage
description: >
  While working on Mighty Calendar Alarms, add a test whenever it is cheap and
  closes a real gap: logic that decides whether an alarm rings, a signal
  sounds or data survives. What counts as easy, what to skip, how to measure
  coverage and how to commit it.
---

# Test coverage on the way

Whenever you touch or read code for a task and notice untested logic nearby, add a test for it if it is easy. Coverage grows with the normal work, not in big separate projects.

## Easy (do it)

All of these hold:
- Logic, not layout: decisions, calculations, parsing, states (for example alarm times, Wi-Fi rules, backup names, upgrade steps).
- One test file, or a few cases added to an existing one.
- Existing helpers or fakes can be reused (see `app/src/test`, for example `AlarmServiceFireTest`, `FakeDocumentsProvider`).
- No change to app code, or at most making a method package-private with `@VisibleForTesting`.
- It fits in the task's budget: roughly up to 30 minutes, without long debugging of the test setup.

Priority: alarm ringing and rescheduling > timer signals > backup and restore > calendar sync > widgets > everything else.

## Not easy (skip, note it instead)

- UI-only code: settings screens, dialogs, widget layouts, the globe.
- Tests that only call code to raise the number without checking behaviour.
- Anything that needs a real device or a large new fake. Write it down as a point in #59 (missing tests) instead.

## How

1. Write the test so it checks behaviour: it must fail if the logic breaks. For a bug fix, run it once against the old code: it must fail there.
   - Never let a test depend on app-wide state that another test may change (WorkManager started or not, static fields, shared preferences left over). Make the failure the test needs happen on purpose, for example through a replaceable call (`DeskClockApplication.sScheduleBackup`), and restore it in `finally`. Then run the test class together with the full suite once, not only alone.
2. Measure only if useful: run with `-Pcoverage` and read `app/build/reports/coverage/test/debug/report.xml` (per-class LINE counters, never the HTML). If the build has no `-Pcoverage` switch yet, take the setup from the branch `feature/coverage` temporarily and never commit it.
3. Run only the tests you touched; CI runs the full suite.
4. Commit tests separately from fixes: one commit per test file, `Tests: <class> <what>`, body `Refs #59` (or the issue it belongs to).

## A test finds a bug

Don't fix it silently inside the test commit. Tell the user what is wrong, where, and which test shows it, and suggest an issue (`.agents/skills/github-issues`). Fix it only after the user's ok, in its own commit.
