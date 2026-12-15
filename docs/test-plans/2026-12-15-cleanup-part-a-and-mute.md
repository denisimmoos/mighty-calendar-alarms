# Cleanup #95 Part A, Mute wording, morning agenda #96 (debug build `MightyCalendarAlarms_1.7.2-beta-debug-*.apk`)

Test the debug app ("MCA Debug" icon, widgets under "MCA debug"). It installs over the earlier debug app and keeps its data. Apart from the Mute wording (step 1), nothing should look or work differently from 1.7.2-beta.

1. **Mute wording** Long-press a profile's bell, and long-press the Mute switch: the sheets say "Mute … until…" (DE: "… stumm bis…"), the button says "Mute" (DE: "Stumm"). Settings › Alarms: "Mute after" (DE unchanged: "Stummschalten nach"). Texts like "rings silently" stay as before.
2. **#95 duration dialogs** Settings › Alarms › Mute after, Volume crescendo, and Settings › Timer › time of the "+" button: type 61 minutes → red, OK off; 60 → seconds locked at 0; 2:30 → OK saves 2:30. Tick "Never" / "Off": the fields empty and lock.
3. **#95 timer rows and expired timer** Start a timer with a label in the normal and the compact list: label bold, "+1:00" button text, play/pause icon right. Let a 10 s timer run out with the screen off: the expired screen with the ringtone line, Stop ends it.
4. **#95 alarm screen** Settings › Alarm display › Preview, and Timer display › Preview: background, clock, title and ringtone line as before (also with text shadow on). Open the Timer display preview 5 times, in the normal and the compact timer list: the ring (or bar) and the time show every time. Let a calendar alarm ring (an event that starts in 2 min) with the screen off: sound, Dismiss and Snooze work.
5. **#95 widgets** On the digital, next-alarm and vertical widget switch the next alarm and background colours between default and custom: the widget follows each change; rounded corners as before.
6. **#96 morning agenda** Open the morning agenda (notification or Settings): the Close button is fully visible above the back/home buttons, and a long list scrolls.
