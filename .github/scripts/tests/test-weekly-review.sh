#!/usr/bin/env bash
# Tests for weekly-review-lib.sh: pure decision functions, fixtures built with jq. Nothing reaches GitHub.
#
#   .github/scripts/tests/test-weekly-review.sh        (needs bash and jq)
set -euo pipefail

TESTS=$(cd "$(dirname "$0")" && pwd)
# shellcheck source=../weekly-review-lib.sh
source "$TESTS/../weekly-review-lib.sh"
pass=0 fail=0
D=$(mktemp -d)
trap 'rm -rf "$D"' EXIT

# check <name> <expected> <actual>
check() {
  if [ "$2" = "$3" ]; then
    pass=$((pass + 1)); echo "ok   $1"
  else
    fail=$((fail + 1)); echo "FAIL $1: expected '$2', got '$3'"
  fi
}

check "free slots basic" 2 "$(wr_free_agent_slots 3 1 0)"
check "free slots subtract running dispatches" 1 "$(wr_free_agent_slots 3 1 1)"
check "free slots floor" 0 "$(wr_free_agent_slots 3 4 0)"

# issue <number> <created_at> <label>...: one issue object
issue() {
  local n=$1 at=$2; shift 2
  printf '%s\n' "$@" | jq -R . | jq -sc --argjson n "$n" --arg at "$at" \
    '{number: $n, created_at: $at, labels: map({name: .})}'
}

jq -s . <(issue 5 2026-12-02T00:00:00Z weekly-review queued) \
        <(issue 4 2026-12-01T00:00:00Z weekly-review queued) \
        <(issue 6 2026-12-01T00:00:00Z weekly-review) > "$D/a.json"
check "drip picks oldest queued" 4 "$(wr_drip_pick 1 "$D/a.json")"
check "drip picks in age order" "4 5" "$(wr_drip_pick 5 "$D/a.json" | tr '\n' ' ' | sed 's/ $//')"

jq -s . <(issue 4 2026-12-01T00:00:00Z weekly-review queued needs-human) \
        <(issue 5 2026-12-02T00:00:00Z weekly-review queued hold) \
        <(issue 7 2026-12-03T00:00:00Z weekly-review queued) > "$D/b.json"
check "drip skips needs-human and hold" 7 "$(wr_drip_pick 3 "$D/b.json")"
jq -s . <(issue 9 2026-12-01T00:00:00Z weekly-review queued) \
        <(issue 3 2026-12-01T00:00:00Z weekly-review queued) > "$D/c.json"
check "drip tie on created_at: lower number first" "3 9" "$(wr_drip_pick 5 "$D/c.json" | tr '\n' ' ' | sed 's/ $//')"
echo '[]' > "$D/e.json"
check "drip empty list" "" "$(wr_drip_pick 3 "$D/e.json")"
check "drip free 0" "" "$(wr_drip_pick 0 "$D/a.json")"

check "rejected: unmerged" 12 "$(wr_rejected_issue claude/issue-12 false)"
check "rejected: suffix branch" 12 "$(wr_rejected_issue claude/issue-12-retry false)"
check "rejected: merged" "" "$(wr_rejected_issue claude/issue-12 true)"
check "rejected: other branch" "" "$(wr_rejected_issue ci/foo false)"
check "rejected: multi-digit" 123 "$(wr_rejected_issue claude/issue-123 false)"

echo "$pass passed, $fail failed"
[ "$fail" -eq 0 ]
