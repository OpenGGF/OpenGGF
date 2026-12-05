#!/usr/bin/env bash
set -euo pipefail
probe=$(cd "$(dirname "$0")" && pwd)
cd "$probe/../.."
sdk=${ANDROID_HOME:-"$HOME/Android/Sdk"}
build_tools="$sdk/build-tools/37.0.0"
platform="$sdk/platforms/android-36/android.jar"
out="$PWD/target/android/art-feasibility"
engine="$PWD/target/android/openggf-engine-android.jar"
java_tools=${JAVA_HOME:+$JAVA_HOME/bin/}
r8=$(PYTHONPATH=tools/android python3 -c 'from common import tool; print(tool("r8.jar"))')
min_api=$(PYTHONPATH=tools/android python3 -c 'from common import app_min_sdk; print(app_min_sdk())')
mkdir -p "$out"
rm -rf "$out/classes" "$out/dex"
mkdir -p "$out/classes" "$out/dex"
mapfile -t sources < <(find "$probe/src" -name '*.java' | sort)
"${java_tools}javac" --release 17 -cp "$platform:$engine" -d "$out/classes" "${sources[@]}"
"${java_tools}jar" cf "$out/probe.jar" -C "$out/classes" .
mapfile -t d8_vm_options < <(PYTHONPATH=tools/android python3 -c \
  'from common import d8_record_options; print(*d8_record_options(), sep="\n", end="")')
"${java_tools}java" -XX:ActiveProcessorCount=6 -Xmx4g "${d8_vm_options[@]}" \
  -cp "$r8" com.android.tools.r8.D8 \
  --min-api "$min_api" --lib "$platform" --output "$out/dex" "$engine" "$out/probe.jar"
"$build_tools/aapt2" link --min-sdk-version "$min_api" -I "$platform" --manifest "$probe/AndroidManifest.xml" -o "$out/base.apk"
python3 "$probe/pack_apk.py" "$out" "$engine"
"$build_tools/zipalign" -f 4 "$out/base.apk" "$out/aligned.apk"
if [[ ! -f "$out/local.jks" ]]; then
  "${java_tools}keytool" -genkeypair -noprompt -keystore "$out/local.jks" -storepass android \
    -keypass android -alias artprobe -dname 'CN=OpenGGF ART feasibility' -keyalg RSA -validity 365
fi
"$build_tools/apksigner" sign --ks "$out/local.jks" --ks-pass pass:android \
  --out "$out/art-feasibility.apk" "$out/aligned.apk"
