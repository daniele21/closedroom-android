#!/usr/bin/env bash
# Synthetic data in disposable emulators only. Refuse an existing installation.
set -euo pipefail
cd "$(dirname "$0")/../build"
serial="${ANDROID_SERIAL:-$(adb get-serialno)}"
[[ "$serial" == emulator-* ]] || exit 2
device() { adb -s "$serial" "$@"; }
[[ "$(device shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]] || exit 2
pkg=app.closedroom.audiolab
packages=$(device shell pm list packages "$pkg")
[[ -z "$packages" ]] || { echo "Use a clean emulator" >&2; exit 2; }
finish() {
    device uninstall "$pkg.test" || true
    device uninstall "$pkg" || true
}
trap finish EXIT
device install ClosedRoom-AudioLab-0.2.apk
device install smoke.apk
device shell am instrument -w "$pkg.test/.LabSmoke" | tee /dev/stderr | grep -F 'result=LAB_FIXTURE_OK'
finish
trap - EXIT
packages=$(device shell pm list packages "$pkg")
[[ -z "$packages" ]]
