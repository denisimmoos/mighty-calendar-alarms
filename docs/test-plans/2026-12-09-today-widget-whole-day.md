# Test plan: Today widget shows the whole day with a status line (#73)
APK: `MightyCalendarAlarms_1.3.11-beta-debug-*.apk` (debug). Installs over the previous debug app and keeps its data. Put the Today widget on the home screen of the debug app. You need a calendar event that starts in about 3 min and ends 5 min later, in a calendar that a profile uses.
1. **#73 Ringing**: when the event's alarm rings, look at the widget (pull down the notification or go home): its row is not gray and the line below it says "Ringing".
2. **#73 Snoozed**: snooze the alarm: within a few seconds the line says "Snoozed until <time>".
3. **#73 Rang**: when it rings again, dismiss it: the row turns gray, not crossed out, and the line says what happened and when, for example "Dismissed · 10:03".
4. **#73 After the event**: wait until the event is over and open the app once: the alarm is still in the widget, gray, with its status line, and the count in the header includes it.
5. **Off**: switch one of today's upcoming alarms off: its row is gray and crossed out, without a status line. Switch it on again: the row is normal again.
6. **Midnight**: leave the widget on overnight: in the morning yesterday's alarms are gone and the list shows today's.
