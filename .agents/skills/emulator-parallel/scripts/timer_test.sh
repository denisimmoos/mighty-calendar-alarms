#!/usr/bin/env bash
# A 15 s timer that expires with the screen off: the expired timer screen and its sound.
# Usage: ANDROID_SERIAL=emulator-<port> timer_test.sh   (after alarm_test.sh installed the APK)
set -u
. "$(dirname "$0")/env.sh"

echo "== Android API $(api)"
$ADB shell pm clear $P > /dev/null
$ADB shell pm grant $P android.permission.POST_NOTIFICATIONS 2> /dev/null
$ADB shell appops set $P USE_FULL_SCREEN_INTENT allow 2> /dev/null
$ADB shell am start -n $P/com.best.deskclock.DeskClock > /dev/null
sleep 5
# -p: the AOSP image's own clock app also handles SET_TIMER and would open a chooser.
# The shell user may send SET_TIMER on newer images; on API 26 it lacks SET_ALARM, and there
# `run-as` (the app's own uid) works. API 36/37 refuse `run-as ... am start` ("package
# com.android.shell does not belong to uid"), so try the plain start first, then run-as.
TIMER_ARGS="-p $P -a android.intent.action.SET_TIMER \
  --ei android.intent.extra.alarm.LENGTH 15 --ez android.intent.extra.alarm.SKIP_UI true"
OUT_START=$($ADB shell "am start $TIMER_ARGS" 2>&1)
case "$OUT_START" in
  *Error*|*Exception*) OUT_START=$($ADB shell "run-as $P am start --user 0 $TIMER_ARGS" 2>&1) ;;
esac
case "$OUT_START" in *Error*|*Exception*) echo "timer start FAILED: $OUT_START"; exit 1 ;; esac
sleep 2
# With the screen on, Android only shows a heads-up notification; the full screen needs it off.
$ADB shell input keyevent KEYCODE_SLEEP
mark
sleep 25
$ADB shell input keyevent KEYCODE_WAKEUP
sleep 3
echo "timer screen started: $(started ExpiredTimersActivity)"
echo "on top: $(resumed)"
echo "player: $(player)"
echo "crashes: $(crashes)"
shot timer
