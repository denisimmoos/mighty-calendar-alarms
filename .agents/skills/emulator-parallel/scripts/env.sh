# Sourced by the other scripts: SDK tools, package and database path.
# The SDK comes from ANDROID_HOME, ANDROID_SDK_ROOT or sdk.dir in local.properties.
# The emulator is chosen by ANDROID_SERIAL (emulator-<port>), set before every call.
ROOT=$(git -C "$(dirname "${BASH_SOURCE[0]}")" rev-parse --show-toplevel)
SDK=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$(sed -n 's/^sdk\.dir=//p' "$ROOT/local.properties" 2> /dev/null)}}
ADB=$(command -v adb || echo "$SDK/platform-tools/adb")
EMULATOR="$SDK/emulator/emulator"
P=redpantyhose.claude.mightycalendaralarm.debug
DB=/data/user_de/0/$P/databases/alarms.db
OUT="$ROOT/build"
mkdir -p "$OUT"

api() { $ADB shell getprop ro.build.version.sdk | tr -d '\r'; }

# `logcat -c` fails on API 26 ("failed to clear the 'main' log"), so log reads start at a mark.
# The whole date command is one quoted string: adb joins the arguments and the device shell
# splits them again, so an unquoted format with a space reached `date` as two arguments
# ("date: Max 1 argument" on API 36/37, and an empty mark).
mark() { MARK=$($ADB shell "date '+%m-%d %H:%M:%S.000'" | tr -d '\r'); }
log() { $ADB logcat -d -T "$MARK" "$@"; }
# A timer of $1 seconds without UI. -p: the AOSP image's own clock app also handles SET_TIMER
# and would open a chooser. The shell lacks SET_ALARM on API 26, so there the app starts it
# itself (run-as); API 31+ refuse run-as for `am start` (package does not belong to uid).
start_timer() {
  local a="am start --user 0 -p $P -a android.intent.action.SET_TIMER \
--ei android.intent.extra.alarm.LENGTH $1 --ez android.intent.extra.alarm.SKIP_UI true" o
  o=$($ADB shell "$a" 2>&1)
  case "$o" in *Error*|*Exception*) o=$($ADB shell "run-as $P $a" 2>&1) ;; esac
  case "$o" in *Error*|*Exception*) echo "timer start FAILED: $o"; return 1 ;; esac
}

# Crashes of the app only (System UI crashes on the API 26 image are not the app's).
crashes() { log | grep -A1 'FATAL EXCEPTION' | grep -c "Process: $P"; }
# Started activities of the app since the mark, e.g. `started AlarmActivity`.
# API 26 logs `am_create_activity`, API 29+ `wm_create_activity`.
started() { log -b events | grep -E '(am|wm)_create_activity' | grep -c "$P/.*$1"; }
player() {
  local u
  u=$($ADB shell dumpsys package $P | grep -m1 -oE '(userId|appId)=[0-9]+' | cut -d= -f2)
  # API 26 prints `usage=4` (4 = USAGE_ALARM), newer ones `usage=USAGE_ALARM`.
  $ADB shell dumpsys audio | grep -E "u/pid:$u/" | grep -oE 'state:[a-z]+|usage=[A-Z_0-9]+' | paste - - | tail -1
}
resumed() { $ADB shell dumpsys activity activities | grep -m1 -E 'topResumedActivity|mResumedActivity' | grep -oE "$P/[A-Za-z.]+"; }
shot() { $ADB exec-out screencap -p > "$OUT/emu-$(api)-$1.png" && echo "screenshot: build/emu-$(api)-$1.png"; }
