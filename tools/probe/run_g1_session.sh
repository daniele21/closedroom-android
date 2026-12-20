#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
PROBE_DIR="$ROOT/tools/probe"
EVIDENCE_DIR="$PROBE_DIR/evidence/local"

SOURCE="${G1_SOURCE:-voice-call}"
DURATION_SECONDS="${G1_DURATION_SECONDS:-60}"
CHANNELS="${G1_CHANNELS:-stereo}"
ROUTE="${G1_ROUTE:-earpiece}"
CARRIER_MODE="${G1_CARRIER_MODE:-unknown}"
SCREEN_STATE="${G1_SCREEN_STATE:-foreground}"
RUNS="${G1_RUNS:-3}"

case "$SOURCE" in
  voice-call|voice-uplink|voice-downlink|voice-communication|mic|remote-submix) ;;
  *) echo "error: unsupported G1_SOURCE '$SOURCE'" >&2; exit 2 ;;
esac
[[ "$DURATION_SECONDS" =~ ^([6-9][0-9]|1[01][0-9]|120)$ ]] || {
  echo "error: G1_DURATION_SECONDS must be 60..120 for acceptance evidence" >&2
  exit 2
}
case "$CHANNELS" in mono|stereo) ;; *) echo "error: G1_CHANNELS must be mono or stereo" >&2; exit 2 ;; esac
case "$ROUTE" in earpiece|speaker|headset|bluetooth) ;; *) echo "error: G1_ROUTE must be earpiece|speaker|headset|bluetooth" >&2; exit 2 ;; esac
case "$CARRIER_MODE" in volte|vowifi|other|unknown) ;; *) echo "error: G1_CARRIER_MODE must be volte|vowifi|other|unknown" >&2; exit 2 ;; esac
case "$SCREEN_STATE" in foreground|screen-off|background) ;; *) echo "error: G1_SCREEN_STATE must be foreground|screen-off|background" >&2; exit 2 ;; esac
[[ "$RUNS" =~ ^[1-5]$ ]] || {
  echo "error: G1_RUNS must be 1..5" >&2
  exit 2
}

if [[ "${G1_VALIDATE_ONLY:-0}" == "1" ]]; then
  echo "g1_config=ok source=$SOURCE duration=$DURATION_SECONDS channels=$CHANNELS route=$ROUTE carrier_mode=$CARRIER_MODE screen_state=$SCREEN_STATE runs=$RUNS"
  exit 0
fi

ADB="${ADB:-adb}"
if [[ -n "${ANDROID_SERIAL:-}" ]]; then
  ADB_ARGS=(-s "$ANDROID_SERIAL")
else
  ADB_ARGS=()
fi

umask 077
mkdir -p "$EVIDENCE_DIR"
STAMP="$(date +%Y%m%d-%H%M%S)"
EVIDENCE_FILE="$(mktemp "$EVIDENCE_DIR/g1-${ROUTE}-${SCREEN_STATE}-${STAMP}.XXXXXX")"
mv "$EVIDENCE_FILE" "$EVIDENCE_FILE.md"
EVIDENCE_FILE="$EVIDENCE_FILE.md"

# Render device properties as single-line data, never as shell commands or Markdown.
field() {
  local value="$2"
  value="${value//$'\n'/ }"
  value="${value//$'\r'/ }"
  value="${value//\`/_}"
  printf -- '- %s: `%.256s`\n' "$1" "$value" >>"$EVIDENCE_FILE"
}

# Require a positive acknowledgement. A failed transport cannot prove absence.
cleanup_verified() {
  local response
  "$PROBE_DIR/cleanup.sh" >&2 || return 1
  response="$("$ADB" "${ADB_ARGS[@]}" shell '
    test ! -e /data/local/tmp/closedroom-probe.jar || exit 1
    test ! -e /sdcard/Download/ClosedRoomProbe || exit 1
    pgrep -f "[c]om.closedroom.probe.CallAudioProbe" >/dev/null
    test "$?" -eq 1 && echo clean
  ' | tr -d '\r')" || return 1
  [[ "$response" == clean ]]
}

record_cleanup() {
  if cleanup_verified; then
    field cleanup_verified yes
  else
    field cleanup_verified no
    echo "error: cleanup verification failed; stop before another run" >&2
    exit 5
  fi
}

cleanup_on_exit() {
  if ! cleanup_verified; then
    echo "error: cleanup could not be verified. Check the phone for remaining test data." >&2
  fi
}

prompt_enum() {
  local prompt="$1"
  shift
  local answer
  while true; do
    printf "%s" "$prompt" >&2
    IFS= read -r answer || return 1
    for allowed in "$@"; do
      if [[ "$answer" == "$allowed" ]]; then
        printf "%s" "$answer"
        return 0
      fi
    done
    echo "Invalid value. Allowed: $*" >&2
  done
}

# Only retain the probe's structured completion line in memory. Forward progress live.
capture_summary() {
  local line
  while IFS= read -r line; do
    printf '%s\n' "$line" >&2
    if [[ "$line" == "CRPROBE result=ok "* ]]; then
      printf '%s\n' "${line%$'\r'}"
    fi
  done
}

