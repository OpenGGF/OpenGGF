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
asm=$(PYTHONPATH=tools/android python3 -c 'from common import tool; print(tool("asm.jar"))')
mkdir -p "$out"
rm -rf "$out/classes" "$out/dex"
mkdir -p "$out/classes" "$out/dex"
mkdir -p "$out/generated/org/lwjgl/glfw"
glfw_jar=$(tr ':' '\n' < target/cp.txt | sed -n '/\/lwjgl-glfw-[0-9.]*\.jar$/p')
{
  echo 'package org.lwjgl.glfw; public final class GLFW {'
  "${java_tools}javap" -constants -classpath "$glfw_jar" org.lwjgl.glfw.GLFW |
    sed -n '/public static final int GLFW_KEY_/p'
  echo '}'
} > "$out/generated/org/lwjgl/glfw/GLFW.java"
mapfile -t sources < <(find "$probe/src" -name '*.java' | sort)
"${java_tools}javac" --release 17 -cp "$platform:$engine" -d "$out/classes" "${sources[@]}" "$out/generated/org/lwjgl/glfw/GLFW.java"
"${java_tools}jar" cf "$out/probe.jar" -C "$out/classes" .
"${java_tools}java" -cp "$asm" "$probe/ProbeJar.java" "$engine" "$out/art-engine.jar"
"${java_tools}java" -XX:ActiveProcessorCount=6 -Xmx4g -Dcom.android.tools.r8.emitRecordAnnotationsInDex=true \
  -cp "$r8" com.android.tools.r8.D8 \
  --min-api 34 --lib "$platform" --output "$out/dex" "$out/art-engine.jar" "$out/probe.jar"
"$build_tools/aapt2" link -I "$platform" --manifest "$probe/AndroidManifest.xml" -o "$out/base.apk"
python3 "$probe/pack_apk.py" "$out" "$out/art-engine.jar"
"$build_tools/zipalign" -f 4 "$out/base.apk" "$out/aligned.apk"
if [[ ! -f "$out/local.jks" ]]; then
  "${java_tools}keytool" -genkeypair -noprompt -keystore "$out/local.jks" -storepass android \
    -keypass android -alias artprobe -dname 'CN=OpenGGF ART feasibility' -keyalg RSA -validity 365
fi
"$build_tools/apksigner" sign --ks "$out/local.jks" --ks-pass pass:android \
  --out "$out/art-feasibility.apk" "$out/aligned.apk"
