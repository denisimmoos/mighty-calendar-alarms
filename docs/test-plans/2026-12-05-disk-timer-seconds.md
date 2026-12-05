# Test plan: 60-minute timer to the second (#34)

APK: `MCA-debug-disk-seconds-*.apk`. Installs over the existing debug app (MCA Debug) and keeps its data.

1. **#34** Timer tab, view button until the 60-minute face shows. Drag the handle slowly: the time changes by seconds (for example 4:37), and the phone ticks once per whole minute, not every second.
2. **#34** Drag slowly near a whole minute (for example 10:00): it lands on 10:00 easily; a little further gives 10:03.
3. **#34** Drag past 12 o'clock both ways: it stops at 60:00 and at 0:01, never jumps around.
4. **#34** Lift the finger at 0:45 and start the timer: it counts down from 0:45 and rings.
5. **#34** Set a timer of 1 h 30 min with the keypad (the disk is full): the text "1:30:00" stays inside the inner circle. Repeat with Android's largest font size.
6. While a timer runs, drag it to a new time: it keeps running from there, with the beep/vibration after the drag as before.
