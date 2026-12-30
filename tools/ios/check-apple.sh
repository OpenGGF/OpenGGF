#!/usr/bin/env bash
# OpenGGF #1333. Link both Apple targets, then run the app in a fresh simulator.
set -euo pipefail
cd "$(dirname "$0")/../../target/ios-probe"
project=OpenGGFProbe.xcodeproj
bundle=org.openggf.ios.probe
build() {
  local sdk=$1
  shift
  xcodebuild -quiet -project "$project" -target OpenGGFProbe -configuration Debug \
    -sdk "$sdk" "CONFIGURATION_BUILD_DIR=$PWD/$sdk" "OBJROOT=$PWD/build" \
    "PRODUCT_BUNDLE_IDENTIFIER=$bundle" "$@" build
  xcrun vtool -show-build "$sdk/OpenGGFProbe.app/OpenGGFProbe"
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
xcrun simctl launch "$device" "$bundle"
for ((i=0; i<90; ++i)); do
  if [[ -f "$container/tmp/probe-result" ]]; then
    result=$(cat "$container/tmp/probe-result")
    echo "OpenGGF Simulator result $result"
    [[ "$result" == "0" ]] && exit 0
    exit 1
  fi
  sleep 1
done
echo "No result after 90 seconds. Check the simulator logs for an app crash." >&2
xcrun simctl spawn "$device" log show --style compact --last 2m --predicate 'process == "OpenGGFProbe"' | tail -80
exit 1
