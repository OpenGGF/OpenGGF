#!/usr/bin/env bash
# Build and sign the OpenGGF macOS isolation launcher and worker bundle.
#
# Purpose: produce, in --out DIR,
#     openggf-isolate                      trusted, unsandboxed supervisor (+ reaper)
#     isolation-tier.txt                   "tier=<experimental|release>" and the pinned requirement
#     OpenGGFWorker.app/                   helper bundle, signed WITHOUT entitlements
#       Contents/MacOS/openggf-worker-helper  applies Seatbelt, then execs the JNI host
#       Contents/runtime/                     the worker runtime, sealed in the bundle
#         bin/openggf-jvm                     no entitlements (hardened: cs.allow-jit only)
#         lib/openggf-worker.jar
# The launcher is compiled with a code requirement pinning the exact worker
# bundle build (cdhash) unless --requirement is given, so a modified bundle
# or runtime is refused at launch.
#
# Inputs:
#   --runtime-source DIR  prepared worker runtime (bin/java, JDK files,
#                         lib/openggf-worker.jar); copied, never modified
#   --out DIR             output directory (must not exist, or be one this
#                         script created)
#   --identity ID         codesign identity; default "-" (ad-hoc, CI/dev only)
#   --hardened            sign with the hardened runtime (needs a real
#                         Developer ID; gives the JNI host com.apple.security.cs.allow-jit)
#   --requirement REQ     override the pinned requirement (e.g. a team anchor)
#   --tier TIER           experimental (default) or release. Release is refused
#                         unless --hardened, a real --identity and
#                         --qualification-report are given (platforms.md,
#                         "Isolation tiers").
#   --qualification-report FILE
#                         qualify.py JSON report (macos, PASS) for this source
#                         revision built --hardened and notarized
#
# Origin: seven-phase mod isolation programme, phases 3-5.
set -euo pipefail

here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
runtime_source="" out="" identity="-" hardened=0 requirement="" tier="experimental" qual_report=""
while [[ $# -gt 0 ]]; do
    case "$1" in
        --runtime-source) runtime_source="$2"; shift 2 ;;
        --out) out="$2"; shift 2 ;;
        --identity) identity="$2"; shift 2 ;;
        --hardened) hardened=1; shift ;;
        --requirement) requirement="$2"; shift 2 ;;
        --tier) tier="$2"; shift 2 ;;
        --qualification-report) qual_report="$2"; shift 2 ;;
        *) echo "unknown argument: $1" >&2; exit 2 ;;
    esac
done
[[ "$(uname -s)" == "Darwin" ]] || { echo "build.sh runs on macOS only" >&2; exit 2; }
[[ -n "$runtime_source" && -n "$out" ]] || { echo "need --runtime-source and --out" >&2; exit 2; }
[[ -x "$runtime_source/bin/java" && -f "$runtime_source/lib/server/libjvm.dylib" &&
   -f "$runtime_source/lib/openggf-worker.jar" ]] ||
    { echo "runtime source must contain a linked HotSpot image and the worker JAR" >&2; exit 2; }
java_home="${JAVA_HOME:-$(/usr/libexec/java_home -v 25)}"
[[ -f "$java_home/include/jni.h" && -f "$java_home/include/darwin/jni_md.h" ]] ||
    { echo "Set JAVA_HOME to the JDK 25 used for the worker" >&2; exit 2; }
if [[ $hardened -eq 1 && "$identity" == "-" ]]; then
    echo "--hardened needs a real signing identity: ad-hoc code cannot pass library validation" >&2
    exit 2
fi
case "$tier" in
    experimental) ;;
    release)
        # The releasable tier is gated: it needs a hardened Developer ID build
        # and a passing hosted qualification of that configuration, including
        # the pasteboard/WindowServer, private-scratch and launcher-SIGKILL checks.
        [[ $hardened -eq 1 && "$identity" != "-" ]] ||
            { echo "--tier release needs --hardened and a real --identity" >&2; exit 2; }
        [[ -n "$qual_report" && -f "$qual_report" ]] ||
            { echo "--tier release needs --qualification-report FILE (qualify.py run --platform macos)" >&2; exit 2; }
        [[ -z "$requirement" ]] || { echo "release requires the exact signed worker hash" >&2; exit 2; }
        ;;
    *) echo "--tier must be experimental or release" >&2; exit 2 ;;
esac

