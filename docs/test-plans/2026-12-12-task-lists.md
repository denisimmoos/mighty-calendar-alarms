# Test plan: task lists (MCA-debug-task-lists-*.apk)

Installs over the existing debug app and keeps its data. Test the debug app ("MCA Debug" icon), not the normal app.

1. **Settings > Task lists:** "Pre-flight checklist" and "Grocery list" are there. Drag a list's ≡ to sort the lists; the profile's picker shows the same order. Tap Pre-flight checklist: add a task "Check in: www.example.com, call +1 202 555 0143", tap the clip of Boarding Pass and pick a PDF or photo (the clip turns blue; tap it again: Open, Pick another file, Remove), Save. Long press a list: Clone makes a copy, Delete asks first.
2. **Import and list size:** set Most tasks per list (10 by default). Tap Click here to import and pick a `.txt` file with tasks marked `-`, `*`, `#`, `·` or `1.` (optional name on the first line): a preview, then Import. A line without a mark, a bare mark or more tasks than the limit is refused with the reason.
3. **Profile > Task list:** switch on Show a task list (At start is chosen), pick Pre-flight checklist, Save. If "Display over other apps" is not allowed, the red note's button opens it: allow it.
4. **Unlocked phone:** create an event that matches the profile and starts in 2 min. When it rings, the list pops up over the app you are in. OK stays gray. Tap the file name under Boarding Pass: it opens and the list steps aside (the notification brings it back with the ticks). Tap the link: the browser opens; tap the number: Call (dialer only) or Open contact. Tapping a link never ticks the task. Tick all, OK closes it. Alarm log shows "Task list … done".
5. **X and snooze:** next test alarm (long press the profile > Test): tick 2, tap X. The notification "2 of 5 done" opens it again with the ticks. Snooze the alarm: when it rings again the list comes back, still 2 of 5.
6. **Locked phone:** lock the phone before the alarm: the list opens on top of the alarm screen; X shows the alarm screen to dismiss it.
