# Test plan: all-day events ring once, short events keep their end alarm, text fixes (#70, #71, #72)

APK: `MightyCalendarAlarms_1.3.9-beta-debug-*.apk` (debug) or `MightyCalendarAlarms-v1.3.9-beta.apk` (release). The debug APK installs over the previous debug app and keeps its data.

1. **#71, profile editor**: open a profile, turn on "Ring for all-day events", set the time to 10:00. Under the time button the note says they ring once, at this time. Turn on "Ring before the event starts" (30 min) and "Ring when the event starts". The calendar button shows the calendar and, on a second line, the account; the look-ahead label reads "Look ahead: 7 days" (German: "Vorausschau: 7 Tage"). Save.
2. **#71, agenda and widget**: add an all-day event for tomorrow and a timed event (14:00–15:00) that match the profile. The morning agenda (shortcut **Today's alarms**) and the Today widget show the all-day event once, at 10:00, with its colored dot; on the day it rings once, at 10:00, not at 09:30. The timed event still rings at 13:30 and at 14:00.
3. **#70**: with "Ring when the event ends" on, add an event from now + 3 min to now + 4 min. During its first minute, open the app (that runs a calendar check). The end alarm still rings at the end.
4. **Texts**: the profile's events list with no matching events says "No matching events in the next 7 days". In an alarm series (long press **+ > Alarm series**) the calendar button shows name and account on two lines; skip two dates: "2 skipped: …" with the dates.
5. **Screens**: long press a profile: the background dims, the profile card stays bright with rounded corners (also try the round + button). Tap the next alarm (widget or app): the menu icons have the app's accent color.
6. **Small things**: on a ringing calendar alarm the line under the title reads like "Rings at 09:30 · starts in 10 min". Stopwatch with two stopwatches: the chips show ▶ while running and ❚❚ when paused. World clock > add a city: "zür" finds Zürich.

Not covered on the phone: #72 needs the autumn clock change; `CalendarAlarmSyncTest` covers it with a made-up time zone. The exact timing of the check in step 3 is covered by `RingTimeRulesTest`.
