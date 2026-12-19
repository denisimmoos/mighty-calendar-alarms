# Test plan: task lists come back until done (#114)

APK: `MCA-debug-task-list-bring-back-*.apk`. Test in the debug app ("MCA Debug"). It installs over the existing debug app and keeps its data.

1. **#114** Settings > Task lists: a new block "Bring back" shows the switch (on), "Every" 3 min and "Stop after" 3 h. Long press the switch: the "Off until" sheet opens. Pick "1 hour": the summary says "Off until ...". Tap the switch twice to turn it back on.
2. **#114** Open a list, tap "Test task list": the pop-up shows no "Comes back" line (tests never come back). Back in the editor, the "Bring back" block shows "Like Settings: every 3 min, stops after 3 h", "Never for this list" and "Own times" (sliders show only with Own times).
3. **#114** Give a profile a task list, then let an alarm of it ring (an event that starts in 2 min). The pop-up shows "Comes back every 3 min until done". Tick one task, tap X. The notification says "back at HH:MM".
4. **#114** With the phone unlocked, wait 3 minutes: the list pops up again over other apps, with your tick. Lock the phone, tap X before that if needed, and wait: the notification alerts and opens the list over the lock screen.
5. **#114** Tick all tasks and tap OK: the list doesn't come back and its notification is gone.
6. **#114** In the list editor, pick "Never for this list" and save; repeat step 3: after X it doesn't come back. Backup & Restore: make a backup, change "Every", restore: "Every" and the list's choice come back.
