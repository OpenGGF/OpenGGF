#!/usr/bin/env bash
# Reproduce the two-process stage 1 comparison. This launcher accepts case names only.
set -euo pipefail
umask 077
cd "$(dirname "$0")/../.."
lab=tools/snapshots
if (($# == 0)); then
    echo "Usage: $0 s1|s2|s3k|scd|<name from holdouts.txt> [...]" >&2
    exit 2
fi
for name do
    case "$name" in
        s1|s2|s3k|scd) ;;
        *) awk -v key="$name" '$1 == key {found=1} END {exit !found}' "$lab/holdouts.txt" ||
            { echo "Unknown case" >&2; exit 2; } ;;
    esac
done
T=$(mktemp -d "$HOME/scratch/agent-tmp/runtime/task-XXXXXXXX")
export T TMPDIR="$T"
trap 'rm -rf -- "$T"' EXIT
export ALSOFT_DRIVERS=null PULSE_SERVER=/dev/null OPENGGF_DISCORD_PRESENCE=off LP_NUM_THREADS=2
unset DISPLAY WAYLAND_DISPLAY
export JAVA_TOOL_OPTIONS="-Djava.io.tmpdir=$T -XX:ActiveProcessorCount=3 -Xmx2500m"
MEDIA=$(dirname "$(git rev-parse --path-format=absolute --git-common-dir)")
export MEDIA
# The lab is pinned to these four stock sources. Do not search, rename or stage media.
agent-run --cores 1 --mem 64M --est 2s -- bash -c 'cd "$MEDIA" && sha1sum --check -' <<'MEDIA_IDS'
69e102855d4389c3fd1a8f3dc7d193f8eee5fe5b  s1.gen
8bca5dcef1af3e00098666fd892dc1c2a76333f9  s2.gen
cfbf98c36c776677290a872547ac47c53d2761d6  s3k.gen
2204960425e0f338d038cfc1ac98de6cb003eede  Sonic CD (USA).chd
MEDIA_IDS
cp="$T:target/classes:target/test-classes:$(cat target/spike-cp)"
agent-run --cores 3 --mem 300M --est 2s -- javac -proc:none -cp "$cp" -d "$T" "$lab"/*.java
BUILD="$(git rev-parse HEAD)/$(sha256sum "$lab"/*.{java,txt,sh} | sha256sum | cut -d' ' -f1)"
export BUILD
phase() {
    local main=$1 name=$2 mode=$3 log="$T/$2-$3.log"
    echo "$name $mode"
    if ! agent-run --cores 3 --mem 1050M --vram 96M --est 12s -- java -Xmx850m \
        -Duser.home="$T" -Dopenggf.headless.gl=surfaceless-egl -cp "$cp" \
        "com.openggf.tools.$main" "$name" "$mode" >"$log" 2>&1; then
        grep -E '^(AT |RESULT |DIFF |Exception in thread|Caused by:)' "$log" || tail -20 "$log"
        return 1
    fi
    grep -E '^(TEAM |AT |SAVE |COST |RESULT |DIFF )' "$log"
    grep -q '^RESULT ' "$log" && ! grep -q '^DIFF ' "$log"
}
failed=0
for name do
    case "$name" in
        s1|s2|s3k|scd) main=SnapshotTrial ;;
        *) main=Holdout ;;
    esac
    if ! phase "$main" "$name" write || ! phase "$main" "$name" read; then
        failed=1
    elif [[ $name == twice ]]; then
        phase "$main" "$name" again || failed=1
    fi
done
exit "$failed"
