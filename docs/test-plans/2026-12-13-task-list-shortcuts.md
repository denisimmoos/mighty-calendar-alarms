# Test plan: app shortcuts in task lists

APK: `MCA-debug-task-list-shortcuts-*.apk`. Test in the debug app (**MCA Debug** icon). It installs over the previous debug app and keeps its data.

1. **Picker**: Settings > Task lists > a list > **Add app or shortcut**. Two tabs: **Apps** as before, **Shortcuts** lists apps that offer shortcuts (for example Settings, Contacts, Maps), each with what it offers. Search filters both tabs.
2. **Settings shortcut**: Shortcuts > Settings (if your phone offers it) > pick **Wi-Fi**: a task "Wi-Fi" with the Settings icon in place of the clip. **Save**.
3. **Pop-up**: **Test task list**: the task shows "Open Wi-Fi"; nothing opens by itself. Tap it: the Wi-Fi page opens directly. Back: the list is there with its ticks.
4. **Direct dial**: Shortcuts > Contacts > Direct dial, pick a contact: the task opens the dialer with the number (MCA never calls by itself).
5. **Gone**: tap the shortcut's icon in the editor: menu with **Open shortcut** and **Remove the shortcut**. Uninstall or disable an app whose shortcut you linked: the pop-up says "… · shortcut not available" in red.
6. **Backup**: make a backup and restore it: the shortcut tasks are back and still open their spot.
