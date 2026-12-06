# Test plan: Wi-Fi in range (scan permission, name matching, seen-in-range setting)

APK: `MCA-debug-wifi-in-range-*.apk`. Installs over the existing debug app (MCA Debug) and keeps its data. The normal app (MCA) stays as it is.

1. Open the Calendar tab next to a chosen network you are **not** connected to, wait 30 s, pull to refresh or reopen the tab. The profile card no longer says "Wi-Fi not found: won't ring".
2. Profile settings > Wi-Fi > **Choose from list**: every network shows how long ago it was seen ("seen 12 s ago"). Strong networks nearby show seconds, not hours.
3. Make an event that starts in 3 min for that profile, screen off, stay near the network: the alarm rings. Alarm log: "Rang", not "Skipped".
4. Settings > **Wi-Fi** (between Timers and Widgets, "Wi-Fi related settings"), category "In range": slider "A Wi-Fi counts as in range for", 30 minutes, 5 to 120 in 5-minute steps, reset button. "About Wi-Fi in range" under Good to know explains it. The profile editor's Wi-Fi text shows the chosen time.
5. Backup, change the slider, restore: the value is back.
6. Go where none of the networks is in range for longer than the set time: the alarm stays quiet and the notification says why.
