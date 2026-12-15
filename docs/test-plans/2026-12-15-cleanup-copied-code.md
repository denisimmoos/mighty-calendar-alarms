# Cleanup #95: one place for copied code (debug build `MightyCalendarAlarms_1.7.1-beta-debug-*.apk`)

Test the debug app ("MCA Debug" icon, widgets under "MCA debug"). It installs over the earlier debug app and keeps its data. Nothing should look or work differently from 1.7.1-beta.

1. **#95 sliders** Settings › Alarm log, Deleted profiles, Calendars (sync interval) and Wi-Fi: move each slider, tap − and +, tap Reset. The value line follows, − is off at the lowest value, + at the highest; the sync interval's battery hint gets stronger below 30 minutes.
2. **#95 fonts** Settings › Interface (general font), Alarm display, Timer display, Stopwatch and Clock (digital clock font): pick a .ttf font. "Font selected" shows, the row says a custom font is set, the screen uses the font. Pick a second font in one of them: the new one is used.
3. **#95 quick settings tiles** Add the Stopwatch and Timer tiles. Tap Stopwatch: it starts, the app opens on the stopwatch, the tile says "Pause"; tap again: it pauses. Tap Timer: the timers open, the tile shows how many timers there are.
4. **#95 timers** With a timer running and the end time and state dot switched on (Settings › Timer display), check the normal and the compact list: green dot, "Ends at …" line; pause it: yellow dot, no end time. Let a 10 s timer run out with the screen off: the expired screen shows, with your background image if one is set.
5. **#95 alarm screen** Settings › Alarm display › Preview with and without a background image (and blur): looks as before. Let a calendar alarm ring (an event that starts in 2 min): the alarm screen, sound and Dismiss/Snooze work as before.
6. **#95 widgets** Place or edit the digital, next-alarm and vertical widget: the settings screen opens from the widget, Back closes it, changes show on the widget, the widget stays on the home screen.
