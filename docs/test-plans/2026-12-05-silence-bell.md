# Test plan: bell to silence a profile (#36)

APK: `MCA-debug-silence-bell-*.apk`. Installs over the existing debug app (MCA Debug) and keeps its data.

1. **#36** Calendar tab: each profile card has a gray bell below the switch. A profile set to "Vibrate only" or "Flash only" shows a dark crossed-out bell; tapping or holding it does nothing.
2. **#36** Tap the bell of a profile: toast "… rings silently", the bell turns blue and crossed out, the card says "Silent: tap the bell for sound". Make an event that starts in 2 min matching this profile: the alarm screen shows and the phone vibrates (also if the profile has vibration off), but no sound.
3. **#36** Tap the bell again: toast "… rings with sound again". Use **Test profile** (long press the card): it rings with sound.
4. **#36** Long press the bell: "Silence '…' until…" with Until Sunday, work weeks, Date and Time, and the button **Silence**. Pick a time 3 min ahead: the card says "Silent until …". After the time, the bell is gray again and the profile rings with sound.
5. **#36** Settings > Alarm log: entries "Silenced until …", "Sound back on: silence ended" and "Sound turned back on by hand".
6. **#36** While silent, open the profile settings, change something and save: the profile stays silent. Make a backup, tap the bell for sound, restore: the profile is silent again.
