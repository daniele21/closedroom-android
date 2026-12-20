# ClosedRoom Audio Lab 0.4

An optional Android diagnostic for listening to an agreed test call **after hang-up**. The [G1 runner](../probe/README.md) remains the evidence owner. This tool is independent of the recorder, needs no Samsung application, no root and no elevated permissions. It can attempt a foreground acoustic recording with the ordinary microphone. It has a separate package from Lab 0.1/0.2/0.3 and from the future product.

## Hands-free acoustic trial

Select Registra in vivavoce. Agree the trial with the other participant, enable speakerphone in the phone app, then return to the lab and explicitly start. Keep the screen open and alternate two phrases. The system can deny or silence MIC during a carrier call. Acoustic echo cancellation can remove the remote voice even with a nonzero meter. No automatic route change, direct line access or fallback. A speakerphone result never qualifies G1.

Stop before hanging up. Pausing the activity or reaching 120 seconds also stops the attempt. A detected muted input or no signal for the initial five seconds aborts it. A completed trial remains as one private M4A in no-backup storage until deleted. The app removes unfinished files at next launch. Hang up, review both phrases on the phone and delete the trial before starting another. Neither the file nor the meter certifies both voices.

## Bluetooth and microphone recovery

Use Controlla Bluetooth to inspect the communication route reported by Android 12+ without changing it. The system can return a default or unknown route. A connected headset cannot prove capture. This APK lacks privileged call audio access. It cannot replace G1.

After hang-up, explicitly start a microphone check in normal audio mode. Both microphone tests need microphone permission. The user must press again after granting access. Speak for up to ten seconds, stop, replay and delete. The temporary file is unlinked before recording. Leaving the activity releases the memo and entering call mode interrupts the check. The platform selects the microphone. No test result certifies a particular input device.

## On the phone

1. Check the synthetic stereo control with headphones at low volume. You should hear a low tone on the left and a higher tone on the right, alternating every second. Each side has 50% silence. The channel buttons adjust playback balance, which can be affected by mono output settings.
2. After hanging up and verifying microphone recovery, choose a local probe WAV or share a trusted local audio file into the lab. Keep the original on the phone and avoid cloud document providers. Use the same connected headset to listen at low volume.
3. Listen for both distinct phrases, then check overlap. Compare elapsed seconds with the requested duration. Separate channel playback is optional. No metric here verifies the actual Bluetooth route, direction, number of speakers or intelligibility.
4. Close the recording before the probe runner cleans up. Closing the player releases its resources. It does not delete the source. Saving a text report is optional. Use a private local folder and remove it when finished.

## Interpretation and boundaries

- First audio track only. The probe produces 48 kHz PCM16 WAV. Local platform decoders can also supply PCM16 for other formats. Unsupported channel layouts, failed decodes or invalid frames produce a visible error. A decoded prefix may be shorter than expected. Compare the duration and listen through the end.
- Statistics use decoded frames. Duration is frame count divided by sample rate. Each channel shows a peak envelope and full-track RMS in dBFS. The silence estimate counts frames in 20 ms windows below −50 dBFS, including the final partial window. This is a diagnostic threshold, not a speech classifier.
- Stereo statistics include exact equality of decoded samples and signed zero-lag Pearson correlation. A constant channel has undefined correlation. Absolute correlation ≥0.995 flags potential redundancy, including polarity inversion. A duplicated stereo mix can still contain both voices. A silent channel is not evidence that a specific participant was silent.
- Up to 512 peak bins per channel. Analysis is off the UI thread, bounded at 60 minutes plus one second of timing tolerance or 512 MiB decoded, whichever comes first. The decode loop checks a two-minute deadline between operations. Closing interrupts processing. Playback pauses when the app leaves the foreground. Results are transient.
- Optional RECORD_AUDIO only. No backup, call log, digital call stream, tracking, audio export or automatic transfer. Local file picker, explicit confirmation for incoming shares. The optional report contains only technical measurements, expected length if entered and unverified voice/route labels. No path, identifiers, waveform, text or audio. A user-selected file provider is external to this app.

## Device-free and emulator verification

From the repository root, with JDK 17, Android SDK Platform 35, Build Tools 35.0.0, Python 3, zip and unzip, set ANDROID_HOME and run `tools/audio-lab/build.sh`. This runs synthetic JVM assertions including 30 minutes at 48 kHz under a 32 MiB heap, builds the lab, checks the microphone-only permission list, alignment and signature, and builds a matching instrumentation package. Outputs are local in `tools/audio-lab/build/`. Each build uses an ephemeral test key. Reinstalling a different build may require removing the old lab package.

Run `tools/audio-lab/test/emulator.sh` against a clean disposable Android emulator with adb on PATH. The test checks the restricted audio status, opens the packaged synthetic control, checks duration, silence, playback controls and duration comparison, closes the file, and uninstalls both packages. No call, device recording, audio extraction or display capture. This assertion-only diagnostic harness cannot replace the physical call test or the product's later release evidence.
