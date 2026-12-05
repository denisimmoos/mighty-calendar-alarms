#!/usr/bin/env bash
# Checks that the launcher icon in a built APK is only the adaptive icon. With minSdk 26 the
# build turns mipmap-anydpi-v26 into plain anydpi, and phones then pick a density image over it:
# the launcher showed a tiny placeholder (v0.10.3-beta). Usage: check-launcher-icon.sh <apk>
set -euo pipefail
apk="$1"
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
aapt2=$(ls -d "$sdk"/build-tools/*/aapt2 2>/dev/null | sort -V | tail -n 1)
if [ -z "$aapt2" ]; then
  echo "aapt2 not found in $sdk/build-tools" >&2
  exit 1
fi
dump=$("$aapt2" dump resources "$apk")
status=0
for name in ic_launcher ic_launcher_round; do
  # The lines after "resource ... mipmap/<name>" up to the next resource are its variants.
  variants=$(printf '%s\n' "$dump" | awk -v res="mipmap/$name" '
    $1 == "resource" { inside = ($3 == res); next }
    inside && /\(file\)/ { print }')
  count=$(printf '%s\n' "$variants" | grep -c . || true)
  if [ "$count" -ne 1 ] || ! printf '%s\n' "$variants" | grep -q '(anydpi' ; then
    echo "mipmap/$name must be only the adaptive icon (anydpi), found:" >&2
    printf '%s\n' "$variants" >&2
    status=1
  else
    echo "mipmap/$name: $variants"
  fi
done
exit $status
