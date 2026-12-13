---
name: task-lists
description: >
  The .txt format of task lists in Mighty Calendar Alarms (export and
  import): line order, regex line, validation, coupling off after import.
  Read it before changing TaskListImport, the export or their texts.
---

# Task list .txt format

Export (`TaskListImport.toText`) and import (`TaskListImport.parse`) use the same format, so an exported file always imports again.

```
Pre-flight checklist
- Passport
- Tickets
- Weather
  App: org.example.weather
- Wi-Fi
  Shortcut: intent:#Intent;action=android.settings.WIFI_SETTINGS;end
Regex: Flight|Trip
```

- **Title on top**: the first line is the list's name (optional on import; without it the file's name).
- **Tasks**: one per line, a mark (`-`, `*`, `#`, `·`, `•`, `–`) or a number (`1.`, `1)`), then the text. Export writes `- `. Empty lines are skipped.
- **Apps and app shortcuts**: an `App: <package>` or `Shortcut: <intent uri>` line (any case, export indents it by two spaces) right under its task links that task's app or shortcut, at most one per task. Before the first task such a line is the name. Linked files and picked contacts are not in the text: they stay on the phone.
- **`Regex:` is the last line** (any case). Export always writes it. On import it is optional: missing means the default `.*`.
- **Validated as a whole before anything is imported**: a line that is no task, a mark without text, no tasks, more than `TaskLists.MAX_TASKS`, a `Regex:` line that is not last, an invalid regex, an `App:`/`Shortcut:` line without its task (or a second one), or one with no package name / no `intent:` URI refuses the whole file with the line number. Nothing is half imported.
- **Regex coupling is always off after import**, whatever the file says: the user switches it on.
- A change to the format changes both sides, the Good to know and import texts (EN/DE), the README and `TaskListImportTest` together.
