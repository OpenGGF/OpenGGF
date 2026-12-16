#!/usr/bin/env bash
# Reproduce the December 2026 S2 REV01 stock GPGX request CSV for ../run.py.
# Use agent-run and a new private output directory. The checkout, installation
# and media remain read-only. The optional compile check starts no emulator.
set -euo pipefail
if (( $# < 5 || $# > 6 )) || [[ $# == 6 && "$6" != --compile-only ]]; then
    echo "Usage: bash capture.sh TRACECHASER BIZHAWK_HOME ROM BK2 OUT [--compile-only]" >&2
    exit 2
fi
unset DISPLAY WAYLAND_DISPLAY
here=$(cd "$(dirname "$0")" && pwd)
host=$(realpath "$1")
BIZHAWK_HOME=$(realpath "$2")
rom=$(realpath "$3")
movie=$(realpath "$4")
mkdir -- "$5"
cd "$5"
export TMPDIR="$PWD" BIZHAWK_HOME
export MONO_PATH="$BIZHAWK_HOME/dll"
export LD_LIBRARY_PATH="$MONO_PATH"
# Same TraceChaser producer source used for the archived driver window.
pin=24b009fa99f301724080517e84f5009c7b6f05c0
printf '%s  %s\n' 8bca5dcef1af3e00098666fd892dc1c2a76333f9 "$rom" | sha1sum -c -
printf '%s  %s\n' \
    e850798f882b8c580aad148bc97cb50f260cae1d336dd649fe2f4dfae6796aa5 "$movie" \
    c4231296ec5ba59b431df22b68e234ae7bfbbfc87b6e72fa471234ac1b220d12 "$MONO_PATH/gpgx.wbx.zst" \
    0144e6e236be68ce126eb771dcb5a9ae7c153a083fa0333f345ac37b4a60acf7 "$MONO_PATH/BizHawk.Emulation.Cores.dll" \
    | sha256sum -c -

git -C "$host" archive "$pin:bizhawk-headless" src BizHawk.Headless.Gpgx.csproj | tar -x
sed -n 's/^.*<Compile Include="\([^"]*\)".*/\1/p' BizHawk.Headless.Gpgx.csproj >files.rsp
mono /usr/lib/mono/msbuild/Current/bin/Roslyn/csc.exe \
    -nologo -noconfig -nostdlib -deterministic+ -optimize+ -main:Transfers -out:Transfers.exe \
    -r:/usr/lib/mono/4.8-api/{mscorlib,System,System.Core,System.IO.Compression,System.IO.Compression.FileSystem,Facades/netstandard}.dll \
    -r:"$MONO_PATH"/{BizHawk.Common,BizHawk.Emulation.Common,BizHawk.Emulation.Cores,BizHawk.Emulation.DiscSystem,BizHawk.BizInvoke,Newtonsoft.Json}.dll \
    @files.rsp "$here/Transfers.cs"
if (( $# == 6 )); then exit 0; fi
mono Transfers.exe "$rom" "$movie" stock.csv
echo "f8728b9ebe565409c658ef1fb6da1e0f127e0f402540eb8ebe5806e5ec96424a  stock.csv" | sha256sum -c -
