# Test plan: Today widget rows without the row service (#54)

APK: `MightyCalendarAlarms_1.3.10-beta-debug-*.apk` (debug). Installs over the previous debug app and keeps its data. Put the Today widget on the home screen of the debug app.

1. **Rows**: with 2 or more calendar alarms today, the widget lists all of them with time, colored dot, title and details, and the count in the header matches.
2. **Off and on again**: switch one of today's alarms off in the app: its row turns gray and crossed out. Switch it on again: the row is normal again, not gray.
3. **Taps**: tap the time of a row: the profile's upcoming alarms open. Tap the event part: the event opens in the calendar app. Tap the header: the list of profiles opens.
4. **Changes**: add a calendar event for today that matches a profile, then open the app once: the widget shows the new alarm within a few seconds.
5. **No alarms**: on a day without calendar alarms (or with all profiles off), the widget shows its empty text instead of the list.
6. **Midnight**: leave the widget on the home screen overnight: in the morning the header shows the new date and the list today's alarms.
