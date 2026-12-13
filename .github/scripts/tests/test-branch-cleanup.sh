#!/usr/bin/env bash
# Tests for branch-cleanup.sh: GraphQL pages in (a fixture, no API), keep/delete decisions out.
#
#   .github/scripts/tests/test-branch-cleanup.sh        (run by lint.yml; needs bash and jq)
set -euo pipefail

TESTS=$(cd "$(dirname "$0")" && pwd)
CLEANUP="$TESTS/../branch-cleanup.sh"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
pass=0 fail=0

NOW=$(jq -n '"2026-12-09T00:00:00Z" | fromdateiso8601')
OLD=2026-11-01T00:00:00Z     # 38 days before NOW
NEW=2026-12-05T00:00:00Z     # 4 days before NOW

# ref <name> <oid> <date> [pr json...]
ref() {
  local name=$1 oid=$2 date=$3; shift 3
  jq -n --arg n "$name" --arg o "$oid" --arg d "$date" --args \
    '{name: $n, target: {oid: $o, committedDate: $d},
      associatedPullRequests: {nodes: [$ARGS.positional[] | fromjson]}}' "$@"
}
pr() {   # <number> <state> <head oid> [closedAt] [baseRefName]
  jq -nc --argjson n "$1" --arg s "$2" --arg o "$3" --arg c "${4:-}" --arg b "${5:-main}" \
    '{number: $n, state: $s, headRefOid: $o, closedAt: (if $c == "" then null else $c end), baseRefName: $b}'
}

# Two pages, like gh api graphql --paginate prints them.
page() { jq -n --argjson nodes "$1" '{data: {repository: {defaultBranchRef: {name: "main"}, refs: {nodes: $nodes}}}}'; }
{
  page "$(jq -s . <(ref main a1 "$OLD") <(ref archive/old a2 "$OLD") \
    <(ref feat/open-old a3 "$OLD" "$(pr 1 OPEN a3)") \
    <(ref feat/merged a4 "$NEW" "$(pr 2 MERGED a4)") \
    <(ref feat/closed-old a5 "$NEW" "$(pr 3 CLOSED a5 "$OLD")") \
    <(ref feat/closed-recent b2 "$OLD" "$(pr 8 CLOSED b2 "$NEW")") \
    <(ref feat/closed-then-merged b3 "$NEW" "$(pr 9 CLOSED b3 "$NEW")" "$(pr 10 MERGED b3 "$NEW")"))"
  page "$(jq -s . <(ref feat/pushed-after-merge a6 "$NEW" "$(pr 4 MERGED old)") \
    <(ref feat/reopened a7 "$OLD" "$(pr 5 CLOSED a7 "$OLD")" "$(pr 6 OPEN a7)") \
    <(ref wip/stale a8 "$OLD") <(ref wip/fresh a9 "$NEW") \
    <(ref feat/stale-after-merge b1 "$OLD" "$(pr 7 MERGED old)") \
    <(ref feat/base-of-pr c1 "$OLD") \
    <(ref feat/child c2 "$NEW" "$(pr 11 OPEN c2 "" feat/base-of-pr)") \
    <(ref feat/base-merged-pr c3 "$OLD") \
    <(ref feat/child-closed c4 "$NEW" "$(pr 12 CLOSED c4 "$OLD" feat/base-merged-pr)"))"
} >"$tmp/pages.json"

out=$(REPO=o/r NOW=$NOW DRY_RUN=true BRANCHES_JSON="$tmp/pages.json" "$CLEANUP")

expect() {   # <name> <expected line prefix>
  if awk -v p="$2" '$0 == p || index($0, p " (") == 1 { found = 1 } END { exit !found }' <<<"$out"; then
    pass=$((pass + 1)); echo "ok   $1"
  else
    fail=$((fail + 1)); echo "FAIL $1: no line '$2'"
  fi
}
expect "default branch kept" "keep    main"
expect "archive kept, even when old" "keep    archive/old"
expect "open PR kept, even when old" "keep    feat/open-old"
expect "merged PR deleted at once" "would delete feat/merged"
expect "closed PR deleted after the grace period" "would delete feat/closed-old"
expect "closed PR kept during the grace period, even when the commit is old" "keep    feat/closed-recent"
expect "merged PR wins over an earlier closed one" "would delete feat/closed-then-merged"
expect "push after merge kept while fresh" "keep    feat/pushed-after-merge"
expect "reopened PR kept" "keep    feat/reopened"
expect "stale branch deleted" "would delete wip/stale"
expect "fresh branch kept" "keep    wip/fresh"
expect "push after merge deleted once stale" "would delete feat/stale-after-merge"
expect "keeps the base of an open PR, even when stale" "keep    feat/base-of-pr"
expect "a branch that is only the base of a closed PR is still stale" "would delete feat/base-merged-pr"
expect "summary" "would delete 7 branch(es), 0 failed"

# STALE_DAYS above the branch age keeps the stale ones.
out=$(REPO=o/r NOW=$NOW DRY_RUN=true STALE_DAYS=60 BRANCHES_JSON="$tmp/pages.json" "$CLEANUP")
expect "STALE_DAYS=60 keeps a 38-day-old branch" "keep    wip/stale"

# STALE_DAYS=0 means 0, not the default 14: a 4-day-old branch with no PR is stale.
out=$(REPO=o/r NOW=$NOW DRY_RUN=true STALE_DAYS=0 BRANCHES_JSON="$tmp/pages.json" "$CLEANUP")
expect "STALE_DAYS=0 deletes a 4-day-old branch" "would delete wip/fresh"
expect "STALE_DAYS=0 still keeps the base of an open PR" "keep    feat/base-of-pr"

if REPO=o/r STALE_DAYS=x BRANCHES_JSON="$tmp/pages.json" "$CLEANUP" >/dev/null 2>&1; then
  fail=$((fail + 1)); echo "FAIL bad STALE_DAYS accepted"
else
  pass=$((pass + 1)); echo "ok   bad STALE_DAYS rejected"
fi

echo "$pass passed, $fail failed"
[ "$fail" -eq 0 ]
