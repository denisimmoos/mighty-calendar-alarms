# Test plan: task lists come back until done (#114)

APK: `MCA-debug-task-list-bring-back-*.apk`. Test in the debug app ("MCA Debug"). It installs over the existing debug app and keeps its data.

1. **#114** Settings > Task lists > Bring back: the switch is on, "Signal" says "Short beep and vibration", "Every" 3 min, "Stop after" 3 h. Long press the switch: the "Off until" sheet opens. Tap the switch twice to turn it back on.
2. **#114** Give a profile a task list and let an alarm ring (an event that starts in 2 min). The pop-up says "Comes back every 3 min until done". Tick one task, tap X. The notification says "back at HH:MM".
3. **#114** Phone unlocked, wait 3 min: the list pops up once, with a short beep and vibration and your tick. Leave it open for 6 min: it doesn't pop up a second time. Close it with Back: it doesn't come back.
4. **#114** Open the list from its notification and tap X, then lock the phone and wait 3 min: the beep and vibration play and the list shows over the lock screen.
5. **#114** Settings > Task lists > Signal: pick "Short vibration", repeat step 2 and wait: only a vibration. Then tick all tasks and tap OK: the list doesn't come back and its notification is gone.
6. **#114** In the list editor pick "Never for this list" and save, repeat step 2: after X it doesn't come back. Backup & Restore: a backup and restore keep "Every", "Signal" and the list's choice.
