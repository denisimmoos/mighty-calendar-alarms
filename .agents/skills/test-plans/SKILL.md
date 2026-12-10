---
name: test-plans
description: >
  Every debug APK handed to the user for a phone test comes with a short test
  plan, committed under docs/test-plans/. Use when building a debug APK for the
  user, or when the user asks what to test.
---

# Test plans for debug builds

No phone is connected, so the user's phone test is the last check (see `.agents/skills/emulator-testing`). A test plan makes that test quick and repeatable.

## When

Every time a debug APK goes to the user. Not for releases: a release only ships what a tested debug build already had.

## The plan

- File: `docs/test-plans/YYYY-MM-DD-<topic>.md`, one per debug build. A second build of the same work updates its plan.
- Title: what the build contains and the APK name (the commit hash may be left as `*`).
- At most 6 numbered steps, in the order the user can do them. Each step: the issue numbers in bold, the exact actions (screen, setting, button names as the app shows them), and what the user should see.
- Cover each changed issue at least once; group small ones. Name anything that needs a real event or waiting time ("an event that starts in 2 min").
- Say whether the APK installs over the existing debug app and keeps the data.
- Name which app to test: the debug app ("MCA Debug" icon, widgets under "MCA debug"), never the normal app. It has its own data and history, so alarms the normal app rang don't show up in it.

## Delivery

- Commit the plan with the work, in the same push (it never needs its own release).
- Also put a copy next to the APK the user downloads, and link it when handing over the APK.
- After the user's phone test, note in the plan's commit or the issue comment what was confirmed; failed steps become fixes before the merge.
