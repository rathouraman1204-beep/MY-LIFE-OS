#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${ANDROID_HOME:?Set ANDROID_HOME to an Android SDK with platform 35 and build-tools 35.0.0}"
: "${LIFEOS_KEYSTORE:?Set LIFEOS_KEYSTORE to your private signing keystore}"
: "${LIFEOS_STORE_PASS:?Set LIFEOS_STORE_PASS to the keystore password}"
tools="$ANDROID_HOME/build-tools/35.0.0"
platform="$ANDROID_HOME/platforms/android-35/android.jar"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir -p "$work/classes" "$work/generated" "$work/dex" android/out
VITE_DIRECT_ANDROID=1 npm run build
"$tools/aapt2" compile --dir android/res -o "$work/res.zip"
"$tools/aapt2" link -I "$platform" --manifest android/AndroidManifest.xml --java "$work/generated" -A dist -o "$work/base.apk" "$work/res.zip"
mapfile -t sources < <(find android/src "$work/generated" -name '*.java')
java com.sun.tools.javac.Main -source 8 -target 8 -bootclasspath "$platform" -classpath "$tools/core-lambda-stubs.jar" -d "$work/classes" "${sources[@]}"
(cd "$work/classes" && zip -qr "$work/classes.jar" .)
"$tools/d8" --min-api 26 --lib "$platform" --output "$work/dex" "$work/classes.jar"
(cd "$work/dex" && zip -q "$work/base.apk" classes.dex)
"$tools/zipalign" -f 4 "$work/base.apk" "$work/aligned.apk"
"$tools/apksigner" sign --ks "$LIFEOS_KEYSTORE" --ks-key-alias lifeos --ks-pass env:LIFEOS_STORE_PASS --out android/out/LIFE-OS.apk "$work/aligned.apk"
"$tools/apksigner" verify --verbose android/out/LIFE-OS.apk
