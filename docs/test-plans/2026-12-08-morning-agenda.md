# Test plan: Morning agenda and Today widget

APK: `MCA-debug-morning-agenda-*.apk` (debug). Installs over the previous debug app and keeps its data. Needs a few events today with alarms (one in about 3 minutes), one switched-off alarm or profile, and one silenced profile.

1. Settings: **Morning agenda** sits between Interface and Permissions management. It has one switch, "Show the morning agenda" (on), and Time 07:00.
2. Set **Time** to 2 minutes from now and wait: a quiet notification (no sound, no vibration) "Today: N alarms". Expanded: one row per alarm with the calendar color dot, time, event, room and profile; switched-off alarms grayed and "off", silenced ones "silent". Swiping does not remove it; it stays until the next agenda and updates when an alarm rings or is switched off.
3. Tap the notification: a window with rounded corners lists today's alarms (off ones grayed and struck through). Close or a tap beside it shuts it, Profiles opens the list of profiles. Long press the app icon: the shortcut **Today's alarms** opens the same window. On a day without alarms: "Today: no alarms".
4. Long press **Show the morning agenda**: the "Turn the morning agenda off until…" sheet with the six quick choices. Pick 1 hour and tap Turn off: the switch is off, "Off until … then back on by itself". An agenda time inside that hour shows nothing. Tap the switch: it is on again.
5. Home screen: add the widget **Today's alarms**. It lists all of today's alarms with color dots: off ones grayed and struck through, silent ones "silent", ones that rang "✓ rang". A tap opens the profiles list. Let the 3-minute event ring and dismiss it: its row says "✓ rang".
6. Switch the agenda off and set another time, back up, change both, restore: switch and time come back. Change the phone's time zone: the agenda still comes at the set local time.
