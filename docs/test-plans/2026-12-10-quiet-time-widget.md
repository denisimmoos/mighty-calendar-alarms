# Test plan: Quiet time widget, and the Today widget fixes
APK: `MCA-debug-quiet-time-widget-*.apk` (debug). Installs over the previous debug app and keeps its data. Use the widgets of the debug app ("MCA debug" in the widget list).
1. **Add**: add the widget **Quiet time** (2x1). Both buttons are gray: "Mute" and "Alarms", each with "Until… ›" below.
2. **Tap**: tap the speaker: the button turns blue, "Muted", the speaker is crossed out; Settings > Quiet time shows Global mute on. Tap again: off. Same with the bell: orange, "Alarms off", and the Mute button is dimmed.
3. **Until**: tap "Until… ›" below a button: the "Off until" sheet opens for it. Pick 1 hour: the line says "until <time> ›". After the hour (or set the end a few minutes ahead) the button turns gray again by itself.
4. **Long press** (Android 12+): long press the widget; in the launcher's menu tap "Widget settings" (or the pencil): it asks "Global mute or Global off", then shows the same sheet.
5. **Sync**: switch Global off in Settings > Quiet time: the widget follows within a few seconds.
6. **Today widget**: the bell is easier to hit; a tap on the event of a past alarm whose event was deleted opens the History.
