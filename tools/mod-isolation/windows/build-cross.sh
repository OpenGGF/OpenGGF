#!/usr/bin/env bash
# Cross-compile the Windows isolation launcher from Linux with zig (MinGW-w64
# headers) at -Wall -Wextra -Werror. A compile gate for Linux developers; the
# shipped binary is built natively with build.ps1 (MSVC). The output cannot
# qualify isolation: Wine does not implement AppContainer or Job Object
# enforcement, so run qualify.py on real Windows.
# Inputs: [output .exe path] (default ./build/openggf-isolate.exe).
# Origin: seven-phase mod isolation programme, phases 3-5.
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
out="${1:-$here/build/openggf-isolate.exe}"
mkdir -p "$(dirname "$out")"
zig cc -target x86_64-windows-gnu -O2 -Wall -Wextra -Werror -Wno-cast-function-type \
    "$here/src/openggf_isolation_launcher.c" -o "$out" \
    -luserenv -lbcrypt -lshell32 -lole32 -luser32 -ladvapi32
echo "$out"
