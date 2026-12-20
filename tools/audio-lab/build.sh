#!/usr/bin/env bash
# Device-free diagnostics, with an ephemeral test certificate only.
set -euo pipefail
cd "$(dirname "$0")"
sdk="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
bt="$sdk/build-tools/35.0.0"
platform="$sdk/platforms/android-35/android.jar"
[[ -x "$bt/d8" && -f "$platform" ]] || { echo "Android SDK 35 and Build Tools 35.0.0 required" >&2; exit 2; }
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
mkdir -p "$tmp"/{classes,fixture,dex,tests} build
javac --release 11 -encoding UTF-8 -d "$tmp/tests" src/Signal.java test/SignalTest.java
java -Xmx32m -cp "$tmp/tests" app.closedroom.audiolab.SignalTest
python3 test/stereo.py "$tmp/fixture/stereo.wav"
javac --release 11 -encoding UTF-8 -cp "$platform" -d "$tmp/classes" src/*.java
"$bt/d8" --min-api 29 --lib "$platform" --output "$tmp/dex" "$tmp"/classes/app/closedroom/audiolab/*.class
"$bt/aapt2" compile --dir res -o "$tmp/res.zip"
"$bt/aapt2" link -I "$platform" --manifest AndroidManifest.xml -A "$tmp/fixture" -0 wav \
  -o "$tmp/app.apk" "$tmp/res.zip"
(cd "$tmp/dex" && zip -q "$tmp/app.apk" classes.dex)
"$bt/zipalign" -f 4 "$tmp/app.apk" "$tmp/aligned.apk"
keytool -genkeypair -alias lab -keystore "$tmp/test.jks" -storepass android -keypass android \
  -keyalg RSA -keysize 3072 -validity 365 -dname "CN=ClosedRoom Lab Test"
apk="$tmp/ClosedRoom-AudioLab-0.4.1.apk"
"$bt/apksigner" sign --ks "$tmp/test.jks" --ks-pass pass:android --out "$apk" "$tmp/aligned.apk"
"$bt/apksigner" verify --verbose "$apk"
"$bt/zipalign" -c 4 "$apk"
"$bt/aapt" dump xmltree "$apk" AndroidManifest.xml >"$tmp/manifest"
[[ "$(grep -c uses-permission "$tmp/manifest")" == 1 ]]
grep -q android.permission.RECORD_AUDIO "$tmp/manifest"
grep -q 'android.intent.action.SEND' "$tmp/manifest"
unzip -tq "$apk"
mv "$apk" build/
echo "Verified build/ClosedRoom-AudioLab-0.4.1.apk"

# Same disposable signing key for the companion instrumentation APK.
javac --release 11 -encoding UTF-8 -cp "$platform" -d "$tmp/tests" test/LabSmoke.java
"$bt/d8" --min-api 29 --lib "$platform" --output "$tmp/dex" "$tmp"/tests/app/closedroom/audiolab/test/*.class
"$bt/aapt2" link -I "$platform" --manifest test/AndroidManifest.xml -o "$tmp/test.apk"
(cd "$tmp/dex" && zip -q "$tmp/test.apk" classes.dex)
"$bt/zipalign" -f 4 "$tmp/test.apk" "$tmp/test-aligned.apk"
"$bt/apksigner" sign --ks "$tmp/test.jks" --ks-pass pass:android --out "$tmp/smoke.apk" "$tmp/test-aligned.apk"
"$bt/apksigner" verify "$tmp/smoke.apk"
mv "$tmp/smoke.apk" build/
