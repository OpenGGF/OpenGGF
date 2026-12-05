#!/usr/bin/env bash
set -euo pipefail
probe=$(cd "$(dirname "$0")" && pwd)
cd "$probe/../.."
out="$PWD/target/android/art-feasibility"
pkg=com.openggf.android.artprobe
mode=${1:?desktop or emulator serial}
roms=("${2:?S1 ROM}" "${3:?S2 ROM}" "${4:?S3K ROM}")
games=(s1 s2 s3k)
fm_modes=(off fast accurate)
if [[ $# -ge 5 ]]; then fm_modes=("$5"); fi
if [[ $# -ge 6 ]]; then
  case "$6" in s1) selected=0;; s2) selected=1;; s3k) selected=2;; *) exit 2;; esac
fi
result="$out/$mode${ART_PROBE_RESULT_SUFFIX:-}"
mkdir -p "$result"

if [[ "$mode" == desktop ]]; then
  java="${JAVA_HOME:+$JAVA_HOME/bin/}java"
  classpath="$PWD/target/classes:$(cat target/cp.txt):$out/classes"
  desktop_config="$result/working-directory"
  mkdir -p "$desktop_config"
  for index in "${!roms[@]}"; do roms[index]=$(realpath -- "${roms[index]}"); done
else
  adb=("${ANDROID_HOME:-$HOME/Android/Sdk}/platform-tools/adb" -s "$mode")
  cleanup() {
    "${adb[@]}" shell run-as "$pkg" rm -f files/s1.gen files/s2.gen files/s3k.gen
    "${adb[@]}" uninstall "$pkg"
  }
  "${adb[@]}" install --no-incremental -r "${ART_PROBE_APK:-$out/art-feasibility.apk}"
  trap cleanup EXIT
  "${adb[@]}" shell run-as "$pkg" mkdir -p files
  for index in "${!games[@]}"; do
    "${adb[@]}" shell -T "run-as $pkg sh -c 'cat > files/${games[index]}.gen'" < "${roms[index]}"
  done
fi

frames=${ART_PROBE_FRAMES:-3600}
rewind_modes=(false true)
if [[ -n ${ART_PROBE_REWIND:-} ]]; then rewind_modes=("$ART_PROBE_REWIND"); fi
failed=0
for index in "${!games[@]}"; do
  if [[ -n ${selected:-} && $index != "$selected" ]]; then continue; fi
  game=${games[index]}
  for fm in "${fm_modes[@]}"; do
    for rewind in "${rewind_modes[@]}"; do
      name="$game-$fm-$rewind"
      log="$result/$name.log"
      if [[ "$mode" == desktop ]]; then
        (cd "$desktop_config" &&
          "$java" -Xmx512m "-Xlog:gc:file=$result/$name.gc" -cp "$classpath" \
            com.openggf.tools.ArtFeasibilityProbe "${roms[index]}" "$result" "$game" "$fm" "$rewind" "$frames") > "$log" 2>&1
      else
        # Collect process-tagged GC messages and frame-window markers without clearing global logs.
        since=$("${adb[@]}" shell date "'+%m-%d %H:%M:%S.000'" | tr -d '\r')
        if [[ ${ART_PROBE_TRACE:-0} == 1 ]]; then
          "${adb[@]}" shell atrace --async_start -b 16384 -a "$pkg" dalvik > /dev/null
        fi
        "${adb[@]}" shell am instrument -w -e game "$game" -e fm "$fm" -e rewind "$rewind" -e frames "$frames" \
          "$pkg/.ProbeInstrumentation" > "$log"
        if [[ ${ART_PROBE_TRACE:-0} == 1 ]]; then
          "${adb[@]}" shell atrace --async_stop -a "$pkg" dalvik > "$result/$name.atrace"
        fi
        "${adb[@]}" logcat -d -T "$since" -v threadtime > "$result/$name.logcat"
        if ! grep -q "^${name} frames=$frames " "$log"; then
          cat "$log" >&2
          failed=1
          continue
        fi
        "${adb[@]}" exec-out run-as "$pkg" cat "files/$name.csv" > "$result/$name.csv"
      fi
      grep "^${name} frames=$frames " "$log"
    done
  done
done
exit "$failed"
