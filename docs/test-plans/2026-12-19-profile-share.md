# Test plan: share a profile as a .mca file (#115)

APK: `MCA-debug-profile-share-*.apk`. Installs over the existing debug app and keeps its data. Test in the debug app ("MCA Debug" icon).

1. **#115** Calendar tab: long press a profile with emoji or a colon in its name. A third bubble "Share profile" sits below Clone and Test. Tap it: a dialog offers Send and Save as file.
2. **#115** Tap Save as file. The suggested name ends in `.json.mca` and has only letters, digits, `_`, `-` and `.` (emoji and colon gone). Save it. A "Profile saved" toast shows.
3. **#115** Long press the profile again, Share profile > Send. The share sheet opens with the file. Send it to yourself (mail or messenger) and check the file name.
4. **#115** Long press +: a third bubble "Import profile". Pick the saved file. The dialog "Profile already exists" shows: tap Keep both. A copy "Name (2)" appears at the end of the list with the same settings (regex, sound, snooze, filters, Wi-Fi).
5. **#115** Import the same file again and tap Overwrite: no new profile, the original keeps its place. Change a setting in the original first to see it come back. Import once more and tap Cancel: nothing changes.
6. **#115** Import a file that is no profile (any photo or .txt): the message "This file is not an MCA profile." shows and nothing is imported.
