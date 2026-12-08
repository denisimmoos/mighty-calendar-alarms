# Test plan: Morning agenda and Today widget

APK: `MCA-debug-morning-agenda-*.apk` (debug). Installs over the previous debug app and keeps its data. Needs a few events today with alarms (one in about 3 minutes), one switched-off alarm or profile, and one silenced profile.

1. Settings: **Morning agenda** sits between Interface and Permissions management. It opens with "Show the morning agenda" on and Time 07:00.
2. Set **Time** to 2 minutes from now and wait: a quiet notification (no sound, no vibration) "Today: N alarms". Expand it: one row per alarm with time, event, room and profile. Switched-off alarms are grayed and say "off", silenced ones say "silent". Tapping it opens the Calendar tab with the profiles.
3. Switch off all profiles (or pick a day without alarms) and set the time 2 minutes ahead again: the notification says "Today: no alarms". Switch the profiles back on.
4. Long press **Show the morning agenda**: the "Turn the morning agenda off until…" sheet with the six quick choices. Pick 1 hour and tap Turn off: the switch is off, "Off until … then back on by itself". An agenda time inside that hour shows nothing. Tap the switch: it is on again.
5. Home screen: add the widget **Today's alarms**. It lists all of today's alarms: off ones grayed and struck through, silent ones "silent", ones that rang "✓ rang". Tap a row or the widget: the profiles list opens. Let the 3-minute event ring and dismiss it: its row says "✓ rang".
6. Switch the agenda off and set another time, back up, change both, restore: switch and time come back. Change the phone's time zone: the agenda still comes at the set local time.
