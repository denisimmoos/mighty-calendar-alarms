# Test plan: bigger tap area for the bell of the Today widget
APK: `MCA-debug-bell-tap-area-*.apk` (debug). Installs over the previous debug app and keeps its data. Use the Today widget of the debug app (the one under "MCA debug" in the widget list).
1. **Look**: the bell and the header sit where they did before; the header is not taller.
2. **Tap area**: tap a little beside the bell (left, right, above or below it, about a fingertip away): the widget switches between "Today" and "Upcoming".
3. **Header**: a tap on the header text, right of the bell, still opens the list of profiles, not the switch.
