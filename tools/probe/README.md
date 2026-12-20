# ClosedRoom privileged call-audio probe

This directory owns the **pre-app feasibility spike** for G1 in
`docs/workstreams/privileged-call-recorder-v0.md`.

It deliberately uses host ADB only. Do not add embedded ADB, Compose UI, automatic call detection or
product storage here.

## What the probe proves

The only decisive question is whether an `app_process` Java program running as Android shell UID
`2000` can capture intelligible **local (TX) + remote (RX)** speech from a real carrier call on the
target phone without root.

A WAV file is created on the phone under `Downloads/ClosedRoomProbe`. Scripts never `adb pull`
audio. Inspect it on-device and delete it after the verdict.

The first implementation targets Android 12/API 31+ so attribution is explicit. If the target device
is Android 11, treat that as an unresolved compatibility branch rather than silently changing the
experiment.

## Prerequisites

- JDK with `javac` and `jar`.
- Android SDK platform **35** and Build Tools **35.0.0** by default.
- `ANDROID_SDK_ROOT` or `ANDROID_HOME`.
- `adb` authorized for exactly the target phone, or set `ANDROID_SERIAL`.
- Developer options/USB debugging or another ordinary host-ADB connection.

The compile SDK pins can be overridden explicitly with `ANDROID_PLATFORM_API` and
`ANDROID_BUILD_TOOLS_VERSION`, but do not change them merely to obtain a green run.

Run:

```bash
tools/probe/doctor.sh
tools/probe/build_probe.sh
```

`doctor.sh` prints only technical device/build metadata. Do not paste phone numbers, call audio,
pairing codes or other private payloads into issues/logs.

## Repeatable G1 session

For the primary physical gate, prefer the session runner over invoking individual captures manually:

```bash
G1_ROUTE=earpiece \
G1_CARRIER_MODE=unknown \
G1_SCREEN_STATE=foreground \
tools/probe/run_g1_session.sh
```

Run a second session with the Bluetooth headset and screen locked. Select `bluetooth` as the route and `screen-off` as the screen state. Record classic, LE Audio or unknown once, without the device name. Use the same target, build, revision and cellular mode. Before testing, check the microphone with a short local memo and delete it.

Each run needs a separate agreed call. Keep other recorders off. Verify live two-way audio and the actual headset route throughout, away from the handset. Interrupt immediately if either participant loses audio. After hanging up, verify microphone recovery with a new short local memo and delete it. Listen on the phone, optionally with [Audio Lab](../audio-lab/README.md), then close the file before confirming the verdict. Never send audio to the host. The runner records only technical fields and strict categorical answers under `evidence/local/`.

## G1 run

Start with the direct combined call source:

```bash
tools/probe/run_capture.sh voice-call 60 stereo
```

During the 60 seconds:

1. use a normal carrier call;
2. stay on the selected route throughout the run;
3. local speaker says a short fixed phrase;
4. remote speaker answers with a different short fixed phrase;
5. alternate speech and short silences so the two sides are distinguishable.

The host wrapper applies a bounded deadline and attempts to kill the specific probe process if ADB
or the capture blocks. A failed/interrupted run removes its generated WAV. A successful WAV remains
on-device for inspection.

After capture, inspect the WAV **on the phone**. Speakerphone acoustic leakage is not proof of direct
remote capture; a connected headset may be used for media only, so check the call route separately.

Record a verdict using only technical metadata:

| Field | Value |
| --- | --- |
| source revision | |
| model / OEM | |
| Android API / build | |
| ABI | |
| carrier mode | VoLTE / VoWiFi / other / unknown |
| route | earpiece / speaker / headset / Bluetooth |
| screen/background state | |
| probe UID | must be 2000 |
| source | voice-call |
| format | PCM16, 48 kHz, stereo unless changed |
| local voice | absent / present / intelligible |
| remote voice | absent / present / intelligible |
| acoustic leakage concern | yes / no |
| result | GO / FAIL / INCONCLUSIVE |
| bounded error signature | |

Then delete audio:

```bash
tools/probe/cleanup.sh
```

## Diagnostic order after a failure

Do not random-walk through flags.

1. Preserve the exact error/result signature.
2. Verify `uid=2000`, Android API and output byte/signal counters.
3. Retry `voice-call` with `mono` only if initialization/format is implicated.
4. Use `voice-uplink` and `voice-downlink` as discriminating probes, not as an automatic fallback.
5. Use `mic` only as a control that the AudioRecord plumbing itself works.
6. Use `remote-submix` only as an output-capture control; it is not carrier-call proof.
7. Change one dimension at a time: identity/attribution, source, format, route.

After two repairs with the same failure signature, change the diagnostic strategy as required by the
workstream.

## G1 acceptance

Do not close G1 on one lucky sample.

Two independent sessions are required on the target Galaxy A56, using ClosedRoom alone without root. The earpiece control is foreground. The Bluetooth headset session is locked with the screen off. For each, require at least three successful 60–120 s calls. The runner checks the direct combined source, non-root identity, PCM length within one second, nonzero payload, both intelligibility verdicts, live audio, actual route, screen, microphone recovery and cleanup. An unknown transport must still be a confirmed cellular call.

`ROUTE_GO` applies only to the selected route and state. Short sessions, controls, Wi-Fi calling and other states can receive at most `DIAGNOSTIC`. A `NOT_GO`, missing final outcome, failed cleanup or interrupted session never qualifies. Compare both reports against the [workstream](../../docs/workstreams/privileged-call-recorder-v0.md) before recording the G1 decision. The separate 30-minute endurance test is due after G3.

Device-free runner tests use stub processes only. Run `python3 tools/probe/test_g1_session.py`. Missing device evidence stays pending.

## Reference boundary

The shell-context/audio-capture approach is informed by Android framework behavior and
`Genymobile/scrcpy` at commit
`19c1261d2e2cbf2b5e6a71a8b64cc1dd3ede06ac` (Apache-2.0), especially its shell-side direct-audio
capture and `app_process` model.

GPL applications such as ShizuCallRecorder and CallVault remain behavioral/architecture references
only; do not copy their implementation into this probe.
