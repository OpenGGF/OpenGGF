#!/usr/bin/env bash
# usage: v637-run-native.sh <inputs> ; replays a P1 route natively from the MHZ1 Data Select inlet (Sonic+Tails)
set -euo pipefail
BH=${OPENGGF_ROOT:?main checkout}/docs/BizHawk-2.11-linux-x64
D="${MHZ_NATIVE_DIR:?task scratch dir}"
export MONO_PATH="$BH/dll:${OPENGGF_ROOT:?main checkout}/tools/tracechaser/bizhawk-headless/bin/Release"
export LD_LIBRARY_PATH="$BH/dll"
export BIZHAWK_HOME="$BH"
unset DISPLAY
exec mono "$D/MhzNative.exe" "${OPENGGF_ROOT:?main checkout}/Sonic and Knuckles & Sonic 3 (W) [!].gen" "$D/v637-sync.bk2" "$1" "$2"
