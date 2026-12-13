#!/usr/bin/env bash
# Tests for agent-judge-sweep.sh: which open PRs it hands to the judge again. A fake `gh` (tests/gh)
# answers from fixtures and a stub judge only prints the PR number. Nothing reaches GitHub.
#
#   .github/scripts/tests/test-agent-judge-sweep.sh        (run by lint.yml; needs bash and jq)
set -euo pipefail

TESTS=$(cd "$(dirname "$0")" && pwd)
SWEEP="$TESTS/../agent-judge-sweep.sh"
pass=0 fail=0
F=$(mktemp -d)
trap 'rm -rf "$F"' EXIT

state() {   # <pr> <action> [author]: that PR's judge state comment
  jq -n --arg a "$2" --arg u "${3:-github-actions[bot]}" \
    '[{id: 1, user: {login: $u}, body: "<!-- claude-judge -->\n<!-- judge-state {\"key\":\"k\",\"action\":\"\($a)\"} -->\n### Agent judge"}]' \
    > "$F/comments-$1.json"
}
jq -n '[{number: 1, isDraft: false, isCrossRepository: false},
        {number: 2, isDraft: false, isCrossRepository: false},
        {number: 3, isDraft: false, isCrossRepository: false},
        {number: 4, isDraft: true,  isCrossRepository: false},
        {number: 5, isDraft: false, isCrossRepository: true},
        {number: 6, isDraft: false, isCrossRepository: false},
        {number: 7, isDraft: false, isCrossRepository: false},
        {number: 8, isDraft: false, isCrossRepository: false},
        {number: 9, isDraft: false, isCrossRepository: false}]' > "$F/open.json"
state 1 "waiting: merge cap"
state 2 "waiting: mergeability unknown"
state 3 "ready to merge"
state 4 "waiting: merge cap"
state 5 "waiting: merge cap"
state 6 "waiting: review unavailable"
state 7 "waiting: merge cap" someone   # forged state comment
state 9 "waiting: main is red"
echo '[]' > "$F/comments-8.json"       # no judge comment yet

stub="$F/judge"
# shellcheck disable=SC2016 # $1 belongs to the stub
printf '#!/usr/bin/env bash\necho "judged $1"\n' > "$stub"; chmod +x "$stub"
out=$(PATH="$TESTS:$PATH" FIXTURES="$F" REPO=o/r OWNER=owner JUDGE="$stub" bash "$SWEEP" 2>&1)

check() {   # <name> <want> <got>
  if [ "$2" = "$3" ]; then pass=$((pass + 1)); echo "ok   $1"; else
    fail=$((fail + 1)); echo "FAIL $1: expected '$2', got '$3'"; awk '{print "     | " $0}' <<<"$out"; fi
}
check "judges only the merge-cap, mergeability, main-red and other re-checkable waits on open, same-repo, non-draft PRs" \
  "1 2 9" "$(grep -oE '^judged [0-9]+' <<<"$out" | cut -d' ' -f2 | xargs)"
check "counts them" 1 "$(grep -c 'sweep: 3 PR(s) decided again' <<<"$out")"

echo "$pass passed, $fail failed"
[ "$fail" -eq 0 ]
