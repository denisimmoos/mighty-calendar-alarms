# Test plan: "All" switch on the Calendar tab (#94)

APK: `MCA-debug-all-switch-*.apk`. Test in the debug app (**MCA Debug** icon). It installs over the previous debug app and keeps its data.

1. **#94 Look**: Calendar tab: a black and white **All** switch under the settings icon, in line with the profile switches, switched on.
2. **#94 Tap off**: tap **All**: it turns off, the red line says "All alarms are off". The profile switches stay as they were. Settings > Quiet time > **Global off** is on too.
3. **#94 Quiet**: with **All** off, an event that starts in 2 min with a matching title doesn't ring.
4. **#94 Tap on**: tap **All** again: the red line is gone, Global off is off, the next alarm rings as usual.
5. **#94 Long press**: long press **All**: the sheet "Turn all alarms off until…" with the usual presets. Pick **1 hour** > **Turn off**: the red line shows the end time. After that hour the switch is on again by itself.
