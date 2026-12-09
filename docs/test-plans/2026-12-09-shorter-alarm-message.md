# Test plan: shorter "Alarm off" / "Snoozed" message (#51)

APK: `MightyCalendarAlarms-v1.3.10-beta.apk` (release). Installs over 1.3.9-beta and keeps profiles and settings.

1. **#51**: let an alarm ring (for example the Test bubble of a profile) and dismiss it on the alarm screen. "Alarm off" shows for about a second, then the screen closes by itself.
2. **#51**: let it ring again and snooze it. "Snoozed …" shows; tap on the message: the screen closes at once.
3. Settings > Alarm display > "Display a message after snoozing or dismissing the alarm" off: dismissing closes the screen without a message, as before.
