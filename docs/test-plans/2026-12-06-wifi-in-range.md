# Test plan: ring near a chosen Wi-Fi that is only in range

APK: `MCA-debug-wifi-in-range-*.apk`. Installs over the existing debug app (MCA Debug) and keeps its data.

Fixed: a profile with "Only ring near a chosen Wi-Fi" stayed quiet when the phone was only in range of a chosen network (not connected) and the latest Wi-Fi scan happened to miss it. The app now remembers every network seen in the last 30 minutes, and before keeping an alarm quiet it waits a few seconds for a fresh scan.

1. Profile settings > Wi-Fi: "Only ring near a chosen Wi-Fi" on, with two networks: one you are connected to elsewhere (not here) and one that is only **in range** here (not connected).
2. Stay near the second network, not connected to any Wi-Fi of the list. Make an event that starts in 3 min and let the screen go off.
3. Expected: the alarm rings. Alarm log: "Rang", not "Skipped".
4. Repeat while connected to the first network: it rings.
5. Go where neither network is in range for more than 30 min (or enter a made-up name by hand as the only network): the alarm stays quiet and the notification says why.
