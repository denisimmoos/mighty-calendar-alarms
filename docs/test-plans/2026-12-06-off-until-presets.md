# Test plan: six quick choices in "Turn off until"

APK: `MightyCalendarAlarms-v1.1.2-beta.apk` (release). Installs over 1.1.1-beta and keeps its data.

1. Long press a profile's switch: "Quick choice" shows two rows: 1 hour, Until tomorrow, Until Sunday / 1 week, 2 weeks, Until end of month. "Until tomorrow" is checked, "Back on" says Tomorrow 00:00.
2. Tap each quick choice: only one is checked at a time. 1 hour = now + 1 h; 1 and 2 weeks = same time of day in 7 / 14 days; Until end of month = the 1st of next month 00:00.
3. Tap a quick choice again to uncheck it: "Until tomorrow" comes back. Tap work weeks 1 and 2: the quick choice is unchecked, back on Saturday in two weeks.
4. Reset: back to "Until tomorrow". Date or Time: no chip checked, your own end.
5. Pick "1 hour" and Turn off: the card says "Off until" in one hour; after that the profile is on again.
6. Long press the bell: "Silence until" shows the same six quick choices.
