# Test plan: snoozing the start alarm moves the event's start
APK: `MCA-debug-snooze-moves-start-*.apk` (debug). Installs over the previous debug app and keeps its data (the database goes to version 55; your profiles stay). Test with the debug app ("MCA Debug"), with a Google calendar event that you created yourself, starting in about 3 minutes, 30 minutes long.
1. **Switch**: edit the profile: under the start alarm there is "Snoozing the start alarm moves the event's start", off, with the hint "Only for events you organize…". Turn it on (allow changing the calendar if asked): "Ring before the event ends" turns off and is grayed out, saying "Not available while snoozing the start alarm moves the event's start". Save.
2. **Move**: when the start alarm rings, snooze it 10 minutes: a message "Event moved: <new start>–<old end>". The calendar app shows the event starting 10 minutes later, ending as before. The History shows "Start moved to <time>".
3. **One alarm**: the snoozed alarm rings once, at the new start, not also at the old start or twice. Dismiss it. If the profile rings at the end, that alarm still rings at the (unchanged) end.
4. **Past the end**: an event of 5 minutes, snooze its start alarm 10 minutes: start and end move, the event keeps its 5 minutes.
5. **Not mine**: an invitation from someone else: snoozing its start alarm says "Event not moved: you don't organize it", and the event stays.
6. **Off**: with the switch off, a snooze moves nothing.
