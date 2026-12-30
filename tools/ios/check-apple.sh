#!/usr/bin/env bash
# OpenGGF #1333. Link both Apple targets, then run the app in a fresh simulator.
set -euo pipefail
case "$#:${1-}" in
  0:) variant=ios-probe; expected=0 ;;
  1:--engine|4:--engine) variant=ios-engine; expected='engine 0'; shift ;;
  *) echo "Usage: $0 [--engine]" >&2; exit 2 ;;
esac
if [[ $# -gt 0 && ${1-} != --benchmark ]]; then exit 2; fi
tools=$(cd "$(dirname "$0")" && pwd)
cd "$tools/../../target/$variant"
unset SIMCTL_CHILD_OPENGGF_EHZ_IMAGE SIMCTL_CHILD_OPENGGF_EHZ_REWIND
project=OpenGGFProbe.xcodeproj
bundle=org.openggf.ios.probe
build() {
  local sdk=$1
  shift
  xcodebuild -quiet -project "$project" -target OpenGGFProbe -configuration Debug \
    -sdk "$sdk" "CONFIGURATION_BUILD_DIR=$PWD/$sdk" "OBJROOT=$PWD/build" \
    "PRODUCT_BUNDLE_IDENTIFIER=$bundle" "$@" build
  local app="$sdk/OpenGGFProbe.app/OpenGGFProbe"
  xcrun vtool -show-build "$app"
  if [[ "$variant" == ios-engine ]]; then
    # Check the linked image. The no-media entry alone proves nothing about the game loop.
    xcrun nm -gU "$app" | awk '
      $NF == "_openggf_headless" { benchmark=1; print }
      $NF == "_openggf_startup"  { startup=1; print }
      END { if (!benchmark || !startup) { print "Missing headless entry point"; exit 1 } }'
  fi
}

# The device job only links. Keep Apple IDs and provisioning out of CI.
build iphoneos CODE_SIGNING_ALLOWED=NO
build iphonesimulator CODE_SIGN_IDENTITY=-
device=$(xcrun simctl create "OpenGGF Probe" com.apple.CoreSimulator.SimDeviceType.iPhone-16)
cleanup() {
  xcrun simctl shutdown "$device" || true
  xcrun simctl delete "$device"
}
trap cleanup EXIT
xcrun simctl bootstatus "$device" -b
xcrun simctl install "$device" iphonesimulator/OpenGGFProbe.app
container=$(xcrun simctl get_app_container "$device" "$bundle" data)
xcrun simctl launch --stdout="$container/tmp/stdout.log" --stderr="$container/tmp/stderr.log" "$device" "$bundle"
logs() {
  for path in "$container/tmp/stdout.log" "$container/tmp/stderr.log"; do
    if [[ -f "$path" ]]; then tail -80 "$path"; fi
  done
}
for ((i=0; i<90; ++i)); do
  if [[ -f "$container/tmp/probe-result" ]]; then
    logs
    result=$(cat "$container/tmp/probe-result")
    echo "OpenGGF Simulator result $result"
    [[ "$result" == "$expected" ]] || exit 1
    if [[ "$variant" == ios-engine ]]; then
      python3 "$tools/headless/private_benchmark.py" "$device" "$bundle" "$container/tmp" "$@"
    fi
    exit 0
  fi
  sleep 1
done
echo "No result after 90 seconds. Check the simulator logs for an app crash." >&2
logs
xcrun simctl spawn "$device" log show --style compact --last 2m --predicate 'process == "OpenGGFProbe"' | tail -80
exit 1
