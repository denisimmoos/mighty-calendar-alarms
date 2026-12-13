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
Regex: Flight|Trip
```

- **Title on top**: the first line is the list's name (optional on import; without it the file's name).
- **Tasks**: one per line, a mark (`-`, `*`, `#`, `·`, `•`, `–`) or a number (`1.`, `1)`), then the text. Export writes `- `. Empty lines are skipped.
- **`Regex:` is the last line** (any case). Export always writes it. On import it is optional: missing means the default `.*`.
- **Validated as a whole before anything is imported**: a line that is no task, a mark without text, no tasks, more than `TaskLists.MAX_TASKS`, a `Regex:` line that is not last, or an invalid regex refuses the whole file with the line number. Nothing is half imported.
- **Regex coupling is always off after import**, whatever the file says: the user switches it on.
- A change to the format changes both sides, the Good to know and import texts (EN/DE), the README and `TaskListImportTest` together.
