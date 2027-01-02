#!/usr/bin/env bash
# Run from the checkout root. See tools/testing/README.md for the private recording inputs.
set -euo pipefail
: "${COOP_ART:?Set COOP_ART to the directory containing inputs/*.pads}"
: "${AGENT_RUN_LEASE_FD:?Run through agent-run}"
dest="${1:?Specify a new results directory}"
if [[ -e "$dest" ]]; then echo "Choose a new output path" >&2; exit 2; fi
dir="$(dirname "$0")"
scratch="$(mktemp -d "$HOME/scratch/agent-tmp/runtime/task-XXXXXXXX")"
trap 'rm -rf -- "$scratch"' EXIT
export TMPDIR="$scratch" JAVA_TOOL_OPTIONS="${JAVA_TOOL_OPTIONS:-} -Djava.io.tmpdir=$scratch"
export ALSOFT_DRIVERS=null PULSE_SERVER=/dev/null OPENGGF_DISCORD_PRESENCE=off
export LIBGL_ALWAYS_SOFTWARE=1 LP_NUM_THREADS=2
unset DISPLAY WAYLAND_DISPLAY
mkdir -p "$scratch/classes" "$scratch/home"
python3 -B "$dir/recordings.py"
python3 tools/testing/maven_queue.py --no-agent-run --compact-maven --cores 5 --mem 4096M --est 125 \
    -Dmse=off -Djava.io.tmpdir="$scratch" -Dopenggf.surefire.reports=target/coop-survey \
    -Dtest=TestCoopReturns,TestCoopSharedScreen test
python3 -B "$dir/setup.py"
. "$scratch/env"
javac -cp "$cp" -d "$scratch/classes" "$dir/Survey.java" "$dir/PollSchedule.java"
java -Xmx1300m -Djava.awt.headless=true -Dopenggf.headless.gl=surfaceless-egl --enable-native-access=ALL-UNNAMED \
    -Duser.home="$scratch/home" -Dopenggf.discord.presence=off -Dlimit=33000 -cp "$cp" \
    Survey "$scratch" results '.*' "${MODES:-solo,copy,idle}"
python3 -B "$dir/report.py" "$scratch" "$(git rev-parse HEAD)" > "$scratch/TABLE.md"
mkdir -p "$dest"
cp "$scratch"/{results.tsv,cases.tsv,TABLE.md} "$dest/"
