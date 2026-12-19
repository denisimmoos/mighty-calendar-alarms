# Test plan: share a profile as a .mca file (#115)

APK: `MCA-debug-profile-share-*.apk`. Installs over the existing debug app and keeps its data. Test in the debug app ("MCA Debug" icon).

1. **#115** Calendar tab: long press a profile. Only Clone profile and Test profile show, as before. Long press +: only Calendar event and Alarm series.
2. **#115** Open a profile whose name has emoji or a colon. Below Save: "Share profile". Tap it > Save as file. The suggested name ends in `.json.mca` and has only letters, digits, `_`, `-` and `.`. Save it: "Profile saved".
3. **#115** Share profile > Send: the share sheet opens with the file. Send it to yourself and check the file name.
4. **#115** Settings > Backup, Restore & Import: the last section "Import" > Import profile, pick the saved file. "Profile already exists" shows: tap Keep both. A copy "Name (2)" appears at the end of the list with the same settings.
5. **#115** Change a setting in the original, then import again and tap Overwrite: no new profile, the setting is back, the profile keeps its place. Import once more and tap Cancel: nothing changes.
6. **#115** Import a file that is no profile (a photo or .txt): "This file is not an MCA profile." shows and nothing is imported.
