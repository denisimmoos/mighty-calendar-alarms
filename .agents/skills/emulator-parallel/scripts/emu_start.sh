#!/usr/bin/env bash
# Start one headless emulator on its own port, cold, and wait until it is usable.
# Usage: emu_start.sh <avd> <port>      e.g. emu_start.sh mca36 5562
# Then: export ANDROID_SERIAL=emulator-<port>
set -eu
. "$(dirname "$0")/env.sh"
AVD=$1 PORT=$2
export ANDROID_SERIAL=emulator-$PORT
"$EMULATOR" -avd "$AVD" -port "$PORT" -no-window -no-audio -no-boot-anim -no-snapshot \
  > "$OUT/emu-$AVD.log" 2>&1 &
$ADB wait-for-device
for _ in $(seq 1 120); do
  [ "$($ADB shell getprop sys.boot_completed 2> /dev/null | tr -d '\r')" = 1 ] && break
  sleep 5
done
[ "$($ADB shell getprop sys.boot_completed | tr -d '\r')" = 1 ] || { echo "boot timeout"; exit 1; }
# The emulator corrects its clock after boot; a TIME_SET then marks a pending alarm missed.
sleep 60
echo "ready: $ANDROID_SERIAL ($AVD, API $(api))"
