#!/bin/sh
# OpenGGF multiplayer masters: copy each certificate lineage only into the AMP
# instances of its own environment (openggf-multi/tls/), owned by amp, mode 0600.
# Production and the testbed never share a key: the testbed lineage does not
# cover multi.openggf.com. Masters load the files at their next start.
# Run with no RENEWED_LINEAGE to reinstall every lineage.
# 2026-11-01: testbed hook. 2026-12-18: split production/testbed lineages
# (racing/deploy/README.md "Production master").
set -eu
live=/etc/letsencrypt/live
amp="$(getent passwd amp | cut -d: -f6)/.ampdata/instances"
[ -d "$amp" ] || { echo "openggf-multi: no AMP instances directory at $amp" >&2; exit 1; }
install_lineage() {
  lineage="$1"; shift
  [ -s "$lineage/fullchain.pem" ] || return 0
  for name in "$@"; do
    inst="$amp/$name"
    [ -d "$inst" ] || continue
    tls="$inst/openggf-multi/tls"
    install -d -o amp -g amp -m 700 "$inst/openggf-multi" "$tls"
    install -o amp -g amp -m 600 "$lineage/fullchain.pem" "$tls/fullchain.pem"
    install -o amp -g amp -m 600 "$lineage/privkey.pem" "$tls/privkey.pem"
    echo "openggf-multi: installed $(basename "$lineage") into $tls"
  done
}
case "${RENEWED_LINEAGE:-all}" in
  all|"$live/openggf-multi-testbed")
    install_lineage "$live/openggf-multi-testbed" OpenGGFMulti-Dev01 OpenGGFMulti-Next01 OpenGGFMulti-Staging01 ;;
esac
case "${RENEWED_LINEAGE:-all}" in
  all|"$live/openggf-multi-prod")
    install_lineage "$live/openggf-multi-prod" OpenGGFMulti-Prod01 ;;
esac
