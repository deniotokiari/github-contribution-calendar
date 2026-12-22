#!/usr/bin/env bash
# Tests for claude-limit.py: spotting a run that stopped on Claude's usage limit, and when it resets.
#
#   .github/scripts/tests/test-claude-limit.sh        (run by lint.yml; needs bash, jq and python3)
set -euo pipefail

TESTS=$(cd "$(dirname "$0")" && pwd)
SCRIPT="$TESTS/../claude-limit.py"
FX="$TESTS/fixtures"
pass=0 fail=0
NOW=1797864231   # 2026-12-21T14:43:51Z (15:43 in Warsaw)

# check <name> <want exit> <want stdout, or empty> <file> [now]
check() {
  local name=$1 want_rc=$2 want=$3 out rc=0
  out=$(python3 -I "$SCRIPT" "$4" --now "${5:-$NOW}" 2>/dev/null) || rc=$?
  if [ "$rc" = "$want_rc" ] && [ "$out" = "$want" ]; then
    pass=$((pass + 1)); echo "ok   $name"
  else
    fail=$((fail + 1)); echo "FAIL $name: out='$out' (want '$want'), exit=$rc (want $want_rc)"
  fi
}

# 17:50 UTC the same day + 5 min margin = 1797875700.
check "5-hour limit: message and reset later today" 0 \
  '{"message":"You'"'"'ve hit your 5-hour limit · resets 5:50pm (UTC)","reset":1797875700}' "$FX/transcript-limit.json"
# Read at 18:30 UTC, 5:50pm is past: tomorrow 17:50 + 5 min.
check "reset time already past: tomorrow" 0 \
  '{"message":"You'"'"'ve hit your 5-hour limit · resets 5:50pm (UTC)","reset":1797962100}' "$FX/transcript-limit.json" 1797877800
# Dec 24 17:00 in Warsaw (UTC+1) = 16:00 UTC = 1798128000, + 5 min.
check "weekly limit with a date and a time zone" 0 \
  '{"message":"You'"'"'ve hit your weekly limit · resets Dec 24, 5pm (Europe/Warsaw)","reset":1798128300}' "$FX/transcript-limit-weekly.json"
check "no reset time: 5 hours from now" 0 \
  "{\"message\":\"You've hit your usage limit\",\"reset\":$((NOW + 18000))}" "$FX/transcript-limit-notime.json"
check "another error is not a limit" 1 "" "$FX/transcript-error-other.json"
check "a successful run is not a limit" 1 "" "$FX/transcript-none.json"
check "missing file" 1 "" "$FX/does-not-exist.json"
check "invalid JSON" 1 "" "$FX/invalid.json"

echo "$pass passed, $fail failed"
[ "$fail" -eq 0 ]
