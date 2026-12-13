#!/usr/bin/env bash
# Tests for structured-from-transcript.sh: recovering the agent's structured answer from the
# execution file when claude-code-action drops structured_output (e.g. the turn cap).
#
#   .github/scripts/tests/test-structured-from-transcript.sh        (needs bash and jq)
set -euo pipefail

TESTS=$(cd "$(dirname "$0")" && pwd)
SCRIPT="$TESTS/../structured-from-transcript.sh"
FX="$TESTS/fixtures"
pass=0 fail=0

# check <name> <expected stdout> <file>
check() {
  local name=$1 want=$2 out rc=0
  out=$(bash "$SCRIPT" "$3" 2>/dev/null) || rc=$?
  if [ "$out" = "$want" ] && [ "$rc" = 0 ]; then
    pass=$((pass + 1)); echo "ok   $name"
  else
    fail=$((fail + 1)); echo "FAIL $name: out='$out' (want '$want'), exit=$rc (want 0)"
  fi
}

check "last StructuredOutput wins" '{"action":"pr_opened","comment":"second"}' "$FX/transcript-two-structured.json"
check "none: empty output" "" "$FX/transcript-none.json"
check "missing file: empty, exit 0" "" "$FX/does-not-exist.json"
check "invalid JSON file: empty, exit 0" "" "$FX/invalid.json"

echo "$pass passed, $fail failed"
[ "$fail" -eq 0 ]
