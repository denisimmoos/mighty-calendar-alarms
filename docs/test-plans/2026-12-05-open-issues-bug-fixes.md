# Test plan: debug APK for the GitHub issue fixes (MCA-debug-open-issues-8e7f19c.apk)

Install over the existing debug app ("MCA Debug"); your data stays.

1. **Alarm screen (#9, #10, #32):** create a test alarm via long press on a profile > Test. With the phone lying sideways, the alarm opens in portrait, and the event info sits above the Dismiss/snooze buttons without overlap.
2. **Force stop (#23):** plan a calendar event 5 minutes ahead, open App info > Force stop, open MCA once, lock the phone: the alarm still rings.
3. **Profile settings (#19):** open a profile, change a snooze length, save: the change sticks and the on/off switch stays as it was.
4. **Timer (#4, #8):** Timer tab, 60-minute face, set 40 minutes: the reset/edit button stays visible on the filled sector. Lock the screen: minute signals keep coming, with the notification "Timer signals are on".
5. **Launcher shortcuts (#12):** long-press the app icon: "New alarm series" is at the top and opens the word board.
6. **Backup (#25):** Settings > Backup & Restore > back up now: the folder still has the "latest" file next to the dated one.
