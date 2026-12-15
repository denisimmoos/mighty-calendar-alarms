#!/usr/bin/env bash
# Calendar alarm in the background with the screen off: install, a local calendar, a profile,
# an event on the next full minute, then check that the alarm rings with alarm sound.
# Usage: ANDROID_SERIAL=emulator-<port> alarm_test.sh <apk>
set -u
. "$(dirname "$0")/env.sh"
APK=$1

echo "== Android API $(api)"
$ADB install -r "$APK" > /dev/null && echo "installed"
$ADB shell pm clear $P > /dev/null
for p in android.permission.READ_CALENDAR android.permission.WRITE_CALENDAR android.permission.POST_NOTIFICATIONS; do
  $ADB shell pm grant $P $p 2> /dev/null
done
$ADB shell appops set $P USE_FULL_SCREEN_INTENT allow 2> /dev/null
$ADB shell "content insert --uri 'content://com.android.calendar/calendars?caller_is_syncadapter=true&account_name=Test&account_type=LOCAL' --bind account_name:s:Test --bind account_type:s:LOCAL --bind name:s:Personal --bind calendar_displayName:s:Personal --bind calendar_color:i:-16776961 --bind calendar_access_level:i:700 --bind ownerAccount:s:Test --bind visible:i:1 --bind sync_events:i:1"
CAL=$($ADB shell "content query --uri content://com.android.calendar/calendars --projection _id" | grep -oE '_id=[0-9]+' | tail -1 | cut -d= -f2)
# First start creates the database; then the profile.
$ADB shell am start -n $P/com.best.deskclock.DeskClock > /dev/null
sleep 10
$ADB shell "run-as $P sqlite3 $DB \"insert into calendar_profiles (name, enabled, calendar_id, calendar_name, title_regex, ring_at_start, snooze_duration, auto_silence_duration) values ('Test', 1, $CAL, 'Personal', 'Alarm', 1, 5, 120);\""
NOW=$($ADB shell date +%s | tr -d '\r')
S=$(( ((NOW + 150) / 60) * 60 * 1000 ))
$ADB shell "content insert --uri content://com.android.calendar/events --bind calendar_id:i:$CAL --bind title:s:AlarmTest --bind dtstart:l:$S --bind dtend:l:$(( S + 900000 )) --bind eventTimezone:s:UTC"
$ADB shell am force-stop $P
$ADB shell am start -n $P/com.best.deskclock.DeskClock > /dev/null
sleep 10
echo "planned: $($ADB shell "run-as $P sqlite3 $DB 'select i.hour, i.minutes, i.alarm_state from calendar_alert_events e join alarm_instances i on i.alarm_id=e.alarm_id;'" | tr '\n' ' ')"
$ADB shell input keyevent KEYCODE_HOME
sleep 1
$ADB shell input keyevent KEYCODE_SLEEP
mark
W=$(( S / 1000 - $($ADB shell date +%s | tr -d '\r') + 20 ))
echo "waiting ${W}s"
sleep $W
echo "state (3 = ringing): $($ADB shell "run-as $P sqlite3 $DB 'select alarm_state from alarm_instances;'" | tr '\n' ' ')"
echo "player: $(player)"
echo "alarm screen started: $(started AlarmActivity)"
echo "time set: $(log | grep -c 'TIME_SET')"
echo "crashes: $(crashes)"
$ADB shell input keyevent KEYCODE_WAKEUP
sleep 2
shot alarm
