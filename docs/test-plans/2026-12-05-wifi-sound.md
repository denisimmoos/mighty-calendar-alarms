# Test plan: vibrate only and/or flash only near chosen Wi-Fi (#35)

APK: `MCA-debug-wifi-sound-*.apk` (also has the bell, #36). Installs over the existing debug app (MCA Debug) and keeps its data.

1. **#35** Profile settings > Wi-Fi: two new switches below "Only ring near a chosen Wi-Fi", both off. Turn on **Vibrate only near these Wi-Fi networks**, **Choose from list**, pick your home Wi-Fi. If location "All the time" is missing, the note under them says so; tap it to allow.
2. **#35** At home (connected), make an event that starts in 2 min: the alarm only vibrates, no sound. Alarm log: "Vibrate only: near a chosen Wi-Fi".
3. **#35** Turn the vibrate switch off and **Flash only near these Wi-Fi networks** on with the same network: the next alarm only blinks the flashlight, no sound, no vibration.
4. **#35** Turn both on with the same network: the alarm vibrates and blinks, no sound ("Vibrate and flash only").
5. **#35** Pick a network that is not near (enter a made-up name by hand): the alarm rings normally with sound.
6. **#35** Turn on "Vibrate only (no sound)" under Sound and vibration: the two Wi-Fi switches disappear. Make a backup, change the networks, restore: the switches and networks are back.

## Snooze and Wi-Fi (Denis 2026-12-05)

1. Profile "Only ring near a chosen Wi-Fi" = Home. At home, let the alarm ring and snooze it.
2. Leave the Wi-Fi range (or turn the router off) before the snooze ends.
3. Expected: the snoozed alarm rings again, with sound. The ring condition only decides the first ring.
4. With "Vibrate only near" Home2: snooze; when the snooze ends near Home2 it vibrates without sound, away from Home2 it rings with sound. Each ring decides anew.
