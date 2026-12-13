# Test plan: task list regex coupling and .txt export

APK: `MCA-debug-task-list-regex-*.apk`. Test in the debug app (**MCA Debug** icon). It installs over the previous debug app and keeps its data. Needs a few calendar events in the next days, for example "Flight to Berlin" in one profile's calendar and "Trip to Rome" in another's.

1. **#84 Editor**: Settings > Task lists > a list. Under **Regex coupling** switch on **Pop up at matching alarms**: the regex is `.*`, **At start** is chosen and **Upcoming matches** lists all upcoming alarms; with more than five the box scrolls and says "Scroll for more". Type `Flight|Trip`: the matches change while you type. Type `(`: red "Not a valid regex", **Save** refuses. Fix it and **Save**.
2. **#84 Lists and profiles**: back in Settings > Task lists the row says "regex Flight|Trip · N upcoming". Open each profile: every matching alarm says "Task list: … · At start · regex Flight|Trip" in blue.
3. **#84 Overrule**: long press one matching alarm: the first entry says "Automatic: … (regex Flight|Trip)". Pick **No task list for this alarm**: that row turns red "… regex Flight|Trip overruled", the editor's match shows "Overruled". Other dates keep the list.
4. **#84 Ring**: make an event "Trip test" that starts in 3 minutes in a profile without its own task list. When it rings, the list pops up. A profile with its own task list shows its own list instead.
5. **#84 Export and import**: in the editor tap **Export as .txt** and save the file. Settings > Task lists > **Click here to import** that file: the preview ends with "Regex: Flight|Trip (regex coupling off)"; after Import the new list has the regex, switch off. A file whose `Regex:` line is not last is refused with the line number.
6. **Off until and backup**: long press the coupling switch, pick **1 hour**: "Off until …" shows. Make a backup and restore it: the lists keep regex, When and switch.
