#!/usr/bin/env bash
set -euo pipefail

project="$(cd "$(dirname "$0")" && pwd)"
if [[ $# != 5 ]]; then
    echo "Usage: $0 BUILD_TOOLS ANDROID_JAR JAVA_HOME DEPENDENCIES OUTPUT_APK" >&2
    exit 2
fi
tools="$1"
android="$2"
export JAVA_HOME="$3"
export PATH="$JAVA_HOME/bin:$PATH"
dependencies="$4"
output="$5"
gadget_deps="${MUSE_GADGET_DEPS:?Set MUSE_GADGET_DEPS to the directory of Muse Gadget build libraries}"
gadget_runtime=("$gadget_deps/kotlin-stdlib.jar" "$gadget_deps/okhttp.jar"
    "$gadget_deps/okio-jvm.jar" "$gadget_deps/bcprov-jdk15to18.jar"
    "$gadget_deps/bcpkix-jdk15to18.jar" "$gadget_deps/bcutil-jdk15to18.jar" "$gadget_deps/nanohttpd.jar")
stage="$(mktemp -d)"
trap 'rm -rf "$stage"' EXIT
qr_decoder="$gadget_deps/zxing-core.jar"
mkdir -p "$stage"/{classes,assets,package,dex}

for library in vosk jna; do
    unzip -p "$dependencies/$library.aar" classes.jar > "$stage/$library.jar"
    unzip -qo "$dependencies/$library.aar" 'jni/arm64-v8a/*' -d "$stage"
done
mv "$stage/jni" "$stage/package/lib"
cp "$dependencies/model.zip" "$stage/assets/vosk-model.zip"
cp -R "$project/assets/." "$stage/assets/"
cp "$project/THIRD_PARTY.md" "$stage/assets/"
cp "$project/LICENSE-Apache-2.0.txt" "$stage/assets/"
cp "$project/vendor/portal-muse/NOTICE" "$stage/assets/PORTAL-MUSE-NOTICE.txt"

"$tools/aapt2" compile --dir "$project/res" -o "$stage/resources.zip"
"$tools/aapt2" link -I "$android" --manifest "$project/AndroidManifest.xml" \
    -A "$stage/assets" -0 zip "$stage/resources.zip" -o "$stage/resources.apk"

find "$project/src/gadget" "$project/vendor/portal-muse" -name '*.kt' > "$stage/kotlin.txt"
gadget_classpath="$(IFS=:; echo "${gadget_runtime[*]}")"
java -cp "$gadget_deps/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
    -no-stdlib -no-reflect -jvm-target 1.8 -classpath "$android:$gadget_classpath:$gadget_deps/annotations.jar" \
    -d "$stage/gadget.jar" @"$stage/kotlin.txt"

find "$project/src" -name '*.java' > "$stage/sources.txt"
javac --release 8 -encoding UTF-8 -classpath "$android:$stage/vosk.jar:$stage/jna.jar:$stage/gadget.jar:$gadget_classpath:$qr_decoder" \
    -d "$stage/classes" @"$stage/sources.txt"
jar cf "$stage/helper.jar" -C "$stage/classes" .
"$tools/d8" --min-api 29 --lib "$android" --output "$stage/dex" \
    "$stage/helper.jar" "$stage/vosk.jar" "$stage/jna.jar" "$stage/gadget.jar" "$qr_decoder" "${gadget_runtime[@]}"
cp "$stage/dex/"*.dex "$stage/package/"
cp "$stage/resources.apk" "$stage/unsigned.apk"
(cd "$stage/package" && zip -q -r "$stage/unsigned.apk" .)
"$tools/zipalign" -f 4 "$stage/unsigned.apk" "$stage/aligned.apk"

signing_key="${HEY_MUSE_KEYSTORE:?Set HEY_MUSE_KEYSTORE to a local signing keystore}"
alias_name="${HEY_MUSE_KEY_ALIAS:-androiddebugkey}"
password=pass:android
if [[ "$alias_name" != androiddebugkey ]]; then
    password="file:${HEY_MUSE_PASSWORD_FILE:?Set the private signing password file}"
fi
"$tools/apksigner" sign --v4-signing-enabled false --ks "$signing_key" --ks-key-alias "$alias_name" \
    --ks-pass "$password" --out "$output" "$stage/aligned.apk"
"$tools/apksigner" verify "$output"
