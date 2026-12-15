#!/usr/bin/env bash
# Settings opens and closes without a crash.
# Usage: ANDROID_SERIAL=emulator-<port> settings_test.sh
set -u
. "$(dirname "$0")/env.sh"

echo "== Android API $(api)"
$ADB shell input keyevent KEYCODE_WAKEUP
$ADB shell wm dismiss-keyguard 2> /dev/null
# A "System UI has stopped" dialog left by the timer check (API 26) would eat the Back key.
$ADB shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS > /dev/null 2>&1
mark
$ADB shell am start -W -n $P/com.best.deskclock.settings.SettingsActivity > /dev/null
sleep 3
echo "on top: $(resumed)"
shot settings
$ADB shell input keyevent KEYCODE_BACK
sleep 2
echo "after back: $(resumed)"
echo "crashes: $(crashes)"
