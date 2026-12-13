# Test plan: task-list files stay on the phone (not in backups)

APK: `MCA-debug-files-not-in-backup-*.apk`. Installs over the existing debug app ("MCA Debug") and keeps its data. Test in the debug app, not the normal app.

1. **Files not in backup:** Settings > Task lists: open a list, tap the clip on a task and link a small file (a PDF or photo). Then Settings > Backup & Restore > back up to a ZIP file. The ZIP is about as small as before linking the file (it has no `task_list_files` folder).
2. **Link keeps working:** start the list (long press an alarm > task list, or the shortcut) and tap the task's file name: the file opens as before.
3. **Restore keeps the links:** restore the ZIP from step 1. The list still links the file and it still opens (the copy stayed on the phone).
4. **Info text:** Settings > Task lists > info: it says linked files stay on this phone and are not in backups (EN and DE).
5. **Old backups:** restoring a backup made with 1.5.9-beta or older (which had the files inside) still works without errors.
