#!/usr/bin/env bash
set -eu
# Usage: tests/build.sh BUILD_TOOLS ANDROID_JAR LAUNCHER_APK TEST_APK
base="$(cd "$(dirname "$0")" && pwd)"
tools="$1"
android="$2"
stage="$(mktemp -d)"
trap 'rm -rf "$stage"' EXIT
mkdir "$stage/classes" "$stage/dex"
"$tools/aapt2" link -I "$android" --manifest "$base/AndroidManifest.xml" -o "$stage/test.apk"
javac --release 8 -classpath "$android" -d "$stage/classes" "$base/DashboardTest.java"
"$tools/d8" --min-api 29 --lib "$android" --output "$stage/dex" "$stage"/classes/ai/portal/heymuse/dashboardtest/*.class
unzip -q "$3" 'classes*.dex' -d "$stage"
count=$(find "$stage" -maxdepth 1 -name 'classes*.dex' | wc -l)
mv "$stage/dex/classes.dex" "$stage/classes$((count+1)).dex"
(cd "$stage" && zip -q test.apk classes*.dex)
"$tools/zipalign" -f 4 "$stage/test.apk" "$stage/aligned.apk"
"$tools/apksigner" sign --ks "${HEY_MUSE_KEYSTORE:?}" --ks-key-alias androiddebugkey --ks-pass pass:android --key-pass pass:android --out "$4" "$stage/aligned.apk"
