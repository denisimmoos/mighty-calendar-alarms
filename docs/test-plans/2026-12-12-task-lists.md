# Test plan: task lists (MCA-debug-task-lists-*.apk)

Installs over the existing debug app and keeps its data. Test the debug app ("MCA Debug" icon), not the normal app.

1. **Settings > Task lists:** "Pre-flight checklist" and "Grocery list" are there. Tap one, change a task, drag ≡ to sort, Save. Long press: Clone makes a copy, Delete asks first. New task list makes a new one.
2. **Import a text list:** pick a `.txt` file with `- Task` lines (optional name on the first line): a preview, then Import. A file with a line without `- ` is refused, naming the line.
3. **Profile > Task list:** switch on Show a task list (At start is chosen), pick Pre-flight checklist, Save. If "Display over other apps" is not allowed, the red note's button opens it: allow it.
4. **Unlocked phone:** create an event that matches the profile and starts in 2 min. When it rings, the list pops up over the app you are in. OK stays gray; tick all, OK closes it. Alarm log shows "Task list … done".
5. **X and snooze:** next test alarm (long press the profile > Test): tick 2, tap X. The notification "2 of 5 done" opens it again with the ticks. Snooze the alarm: when it rings again the list comes back, still 2 of 5.
6. **Locked phone:** lock the phone before the alarm: the list opens on top of the alarm screen; X shows the alarm screen to dismiss it.
