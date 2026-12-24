#!/bin/sh
# Compiles the engine-free core (everything but host/) and runs its JUnit tests. No Maven, a few seconds.
# usage: examples/will-it-run/tools/core.sh [test class ...]     DOOM_WAD=<iwad> enables the WAD tests
set -eu
mod=$(CDPATH= cd -- "$(dirname "$0")/.." && pwd)
out="$mod/../../target/will-it-run-core"
junit="$HOME/.m2/repository/org/junit/platform/junit-platform-console-standalone/1.10.3/junit-platform-console-standalone-1.10.3.jar"
mkdir -p "$out/main" "$out/test"
python3 "$mod/generate_resources.py" "$out/main"
find "$mod/src/main/java" -name '*.java' ! -path '*/host/*' > "$out/main.txt"
find "$mod/src/test/java" -name '*.java' ! -path '*/host/*' > "$out/test.txt"
javac -Xlint:all --release 25 -d "$out/main" @"$out/main.txt"
[ -s "$out/test.txt" ] || exit 0
javac --release 25 -cp "$out/main:$junit" -d "$out/test" @"$out/test.txt"
select="--scan-class-path=$out/test"
if [ $# -gt 0 ]; then select=""; for c in "$@"; do select="$select --select-class=$c"; done; fi
# shellcheck disable=SC2086
exec java -Xmx512m -cp "$junit" org.junit.platform.console.ConsoleLauncher execute --disable-banner --details=tree \
  -cp "$out/main:$out/test:$mod/src/main/resources:$mod/src/test/resources" $select
