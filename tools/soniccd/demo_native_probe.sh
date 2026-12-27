#!/usr/bin/env bash
# Build and run the regional attract probe with the local BizHawk 2.11 libraries.
# Inputs follow lag_native_probe.sh, extended for the three retail CUE directories.
set -euo pipefail
if [[ $# != 2 ]]; then echo "Usage: $0 Japan|Europe|USA new-output-directory" >&2; exit 64; fi
case "$1" in
  Japan)  bios=4846f448160059a7da0215a5df12ca160f26dd69 ;;
  Europe) bios=f891e0ea651e2232af0c5c4cb46a0cae2ee8f356 ;;
  USA)    bios=f4f315adcef9b8feb0364c21ab7f0eaf5457f3ed ;;
  *) echo "Unknown disc region: $1" >&2; exit 64 ;;
esac
here=$(cd "$(dirname "$0")" && pwd)
dll=$(realpath -e "${BIZHAWK_DLL:?set BIZHAWK_DLL to the BizHawk 2.11 dll directory}")
media=$(realpath -e "${SONICCD_MEDIA:?set SONICCD_MEDIA to the parent of the regional folders and BIOS}")
shopt -s nullglob nocaseglob
cues=("$media/$1"/*.cue)
if [[ ${#cues[@]} != 1 ]]; then echo "Expected one CUE in $media/$1" >&2; exit 1; fi
mkdir -- "$2"
cd -- "$2"
unset DISPLAY WAYLAND_DISPLAY PULSE_SERVER JACK_DEFAULT_SERVER
export MONO_PATH="$dll" LD_LIBRARY_PATH="$dll" TMPDIR="$PWD"
ln -s "$dll" dll
refs=()
for library in BizHawk.Common BizHawk.Emulation.Common BizHawk.Emulation.Cores BizHawk.Emulation.DiscSystem BizHawk.BizInvoke Newtonsoft.Json; do
  refs+=("/reference:$dll/$library.dll")
done
mono /usr/lib/mono/msbuild/Current/bin/Roslyn/csc.exe /nologo /langversion:9 /deterministic+ \
  /main:DemoProbe /out:demo_probe.exe /reference:/usr/lib/mono/4.8-api/Facades/netstandard.dll \
  "${refs[@]}" "$here/demo_native_probe.cs" "$here/oracle_probe.cs"
exec mono demo_probe.exe "${cues[0]}" "$media/BIOS" "$bios"
