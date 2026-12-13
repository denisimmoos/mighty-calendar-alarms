# Test plan: task-list files stay on the phone (not in backups)

APK: `MCA-debug-files-not-in-backup-*.apk`. Installs over the existing debug app ("MCA Debug") and keeps its data. Test in the debug app, not the normal app. Files linked before this build have no remembered place: link one new file for steps 3 to 5.

1. **Files not in backup:** Settings > Task lists: open a list, tap the clip on a task and link a small PDF or photo from the file picker. Back up to a ZIP (Settings > Backup & Restore). The ZIP has no `task_list_files` folder.
2. **Restore, same phone:** restore that ZIP. The list still shows the file and a tap opens it.
3. **Copy gone, file still there:** in the editor remove that file from the task (clip > Remove) and save, go back to Settings > Task lists. Restore the ZIP from step 1: the task shows the file again without picking anything, and it opens.
4. **Pick again:** Settings > Apps > MCA Debug > Storage > Clear data, then restore the ZIP (Android takes the read right back when data is cleared). The task shows "… · file missing" in red. Tap it in the pop-up: "Pick … again" shows and the file picker opens in the folder where the file was. Pick it: "… is linked again", and the pop-up shows the file normally.
5. **Editor:** in the list editor, the clip of a missing file > "Open" opens the picker in the same folder.
6. **Info text:** Settings > Task lists > info explains this (EN and DE).
