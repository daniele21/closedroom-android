#!/usr/bin/env bash
set -euo pipefail

ADB="${ADB:-adb}"
if [[ -n "${ANDROID_SERIAL:-}" ]]; then
  ADB_ARGS=(-s "$ANDROID_SERIAL")
else
  ADB_ARGS=()
fi

REMOTE_JAR="/data/local/tmp/closedroom-probe.jar"

"$ADB" "${ADB_ARGS[@]}" shell "pkill -f '[c]om.closedroom.probe.CallAudioProbe' >/dev/null 2>&1 || true" >/dev/null 2>&1 || true
"$ADB" "${ADB_ARGS[@]}" shell rm -f "$REMOTE_JAR"
# Never recursively delete a shared Downloads folder. Unexpected contents block
# cleanup and must remain intact for the user to inspect.
"$ADB" "${ADB_ARGS[@]}" shell '
  dir=/sdcard/Download/ClosedRoomProbe
  test ! -L "$dir" || exit 1
  if test -d "$dir"; then
    for source in voice-call voice-uplink voice-downlink voice-communication mic remote-submix; do
      for channels in mono stereo; do
        for file in "$dir/closedroom-$source-$channels-"[0-9][0-9][0-9][0-9][0-9][0-9][0-9][0-9]-[0-9][0-9][0-9][0-9][0-9][0-9].wav; do
          test -f "$file" || continue
          rm -f "$file" || exit 1
        done
      done
    done
    rmdir "$dir" || exit 1
  fi
'
echo "removed probe payload and generated probe audio"
