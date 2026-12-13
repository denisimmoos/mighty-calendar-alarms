# Test plan: shorter help texts (MCA-debug-short-help-*.apk)

Installs over the existing debug app and keeps its data. Test the debug app ("MCA Debug" icon).

1. **Good to know:** open Settings > Wi-Fi. "About Wi-Fi in range" shows one line and a blue **More ▾**. Tap it: the rest opens and ends with **Less ▴**. Tap again: it closes.
2. **All Good to know rows:** open Settings > Quiet time, Morning agenda, Alarm log, Calendars, Deleted profiles and Task lists. Each row shows one short line, and **More ▾** opens the rest. "At most 50 lists" has no More.
3. **Calendars warning:** in Settings > Calendars, drag the sync interval below 15 minutes. The warning stays one line with More. The opened text names the deep sleep limit.
4. **Profile editor:** open a profile. Escalation, Wi-Fi ("Only ring near a chosen Wi-Fi" on), Task list and Tasker help each show one line with **More ▾**. The maximum ring time help stays short, without More.
5. **Task list editor:** open a task list. The hint under the buttons shows one line with More. Switch on "Pop up at matching alarms": its hint works the same.
6. **German:** switch the app language to German (Settings > Interface). Repeat step 1: **Mehr ▾** and **Weniger ▴**, short German text.
