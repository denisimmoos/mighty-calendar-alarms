# Test plan: Quiet time (Global mute and Global off)

APK: `MCA-debug-quiet-time-*.apk` (debug). Installs over the previous debug app and keeps its data. Needs a profile with an event that starts in 3 to 5 minutes for steps 4 and 5.

1. Settings: **Quiet time** sits between Permissions management and Stopwatch; Settings > Alarms has no Global mute any more. Quiet time shows Global mute and Global off, both "Off. Long press for an end time".
2. Tap **Global mute**: on, "alarms only vibrate until you switch it off"; the Calendar tab shows a red note "All alarms are silent (Global mute)", tapping it opens Quiet time. Tap the switch again: off, the note is gone.
3. Long press **Global mute**: the sheet "Silence all alarms until…" with Vibrate / No vibration, the six quick choices, work weeks, Date and Time. Pick No vibration and 1 hour, Silence: the row says "alarms are silent until" in one hour. A long press never flips the switch.
4. With Global mute on (Vibrate), let the test event ring: alarm screen, vibration, no sound. Dismiss it. Long press **Global off**, pick 1 hour, Turn off: red note "All alarms are off until …", the next alarm widget skips alarms before the end, the profile's upcoming list grays them ("all alarms off until …").
5. Let an event ring during Global off: nothing rings, no "upcoming alarm" notification; Settings > Alarm log shows it skipped, "Global off was on". Long press a profile > Test profile still rings.
6. Switch Global off off while Global mute stays on: the next alarm rings silently. Back up, switch both off, restore: both come back as they were.