marker=".openggf-isolation-build"
if [[ -e "$out" ]]; then
    [[ -f "$out/$marker" ]] || { echo "$out exists and was not created by build.sh" >&2; exit 2; }
    rm -rf "$out"
fi
mkdir -p "$out"
touch "$out/$marker"
out="$(cd "$out" && pwd -P)"

app="$out/OpenGGFWorker.app"
mkdir -p "$app/Contents/MacOS"
cp "$here/Info-worker.plist" "$app/Contents/Info.plist"
ditto --norsrc --noextattr --noqtn "$runtime_source" "$app/Contents/runtime"
# Symlinks are sealed by the signature, but must stay inside the runtime.
rt_real="$(cd "$app/Contents/runtime" && pwd -P)"
while IFS= read -r -d '' link; do
    target="$(realpath "$link" 2>/dev/null || true)"
    if [[ -z "$target" || "$target" != "$rt_real/"* ]]; then
        echo "runtime symlink escapes the bundle: $link -> $target" >&2
        exit 1
    fi
done < <(find "$app/Contents/runtime" -type l -print0)
rm -f "$app/Contents/runtime/.openggf-probe-runtime"

cflags=(-O2 -Wall -Wextra -Werror -mmacosx-version-min=13.0 -fstack-protector-strong -D_FORTIFY_SOURCE=2)
clang "${cflags[@]}" -o "$app/Contents/MacOS/openggf-worker-helper" "$here/src/worker_helper.c"
jvm_host="$app/Contents/runtime/bin/openggf-jvm"
[[ ! -e "$jvm_host" && ! -L "$jvm_host" ]] || { echo "Unexpected pre-existing JVM host" >&2; exit 2; }
clang "${cflags[@]}" -I"$java_home/include" -I"$java_home/include/darwin" \
    -o "$jvm_host" "$here/src/headless_jvm.c"

sign_opts=(--force --sign "$identity" --timestamp=none)
if [[ $hardened -eq 1 ]]; then
    sign_opts=(--force --sign "$identity" --timestamp --options runtime)
fi

# No App Sandbox entitlements anywhere: the helper applies a Seatbelt profile
# itself. Only the headless JNI host can carry the JIT entitlement.
# Sign every Mach-O in the runtime, innermost first.
while IFS= read -r -d '' f; do
    if file -b "$f" | grep -q "Mach-O"; then
        if [[ $hardened -eq 1 && "$f" == "$jvm_host" ]]; then
            codesign "${sign_opts[@]}" --entitlements "$here/entitlements/worker-java-hardened.entitlements" "$f"
        else
            codesign "${sign_opts[@]}" "$f"
        fi
    fi
done < <(find "$app/Contents/runtime" -type f -print0)

codesign "${sign_opts[@]}" --identifier com.openggf.isolation.worker "$app"
codesign --verify --strict --deep --verbose=2 "$app"

if [[ -z "$requirement" ]]; then
    cdhash="$(codesign -dvvv "$app" 2>&1 | sed -n 's/^CDHash=//p' | head -n 1)"
    [[ "$cdhash" =~ ^[0-9a-f]{40}$ ]] || { echo "could not read worker cdhash" >&2; exit 1; }
    requirement="identifier \"com.openggf.isolation.worker\" and cdhash H\"$cdhash\""
fi
printf '%s\n' "$requirement" > "$out/worker-requirement.txt"

# The requirement is a C string literal: escape backslashes and quotes.
req_c="${requirement//\\/\\\\}"
req_c="${req_c//\"/\\\"}"
clang "${cflags[@]}" -DOPENGGF_WORKER_REQUIREMENT="\"$req_c\"" -DOPENGGF_ISOLATION_TIER="\"$tier\"" \
    -o "$out/openggf-isolate" \
    "$here/src/launcher.c" -framework Security -framework CoreFoundation
codesign "${sign_opts[@]}" "$out/openggf-isolate"
if [[ "$tier" == "release" ]]; then
    python3 -I "$here/../windows/probe/qualify.py" verify-release --platform macos \
        --report "$qual_report" --launcher "$out/openggf-isolate"
fi
printf 'tier=%s\nrequirement=%s\n' "$tier" "$requirement" > "$out/isolation-tier.txt"

echo "launcher:     $out/openggf-isolate"
echo "runtime arg:  $app/Contents/runtime"
echo "requirement:  $requirement"
echo "tier:         $tier"
