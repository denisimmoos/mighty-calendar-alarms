# Test plan: backup before "Reset settings"

APK: `MCA-debug-backup-before-reset-*.apk` (debug). Installs over the previous debug app and keeps its data, until step 3 resets the debug app (the normal app is not touched). Have at least one profile in the debug app.

1. Settings > About, tap the reset icon at the top: the dialog says a full backup is saved first and nothing is reset if the backup can't be saved.
2. Without an automatic backup folder (Settings > Backup & Restore > folder not set): tap OK. A toast "Choose where to save the backup before the reset" and the Save dialog with `..._backup_before_reset_<date>.zip` open. Press Back / cancel: nothing is reset, profiles are still there.
3. Repeat and save the file: toast "Backup completed", then the reset runs and the app restarts empty.
4. Settings > Backup & Restore > Restore from a file, pick that `..._backup_before_reset_...zip`: profiles, settings and custom sounds come back.
5. Set an automatic backup folder, then reset again: no Save dialog; toast "Backup saved in your backup folder: MightyCalendarAlarms-before-reset-<device>-<date>.zip", then the reset. The file is in the folder next to the automatic backups.
6. Restore from that file: everything is back. Later automatic backups never delete the before-reset file.
