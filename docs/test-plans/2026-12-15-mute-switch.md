# Test plan: "Mute" switch below "All" and the "Read contacts" row (debug build `MightyCalendarAlarms_1.7.1-beta-debug-*.apk`)
Test in the debug app (**MCA Debug** icon). It installs over the previous debug app and keeps its data. The build also contains the #95 cleanup: run `2026-12-15-cleanup-copied-code.md` too.
1. **Look**: Calendar tab: at the end of the top bar "All:" with its switch (on), below it "Mute:" with its switch (off), both black and white and fully visible. Other tabs don't show them. Check light and dark theme.
2. **Tap mute**: tap the Mute switch: it turns on, the red line says the alarms are silent (or vibrate), "All" stays on. Settings > Quiet time > **Global mute** is on too.
3. **Muted alarm**: with Mute on, an event that starts in 2 min with a matching title shows the alarm without sound (vibrating if that was the last mode). Tap Mute again: the red line is gone, Global mute is off.
4. **Long press**: long press the Mute switch: the sheet "Silence all alarms until…" with the usual presets. Pick **1 hour** and confirm: Mute is on, the red line shows the end time. After that hour it is off again by itself.
5. **Both**: switch "All" off and Mute on: the red line says all alarms are off (off wins). Switch both back. The long press on "All" still opens "Turn all alarms off until…".
6. **Read contacts**: Settings > Permissions management > **Read contacts** (shows once a task list has a picked contact): tap it. Not allowed yet: Android asks for contacts access. Allowed: "Revoke access" opens. Before, a tap did nothing.
