# Test plan: Today widget switches between the whole day and upcoming alarms
APK: `MCA-debug-today-toggle-*.apk` (debug). Installs over the previous debug app and keeps its data. Use the Today widget of the debug app, on a day with at least one past and one upcoming calendar alarm.
1. **Default**: after the update the widget shows the whole day as before: header "Today · <date>", past alarms gray with their status line.
2. **Upcoming**: tap the bell icon left of the header: the header says "Upcoming · <date>" and only the alarms still to come are listed, plus one that is ringing or snoozed. The count matches.
3. **Back**: tap the bell again: the whole day is back.
4. **Stays**: switch to "Upcoming", remove the widget and add it again (or restart the phone): it still shows "Upcoming".
5. **Nothing left**: in "Upcoming", after the last alarm of the day, the widget says "No more calendar alarms today".
6. **Taps**: a tap on the header text still opens the list of profiles, a tap on a row's time or event works as before.
