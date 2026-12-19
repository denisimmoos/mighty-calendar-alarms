# Task lists in depth

[← Back to the README](../../README.md#task-lists)

A task list is a checklist that pops up when an alarm rings. **OK** works once every task is ticked. **X** closes it. An unfinished list comes back every few minutes, until it is done.

<img src="../screenshots/task-list-popup.jpg" width="240" alt="Task list pop-up" /> <img src="../screenshots/task-list-apps-editor.jpg" width="240" alt="Task list editor with apps" />

## What a task can hold

**Links**\
Web links, email addresses and phone numbers in a task can be tapped in the pop-up. A number opens the dialer. Nothing is called by itself.

**Add contact**\
Picks a contact and makes a task of its name and number. In the pop-up, round buttons call, text or write an email.

**Clip**\
Links a file to a task, up to 25 MB. The app keeps a copy on this phone, so the file always opens.

**Add app or shortcut**\
Links an app, or one spot in an app, to a task. It opens only when you tap it in the pop-up.

## Which list pops up

The first match wins:

1. The alarm's own list. Long press an upcoming alarm to set it.
2. The profile's list.
3. The highest list in **Settings > Task lists** whose regex matches the title.

Regex coupling is off by default. Switch it on in the list editor.

## Text format

Export writes this form. Import reads it.

```text
Pre-flight checklist
- Passport
- Boarding pass
- Weather at the destination
  App: org.example.weather
- Wi-Fi off
  Shortcut: intent:#Intent;action=android.settings.WIFI_SETTINGS;end
Regex: Flight|Trip
```

- The first line is the name. It is optional.
- Each task starts with `-`. Import also takes `*`, `•` or `1.`.
- `App:` or `Shortcut:` goes on an indented line under its task.
- `Regex:` is optional. It must be the last line.

The whole file is checked first. A wrong line refuses the file and names the line. Files and contacts are not in the text. Contacts stay in the app and in the backup.

## Backups and linked files

**Backup**\
Holds every task list and each file's link. The linked files themselves stay on this phone.

**Restore**\
Takes each file again from where you picked it, if it is still there. Otherwise the task says "file missing". One tap opens the picker in the file's old folder.

## Limits and permissions

- At most 50 lists of 50 tasks.
- On an unlocked phone, a pop-up needs **Display over other apps**. Without it, the list waits in a notification.
- **Read contacts** is optional. It adds the contact's email address.
