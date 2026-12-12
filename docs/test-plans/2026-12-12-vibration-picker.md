# Test plan: one vibration pattern picker for Settings and profiles

APK: `MCA-debug-vibration-picker-*.apk`. Test in the debug app (**MCA Debug** icon). It installs over the previous debug app and keeps its data.

1. **Settings**: Settings > Alarms > Vibration pattern. Tap each pattern: the phone vibrates it once right away (no Preview button any more). **Cancel** keeps the old pattern; **OK** with **Soft** shows "Soft" under Vibration pattern.
2. **Profile, same picker**: open a profile with **Vibrate** on, tap **Vibration pattern: As in Settings (Soft)**. The same dialog opens, with **As in Settings (Soft)** on top and checked. Tapping a pattern vibrates it at once, at the profile's strength (try strength 30 % and 100 %).
3. **Profile pick**: pick **Heartbeat**, **OK**: the button shows "Vibration pattern: Heartbeat". Turn the phone while the dialog is open: the dialog stays and the pick is kept. Save.
4. **Alarm**: long press the profile, **Test**: it vibrates in the heartbeat rhythm. A profile on "As in Settings" vibrates with the Settings pattern (Soft).
