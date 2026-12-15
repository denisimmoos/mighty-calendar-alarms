---
name: duplicate-code
description: >
  Find copied code in Mighty Calendar Alarms and remove it without changing
  behaviour, and avoid new copies: the duplicate scripts, what may stay copied,
  pinning test first, where a shared helper goes, and the traps of scripted
  edits. Use for a cleanup or "duplicate code" request, before adding code that
  looks like code elsewhere, and in reviews.
---

# Duplicate code

One copy per behaviour: a fix then lands once and can't be missed in a forgotten copy.

## Avoid new copies

Before writing code that looks like code elsewhere (a second dialog, screen, widget or row of the same kind), search for the first one and use or extend its helper. Existing shared places:

- Settings: `settings/ScreenFragment` (`registerFontPicker`, `registerImagePicker`), `settings/PreferenceDialogs`, `settings/PressableRow`, `settings/WidgetCornerRadiusRows`.
- Duration dialogs: `dialogfragment/DurationFields` (focus, keyboard, cleanup, text watcher), `dialogfragment/MinutesSecondsFields` (0–60 min, 0–59 s, the 60-minute rule).
- Timer rows: `timer/BaseTimerItem` (`initRow`, `bindShared`).
- Ringing screens and previews: `utils/RingtoneLine`, `alarms/AlarmScreenLook`, `timer/ExpiredTimerLook`, `utils/AlarmUtils.showOverLockScreen`.
- Screen animations: `utils/ScreenTransitions`.

## Find

From the repo root:

- `python3 .agents/skills/duplicate-code/scripts/dups.py`: every file pair with 10+ equal lines. The count sums all blocks of a pair, so it can be scattered.
- `python3 .agents/skills/duplicate-code/scripts/dupranges.py <a.java> <b.java>`: each block of one pair with its line ranges (paths relative to `app/src/main/java/com/best/deskclock/`).

## May stay copied

- The ringing code: `AlarmService`/`TimerService`, `AlarmKlaxon`/`TimerKlaxon`. A shared bug there silences alarms and timers at once.
- Copies inside one file of inherited code (`TimezoneGlobeView`, `provider/Alarm`, `AlarmNotifications`, `TimerDAO`) unless a task touches them.
- Boilerplate under 10 lines, and copies that only look alike but follow different rules.

## Remove a copy

1. Pinning test first, committed alone (`Tests: <class> <what>`). It checks what the user sees or gets (visibility, texts, colours, results, window flags) on every copy, and passes on the old code. A test changed after the refactor must pass on the old code again (`git stash push -- app/src/main/java`, run it, `git stash pop`).
2. Then the helper, in the package of the code it serves; one commit `Refs #N: <what moved>`. Only move code: no change to texts, keys, values, intervals or order of visible effects. Each screen keeps its own titles, limits and button actions.
3. Delete what got unused: imports, fields, wrappers. A wrapper that only calls the helper is a copy too.
4. Run the tests of the touched packages and `:app:lintRelease`, then the scripts: the pair must be gone.

## Traps

- Scripted multi-file edits (Python regex): assert one match per file, and write nothing if any match fails. Check `git diff --stat` for sizes you did not expect.
- A local variable used again below the block: keep the local, replace only the block.
- A method reference in an inner class (listener, watcher): `Outer.this::method`, not `this::method`.
- `R` or a helper import may be missing in another package: compile before the tests.
- An interrupted command may have done half of its edits: check the files before running it again.
- Robolectric has no default alarm sound: `RingtoneManager.getRingtone(...)` returns null there.
- Close test activities as Android does (`pause().stop().destroy()`), or loops that onPause stops keep running.
- zsh does not split `$var` into words: pass two paths as two arguments, not one quoted variable.
