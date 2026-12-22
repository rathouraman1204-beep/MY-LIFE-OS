#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${ANDROID_HOME:?Set ANDROID_HOME to an Android SDK with platform 35 and build-tools 35.0.0}"
: "${LIFEOS_KEYSTORE:?Set LIFEOS_KEYSTORE to your private signing keystore}"
: "${LIFEOS_STORE_PASS:?Set LIFEOS_STORE_PASS to the keystore password}"
tools="$ANDROID_HOME/build-tools/35.0.0"
mkdir -p android/out
VITE_DIRECT_ANDROID=1 npm run build
# AndroidX WorkManager needs its manifest, transitive dependencies and resources merged.
gradle -p android -PlifeApplicationId="${LIFEOS_APPLICATION_ID:-life.os.mobile}" assembleRelease
mapfile -t apks < <(find android/build/outputs/apk/release -maxdepth 1 -name '*-release-unsigned.apk')
[[ ${#apks[@]} == 1 ]] || { echo 'Expected one unsigned release APK' >&2; exit 1; }
apk="${apks[0]}"
"$tools/zipalign" -c 4 "$apk"
"$tools/apksigner" sign --ks "$LIFEOS_KEYSTORE" --ks-key-alias lifeos --ks-pass env:LIFEOS_STORE_PASS --out android/out/LIFE-OS.apk "$apk"
"$tools/apksigner" verify --verbose android/out/LIFE-OS.apk
