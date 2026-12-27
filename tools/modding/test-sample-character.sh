#!/bin/sh
# Exercise the sample's copy and decode steps without starting a Maven build.
set -eu
build="$(dirname "$0")/../../src/test/resources/mods/sample-character-src/build.sh"
root=$(mktemp -d)
trap 'rm -rf -- "$root"' EXIT
printf '#!/bin/sh\nexit 0\n' > "$root/mvn"
chmod +x "$root/mvn"
export PATH="$root:$PATH"

output="$root/sample project"
sh "$build" engine.jar sdk.jar "$output"
runner="$output/src/main/mod/runner.png"
base64 -d "$(dirname "$build")/project/src/main/mod/runner.png.base64" | cmp - "$runner"
printf 'edited' > "$runner"
if sh "$build" engine.jar sdk.jar "$output"; then
    echo "Accepted an existing project" >&2
    exit 1
fi
printf 'edited' | cmp - "$runner"
test ! -e "$output/project"
