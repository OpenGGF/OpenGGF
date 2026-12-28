#!/usr/bin/env bash

set -euo pipefail

script_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
cd "$script_dir"

case "${OPENGGF_GC:-default}" in
    default) gc_options=(-XX:+UseG1GC -XX:MaxGCPauseMillis=5) ;;
    zgc) gc_options=(-XX:+UseZGC) ;;
    *)
        echo "OPENGGF_GC must be default or zgc." >&2
        exit 2
        ;;
esac

# This is a normal, non-certifying local launcher. Keep the distributable in
# this worktree's target/ directory.
echo "Preparing OpenGGF: building the engine and bundled mods..."
mvn -Dmse=off -Dmaven.test.skip=true package -q

manifest="$script_dir/target/openggf-artifact.properties"
if [[ ! -f "$manifest" ]]; then
    echo "Maven packaging did not produce $manifest" >&2
    exit 1
fi

final_name="$(sed -n 's/^finalName=//p' "$manifest")"
if [[ -z "$final_name" || "$final_name" == *$'\n'* || "$final_name" == *$'\r'* ]]; then
    echo "Maven packaging wrote an empty or multiline finalName to $manifest" >&2
    exit 1
fi

jar="$script_dir/target/${final_name}-jar-with-dependencies.jar"

if [[ ! -f "$jar" ]]; then
    echo "Expected packaged jar not found: $jar" >&2
    exit 1
fi

echo "Starting OpenGGF..."
exec "${JAVA_HOME:+$JAVA_HOME/bin/}java" \
    --enable-native-access=ALL-UNNAMED \
    --add-exports java.base/java.lang=ALL-UNNAMED \
    --add-exports java.desktop/sun.awt=ALL-UNNAMED \
    --add-exports java.desktop/sun.java2d=ALL-UNNAMED \
    "${gc_options[@]}" \
    -jar "$jar"
