#!/bin/sh
# OpenGGF multiplayer masters: add only OpenGGF's INPUT rules, each only when it is missing.
#
# Purpose: keep the masters' IPv6 ports closed, keep Staging operator-only and keep
#          production closed to the public until cutover, across reboots. It never saves
#          or restores the whole ruleset, so Docker's chains and other tenants' rules are
#          never captured. Rules are inserted at the top of INPUT, ahead of AMP's ACCEPTs.
# Inputs:  /etc/default/openggf-multi-firewall (systemd EnvironmentFile):
#            OPERATOR_IPV4   the only IPv4 address allowed to reach 27930 (and 27900 before cutover)
#            PROD_PRELAUNCH  closed (default) keeps 27900 operator-only; open removes that rule
#          Installed as /usr/local/sbin/openggf-multi-firewall, run by openggf-multi-firewall.service.
# Origin:  0.8 production master preparation, 2026-12-18 (racing/deploy/README.md "Host notes").
set -eu
: "${OPERATOR_IPV4:?set OPERATOR_IPV4 in /etc/default/openggf-multi-firewall}"
PROD_PRELAUNCH="${PROD_PRELAUNCH:-closed}"

ensure() { tool="$1"; shift; "$tool" -C INPUT "$@" 2>/dev/null || "$tool" -I INPUT 1 "$@"; }
remove() { tool="$1"; shift; while "$tool" -C INPUT "$@" 2>/dev/null; do "$tool" -D INPUT "$@"; done; }

# IPv6 stays closed for production and Staging (no AAAA record is published).
ensure ip6tables ! -i lo -p tcp -m multiport --dports 27900,27930 \
  -m comment --comment "openggf: IPv6 closed" -j DROP
# Staging is the operator's rehearsal master.
ensure iptables ! -s "$OPERATOR_IPV4" ! -i lo -p tcp --dport 27930 \
  -m comment --comment "openggf-staging: operator only" -j DROP
case "$PROD_PRELAUNCH" in
  closed) ensure iptables ! -s "$OPERATOR_IPV4" ! -i lo -p tcp --dport 27900 \
            -m comment --comment "openggf-prod: closed until cutover" -j DROP ;;
  open)   remove iptables ! -s "$OPERATOR_IPV4" ! -i lo -p tcp --dport 27900 \
            -m comment --comment "openggf-prod: closed until cutover" -j DROP ;;
  *) echo "openggf-multi-firewall: PROD_PRELAUNCH must be closed or open" >&2; exit 1 ;;
esac
iptables -S INPUT | grep -F openggf || true
ip6tables -S INPUT | grep -F openggf || true
