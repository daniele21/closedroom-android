#!/usr/bin/env bash
# Synthetic data in disposable emulators only. Refuse an existing installation.
set -euo pipefail
cd "$(dirname "$0")/../build"
serial="${ANDROID_SERIAL:-$(adb get-serialno)}"
[[ "$serial" == emulator-* ]] || exit 2
device() { adb -s "$serial" "$@"; }
[[ "$(device shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]] || exit 2
pkg=app.closedroom.audiolab4
packages=$(device shell pm list packages app.closedroom.audiolab)
packages=$(printf "%s" "$packages" | tr -d "\r" | grep -Ex "package:app[.]closedroom[.](audiolab4|audiolab[.]test)" || true)
[[ -z "$packages" ]] || { echo "Use a clean emulator" >&2; exit 2; }
finish() {
    device uninstall "app.closedroom.audiolab.test" || true
    device uninstall "$pkg" || true
}
trap finish EXIT
device install ClosedRoom-AudioLab-0.4.1.apk
device install smoke.apk
result=$(device shell am instrument -w "app.closedroom.audiolab.test/.LabSmoke" | tr -d '\r')
printf '%s\n' "$result"
grep -Fxq 'INSTRUMENTATION_RESULT: result=LAB_FIXTURE_OK' <<<"$result"
grep -Fxq 'INSTRUMENTATION_CODE: -1' <<<"$result"
finish
trap - EXIT
packages=$(device shell pm list packages app.closedroom.audiolab)
packages=$(printf "%s" "$packages" | tr -d "\r" | grep -Ex "package:app[.]closedroom[.](audiolab4|audiolab[.]test)" || true)
[[ -z "$packages" ]]
