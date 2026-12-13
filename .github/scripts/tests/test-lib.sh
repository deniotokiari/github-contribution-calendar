#!/usr/bin/env bash
# Tests for lib.sh's daily budget count (claude_runs_24h): only the agent loop's transcripts count.
# The repo-wide artifact list comes from repo-artifacts.json for the fake `gh` (tests/gh).
#
#   .github/scripts/tests/test-lib.sh        (needs bash and jq)
set -euo pipefail

TESTS=$(cd "$(dirname "$0")" && pwd)
LIB="$TESTS/../lib.sh"
pass=0 fail=0

# ago <hours>: an ISO timestamp that many hours in the past (GNU or BSD date)
ago() { date -u -d "$1 hours ago" +%Y-%m-%dT%H:%M:%SZ 2>/dev/null || date -u -v-"$1"H +%Y-%m-%dT%H:%M:%SZ; }

# art <id> <name> <age hours> <expired>
art() { jq -nc --argjson i "$1" --arg n "$2" --arg c "$(ago "$3")" --argjson e "$4" '{id: $i, name: $n, created_at: $c, expired: $e}'; }

# runs <fixture dir>: claude_runs_24h with that fixture
runs() { PATH="$TESTS:$PATH" FIXTURES="$1" REPO=o/r bash -c "source '$LIB'; claude_runs_24h"; }

check() {   # <name> <want> <got>
  if [ "$2" = "$3" ]; then pass=$((pass + 1)); echo "ok   $1"
  else fail=$((fail + 1)); echo "FAIL $1: got '$3', want '$2'"; fi
}

F=$(mktemp -d); trap 'rm -rf "$F"' EXIT

{ art 1 claude-transcript-issue-1 1 false; art 2 claude-transcript-fix-1 2 false
  art 3 claude-transcript-claude-2 3 false; art 4 claude-transcript-review 1 false
  art 5 claude-transcript-review-eval-x 1 false; art 6 claude-transcript-weekly-review-tests 1 false
  art 7 claude-transcript-audit 1 false; art 8 review-12 1 false; } \
  | jq -s '{artifacts: .}' >"$F/repo-artifacts.json"
check "counts loop transcripts only" 3 "$(runs "$F")"

{ art 1 claude-transcript-issue-1 25 false; art 2 claude-transcript-fix-1 1 true; } \
  | jq -s '{artifacts: .}' >"$F/repo-artifacts.json"
check "ignores old and expired" 0 "$(runs "$F")"

echo '{"artifacts":[]}' >"$F/repo-artifacts.json"
check "empty list counts 0" 0 "$(runs "$F")"

# a failing gh makes claude_runs_24h fail (over_budget then doesn't block)
rc=0; PATH="$TESTS:$PATH" FIXTURES="$F" REPO=o/r bash -c "source '$LIB'; gh() { return 1; }; claude_runs_24h" >/dev/null 2>&1 || rc=$?
check "gh failure fails the count" 1 "$rc"

body=$(sed -n '/^claude_runs_24h()/,/^}/p' "$LIB")
check "uses --paginate" 1 "$(grep -c -- '--paginate' <<<"$body")"
check "no | length in --jq" 0 "$(grep -c '| length' <<<"$body" || true)"

echo "$pass passed, $fail failed"
[ "$fail" -eq 0 ]
