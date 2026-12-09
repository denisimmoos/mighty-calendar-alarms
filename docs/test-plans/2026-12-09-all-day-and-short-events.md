# Test plan: all-day events ring once, short events keep their end alarm (#70, #71, #72)

APK: `MightyCalendarAlarms-v1.3.9-beta.apk` (release). Installs over 1.3.8-beta and keeps profiles and settings.

1. **#71**: open a profile, turn on "Ring for all-day events" and set the time to 10:00. Under the time button the note says they ring once, at this time. Also turn on "Ring before the event starts" (30 min) and "Ring when the event starts". Save.
2. **#71**: add an all-day event for tomorrow that matches the profile. The morning agenda (shortcut **Today's alarms**) and the Today widget show it once, at 10:00. On the day it rings once, at 10:00, not at 09:30.
3. **#71**: a timed event of the same profile (for example 14:00–15:00) still rings 30 minutes before and at the start.
4. **#70**: with "Ring when the event ends" on, add an event from now + 3 min to now + 4 min. During its first minute, open the app (that runs a calendar check). The end alarm still rings at the end.

Not covered on the phone: the exact timing of the check in step 4; unit tests cover it (`RingTimeRulesTest`). #72 needs the autumn clock change; `CalendarAlarmSyncTest` covers it with a made-up time zone.
