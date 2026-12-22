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
        {number: 9, isDraft: false, isCrossRepository: false},
        {number: 10, isDraft: false, isCrossRepository: false}]' > "$F/open.json"
state 1 "waiting: merge cap"
state 2 "waiting: mergeability unknown"
state 3 "ready to merge"
state 4 "waiting: merge cap"
state 5 "waiting: merge cap"
state 6 "waiting: review unavailable"
state 7 "waiting: merge cap" someone   # forged state comment
state 9 "waiting: main is red"
state 10 "waiting: Claude usage limit"
echo '[]' > "$F/comments-8.json"       # no judge comment yet

stub="$F/judge"
# shellcheck disable=SC2016 # $1 belongs to the stub
printf '#!/usr/bin/env bash\necho "judged $1"\n' > "$stub"; chmod +x "$stub"
# Parked by Claude's usage limit (label claude-limit): 20 an issue whose reset has passed, 21 a PR
# still waiting, 22 a PR whose reset has passed, 23 labeled with no marker, 24 a marker by an outsider.
NOW=$(date -u +%s)
limit() {   # <number> <state json> [author]
  jq -n --arg s "$2" --arg u "${3:-github-actions[bot]}" \
    '[{id: 9, user: {login: $u}, body: "<!-- claude-usage-limit \($s) -->\n**Claude usage limit reached:** x"}]' > "$F/comments-$1.json"
}
H=2222222222222222222222222222222222222222
limit 20 "{\"reset\":$((NOW - 60)),\"job\":\"issue\",\"reason\":\"issues\",\"head\":\"\",\"tries\":1}"
limit 21 "{\"reset\":$((NOW + 3600)),\"job\":\"fix\",\"reason\":\"judge\",\"head\":\"$H\",\"tries\":1}"
limit 22 "{\"reset\":$((NOW - 60)),\"job\":\"fix\",\"reason\":\"judge\",\"head\":\"$H\",\"tries\":2}"
echo '[]' > "$F/comments-23.json"
limit 24 "{\"reset\":$((NOW - 60)),\"job\":\"issue\",\"reason\":\"x\",\"head\":\"\",\"tries\":1}" someone
jq -n '[{number: 20}, {number: 21}, {number: 22, pull_request: {}}, {number: 23}, {number: 24}]' > "$F/issues-claude-limit.json"

out=$(PATH="$TESTS:$PATH" FIXTURES="$F" REPO=o/r OWNER=owner JUDGE="$stub" JUDGE_PRINT_ONLY=true bash "$SWEEP" 2>&1)

check() {   # <name> <want> <got>
  if [ "$2" = "$3" ]; then pass=$((pass + 1)); echo "ok   $1"; else
    fail=$((fail + 1)); echo "FAIL $1: expected '$2', got '$3'"; awk '{print "     | " $0}' <<<"$out"; fi
}
check "judges only the merge-cap, mergeability, main-red and other re-checkable waits on open, same-repo, non-draft PRs" \
  "1 2 9 10" "$(grep -oE '^judged [0-9]+' <<<"$out" | cut -d' ' -f2 | xargs)"
check "counts them" 1 "$(grep -c 'sweep: 4 PR(s) decided again' <<<"$out")"

has() {   # <name> <regex>: the output matches
  if grep -qE "$2" <<<"$out"; then pass=$((pass + 1)); echo "ok   $1"; else
    fail=$((fail + 1)); echo "FAIL $1: expected /$2/"; awk '{print "     | " $0}' <<<"$out"; fi
}
hasnt() {
  if grep -qE "$2" <<<"$out"; then fail=$((fail + 1)); echo "FAIL $1: did not expect /$2/"; awk '{print "     | " $0}' <<<"$out"
  else pass=$((pass + 1)); echo "ok   $1"; fi
}
has "usage limit reset: dispatches the issue agent again" 'would run: gh workflow run agent-issue.yml -R o/r -f issue=20$'
has "usage limit reset: takes the label off" 'DELETE repos/o/r/issues/20/labels/claude-limit'
hasnt "usage limit not reset yet: no dispatch" 'pr=21'
has "usage limit not reset yet: says until when" '#21 \(fix\) waits for the usage limit until'
has "usage limit reset: dispatches the fix agent with its reason and head" "would run: gh workflow run agent-pr-fix.yml -R o/r -f pr=22 -f reason=judge -f sha=$H"
has "label without a marker: label removed" 'DELETE repos/o/r/issues/23/labels/claude-limit'
hasnt "outsider's marker: nothing dispatched" 'issue=24'
has "counts the restarts" 'sweep: 2 run\(s\) restarted after the usage limit'

echo "$pass passed, $fail failed"
[ "$fail" -eq 0 ]
