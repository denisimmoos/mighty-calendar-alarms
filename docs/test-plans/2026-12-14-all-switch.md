# Test plan: "All" switch in the top bar of the Calendar tab (#94)

APK: `MCA-debug-all-switch-*.apk`. Test in the debug app (**MCA Debug** icon). It installs over the previous debug app and keeps its data.

1. **#94 Look**: Calendar tab: the top bar shows sync, settings and, last, a black and white switch without text, switched on, with even gaps. Other tabs don't show it.
2. **#94 Tap off**: tap the switch: it turns off, the red line says "All alarms are off" and all profile cards turn gray. The profile switches stay as they were. Settings > Quiet time > **Global off** is on too.
3. **#94 Quiet**: with the switch off, an event that starts in 2 min with a matching title doesn't ring.
4. **#94 Tap on**: tap the switch again: the red line is gone, the cards are normal again, Global off is off, the next alarm rings as usual.
5. **#94 Long press**: long press the switch: the sheet "Turn all alarms off until…" with the usual presets. Pick **1 hour** > **Turn off**: the red line shows the end time. After that hour the switch is on again by itself.
