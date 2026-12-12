# Test plan: vibration pattern per profile

APK: `MCA-debug-profile-vibration-*.apk`. Test in the debug app (**MCA Debug** icon). It installs over the previous debug app and keeps its data (database upgrade to version 59).

1. **Removed setting**: Settings > Alarms > Vibration. Only **Vibration pattern** is left; the switch "Enable vibrations when alarm is snoozed or dismissed" is gone. Vibration pattern still opens its dialog and saves as before.
2. **Existing profiles keep the app pattern**: open a profile with **Vibrate** on. Under the vibrate switch a button shows **Vibration pattern: As in Settings (<pattern from step 1>)**. Switch vibrate off: the button hides with the strength slider.
3. **Feedback**: tap the button. Tap each pattern in the list: the phone vibrates it once right away, at the profile's vibration strength. **Cancel** keeps the old choice, **OK** with **Heartbeat** shows "Vibration pattern: Heartbeat". Save.
4. **Real alarm**: long press the profile, **Test** (or create an event "Alarm: Vibe" in 2 min). The alarm vibrates in the heartbeat rhythm. A second profile left on "As in Settings" vibrates with the Settings pattern. Snooze and dismiss give no extra buzz.
5. **Backup**: Settings > Backup & Restore, back up, set the profile back to "As in Settings", restore: the profile shows **Heartbeat** again.