valid_payload() {
  local pattern="^CRPROBE result=ok source=$SOURCE bytes=([0-9]{1,9}) non_zero_samples=([0-9]{1,9}) peak_abs=[0-9]+ output=[^[:space:]]+$"
  [[ "$1" =~ $pattern ]] || return 1
  local bytes=$((10#${BASH_REMATCH[1]})) nonzero=$((10#${BASH_REMATCH[2]})) frame=2
  if [[ "$CHANNELS" == stereo ]]; then frame=4; fi
  field pcm_bytes "$bytes" || return 1
  field non_zero_samples "$nonzero" || return 1
  # 48 kHz PCM16. Tolerate one second of scheduling / read granularity.
  (( nonzero > 0 && nonzero <= bytes / 2 && bytes % frame == 0 &&
     bytes >= (DURATION_SECONDS - 1) * 48000 * frame &&
     bytes <= (DURATION_SECONDS + 1) * 48000 * frame ))
}

echo "ClosedRoom G1 physical-device session"
echo "====================================="
echo "source=$SOURCE duration=$DURATION_SECONDS channels=$CHANNELS route=$ROUTE carrier_mode=$CARRIER_MODE screen_state=$SCREEN_STATE runs=$RUNS"
echo
echo "Privacy boundary: audio remains on the phone. This script writes technical/verdict metadata only."
echo

"$PROBE_DIR/doctor.sh"
"$PROBE_DIR/build_probe.sh"

REVISION="$(git -C "$ROOT" rev-parse HEAD)"
UID_VALUE="$("$ADB" "${ADB_ARGS[@]}" shell id -u | tr -d '\r')"
SELINUX="$("$ADB" "${ADB_ARGS[@]}" shell getenforce 2>/dev/null | tr -d '\r' || true)"
API="$("$ADB" "${ADB_ARGS[@]}" shell getprop ro.build.version.sdk | tr -d '\r')"
MODEL="$("$ADB" "${ADB_ARGS[@]}" shell getprop ro.product.model | tr -d '\r')"
MANUFACTURER="$("$ADB" "${ADB_ARGS[@]}" shell getprop ro.product.manufacturer | tr -d '\r')"
BUILD="$("$ADB" "${ADB_ARGS[@]}" shell getprop ro.build.fingerprint | tr -d '\r')"
ABI="$("$ADB" "${ADB_ARGS[@]}" shell getprop ro.product.cpu.abi | tr -d '\r')"

printf '# ClosedRoom G1 local evidence\n\n' >"$EVIDENCE_FILE"
field source_revision "$REVISION"
field manufacturer "$MANUFACTURER"
field model "$MODEL"
field android_api "$API"
field build_fingerprint "$BUILD"
field abi "$ABI"
field adb_shell_uid "$UID_VALUE"
field selinux "${SELINUX:-unknown}"
field source "$SOURCE"
field format "PCM16/48000Hz/$CHANNELS"
field duration_seconds "$DURATION_SECONDS"
field route "$ROUTE"
field carrier_mode "$CARRIER_MODE"
field screen_state "$SCREEN_STATE"
field requested_runs "$RUNS"
echo "technical evidence: $EVIDENCE_FILE"

# Only one route/state cell can be evaluated per session. Never infer G1 globally.
ACCEPTANCE_CELL=no
case "$ROUTE:$SCREEN_STATE" in
  earpiece:foreground|bluetooth:screen-off)
    if [[ "$SOURCE" == voice-call && "$RUNS" -ge 3 && "$CARRIER_MODE" != vowifi ]]; then
      ACCEPTANCE_CELL=yes
    fi ;;
esac
field acceptance_cell "$ACCEPTANCE_CELL"
[[ "$UID_VALUE" == 2000 && -n "$BUILD" && -n "$MODEL" && -n "$API" ]] || {
  echo "error: incomplete or unexpected non-root device identity" >&2
  exit 3
}

if [[ "$ROUTE" == bluetooth ]]; then
  PROFILE="$(prompt_enum "Observed Bluetooth audio profile [classic/le/unknown, Enter = unknown]: " classic le unknown "")"
  field bluetooth_profile "${PROFILE:-unknown}"
fi

GO_COUNT=0
for ((run=1; run<=RUNS; run++)); do
  printf '\n## Run %s\n\n' "$run" >>"$EVIDENCE_FILE"
  echo "---- G1 run $run/$RUNS ----"
  echo "Use a real test call. Keep the two participants in different rooms."
  AGREED="$(prompt_enum "Both participants agreed to this test recording? [yes/no]: " yes no)"
  field both_agreed "$AGREED"
  [[ "$AGREED" == yes ]] || exit 3
  ALONE="$(prompt_enum "All other recorders including OEM recording are off? [yes/no]: " yes no)"
  field other_recorders_off "$ALONE"
  [[ "$ALONE" == yes ]] || exit 3

  if [[ "$ROUTE" == bluetooth ]]; then
    echo "Check that the headset carries the call, not just media. Keep it away from the phone."
  fi
  if [[ "$SCREEN_STATE" == screen-off ]]; then
    echo "Lock the phone before starting. Keep the screen off throughout capture."
  fi
  printf "Confirm the active test call on %s (%s). Press Enter to record..." "$ROUTE" "$SCREEN_STATE"
  IFS= read -r START
  [[ -z "$START" ]] || exit 3
  if (( run == 1 )); then
    trap cleanup_on_exit EXIT
    trap 'exit 130' INT
    trap 'exit 143' TERM
    trap 'exit 129' HUP
    "$PROBE_DIR/cleanup.sh"
  fi
  if SUMMARY="$("$PROBE_DIR/run_capture.sh" "$SOURCE" "$DURATION_SECONDS" "$CHANNELS" | capture_summary)"; then
    CAPTURE_STATUS=0
  else
    CAPTURE_STATUS=$?
  fi
  if [[ "$CAPTURE_STATUS" -ne 0 ]] || ! valid_payload "$SUMMARY"; then
    field capture_status FAIL
    field capture_exit "$CAPTURE_STATUS"
    record_cleanup
    echo "Capture failed or PCM missing, silent or outside duration bounds. Stop and diagnose." >&2
    if [[ "$CAPTURE_STATUS" -eq 0 ]]; then exit 4; fi
    exit "$CAPTURE_STATUS"
  fi
  field capture_status OK

  echo "End the test call before playing anything. Each run uses a separate call."
  ENDED="$(prompt_enum "Call ended? [yes/no/unknown]: " yes no unknown)"
  field call_ended "$ENDED"
  if [[ "$ENDED" != yes ]]; then
    record_cleanup
    field result INCONCLUSIVE
    echo "Stop testing. The call must end before checking recovery or listening." >&2
    exit 7
  fi
  echo "Immediately record and replay a short local voice memo, then delete it."
  MIC_OK="$(prompt_enum "Microphone restored and test memo deleted? [yes/no/unknown]: " yes no unknown)"
  field microphone_restored "$MIC_OK"
  if [[ "$MIC_OK" != yes ]]; then
    record_cleanup
    field result FAIL
    echo "Stop testing. Check microphone recovery and remove any remaining memo." >&2
    exit 8
  fi

  echo "Play the WAV on the phone only. Check both test phrases and overlapping speech."
  ROUTE_OK="$(prompt_enum "Call audio stayed on $ROUTE throughout? [yes/no/unknown]: " yes no unknown)"
  SCREEN_OK="$(prompt_enum "State $SCREEN_STATE maintained throughout (locked if screen-off)? [yes/no/unknown]: " yes no unknown)"
  AUDIBLE="$(prompt_enum "Both participants could hear each other live? [yes/no/unknown]: " yes no unknown)"
  LOCAL_VOICE="$(prompt_enum "Local voice in playback [absent/present/intelligible]: " absent present intelligible)"
  REMOTE_VOICE="$(prompt_enum "Remote voice in playback [absent/present/intelligible]: " absent present intelligible)"
  LEAKAGE="$(prompt_enum "Acoustic leakage concern [yes/no/unknown]: " yes no unknown)"
  field route_confirmed "$ROUTE_OK"
  field screen_confirmed "$SCREEN_OK"
  field live_call_audible "$AUDIBLE"
  field local_voice "$LOCAL_VOICE"
  field remote_voice "$REMOTE_VOICE"
  field acoustic_leakage_concern "$LEAKAGE"

  record_cleanup

  if [[ "$AUDIBLE" == no || "$LOCAL_VOICE" != intelligible || "$REMOTE_VOICE" != intelligible ]]; then
    RUN_RESULT=FAIL
  elif [[ "$ROUTE_OK" != yes || "$SCREEN_OK" != yes || "$LEAKAGE" != no || "$AUDIBLE" != yes ]]; then
    RUN_RESULT=INCONCLUSIVE
  else
    RUN_RESULT=GO
    GO_COUNT=$((GO_COUNT + 1))
  fi
  field result "$RUN_RESULT"
  echo "run_result=$RUN_RESULT cleanup_verified=yes"
  [[ "$AUDIBLE" != no ]] || { echo "Call disrupted. Stop testing and verify the microphone." >&2; exit 6; }
done

printf '\n## Route/state verdict\n\n' >>"$EVIDENCE_FILE"
field successful_runs "$GO_COUNT/$RUNS"
if [[ "$GO_COUNT" -ne "$RUNS" ]]; then
  SESSION_RESULT=NOT_GO
elif [[ "$ACCEPTANCE_CELL" == yes ]]; then
  SESSION_RESULT=ROUTE_GO
else
  SESSION_RESULT=DIAGNOSTIC
fi
field session_result "$SESSION_RESULT"
trap - EXIT INT TERM HUP
echo "session_result=$SESSION_RESULT route=$ROUTE screen_state=$SCREEN_STATE"
echo "Review both required route/state cells together. A single session never closes G1."
