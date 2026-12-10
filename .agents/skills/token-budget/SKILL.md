---
name: token-budget
description: >
  Work token-efficiently in Mighty Calendar Alarms: search before reading, read
  only the needed lines, trim command output, short answers. A rule for every
  task, not only on request.
---

# Token budget

This applies to every task.

## Reading

- Search first (grep for the id, string or method), then read only the lines around the hit. Read a whole file only when it is short or fully needed.
- Read a file once per task. Note what matters instead of reading it again.
- Never read generated or binary files: build output in `build/` and `app/build/`, `.gradle/`, `*.jar`, `*.apk`, `app/src/main/assets/globe/*.bin`. Files you wrote into `build/` yourself (issue drafts, screenshots) are fine.
- `strings.xml` has thousands of lines: grep the key, never read the file.

## Commands

- Trim output: `gh … --json <fields> -q …`, `| head`, `| tail -30` for Gradle.
- Gradle: `--quiet`. On failure, read only the first error and the report of the failed test.
- Combine independent lookups in one command instead of many small calls.
- Long-running processes (emulator, SDK downloads) in the background; read only the lines needed.
- Gradle only in the foreground, with a `timeout`. A Gradle run in the background (`nohup`, `&`) hangs and blocks the next one: stop it with `./gradlew --stop`.
- Don't poll: no sleep loops, no repeated status calls.

## Answers

- Lead with the result. Short drafts and answers: the user prefers them.
- No restating, no summary of what was just shown.
- Show a long draft once; for a change, show only the changed part.

## Larger work

- Many independent items (issues, files): handle one group at a time and keep only the result in the conversation, not the full content.
