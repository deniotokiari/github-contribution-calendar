#!/usr/bin/env bash
# Tests for pr-threads.sh: who may resolve a thread on GitHub, and the page limit. Each case writes
# a threads.json (the GraphQL response) for the fake `gh` (tests/gh).
#
#   .github/scripts/tests/test-pr-threads.sh        (needs bash and jq)
set -euo pipefail

TESTS=$(cd "$(dirname "$0")" && pwd)
SCRIPT="$TESTS/../pr-threads.sh"
pass=0 fail=0

# fixture <resolved> <resolver-login|none> <resolver-type> <threads-has-next> <comments-has-next>
fixture() {
  F=$(mktemp -d)
  local by=null
  [ "$2" = none ] || by=$(jq -n --arg l "$2" --arg t "$3" '{login: $l, __typename: $t}')
  jq -n --argjson r "$1" --argjson by "$by" --argjson tn "$4" --argjson cn "$5" \
    '{data: {repository: {pullRequest: {reviewThreads: {pageInfo: {hasNextPage: $tn}, nodes: [
      {id: "T1", isResolved: $r, resolvedBy: $by, isOutdated: false, path: "A.kt", line: 3,
       comments: {pageInfo: {hasNextPage: $cn}, nodes: [{author: {login: "claude", __typename: "Bot"},
         body: "**blocker** null deref", pullRequestReview: {state: "COMMENTED", author: {login: "claude"}}}]}}]}}}}}' \
    > "$F/threads.json"
}

# check <name> <expected tracked count> <expected exit>
check() {
  local name=$1 want_n=$2 want_rc=$3 out rc=0 n
  out=$(PATH="$TESTS:$PATH" FIXTURES="$F" REPO=o/r OWNER=owner bash "$SCRIPT" 7 --tracked 2>/dev/null) || rc=$?
  n=$(jq length <<<"$out" 2>/dev/null || echo "?")
  if [ "$n" = "$want_n" ] && [ "$rc" = "$want_rc" ]; then
    pass=$((pass + 1)); echo "ok   $name"
  else
    fail=$((fail + 1)); echo "FAIL $name: tracked=$n (want $want_n), exit=$rc (want $want_rc)"
  fi
  rm -rf "$F"
}

fixture true claude Bot false false;          check "resolved by claude[bot]: still open" 1 0
fixture true owner User false false;          check "resolved by owner: closed" 0 0
fixture true github-actions Bot false false;  check "resolved by github-actions[bot]: closed" 0 0
fixture true someone User false false;        check "resolved by someone else: still open" 1 0
fixture false none User false false;          check "unresolved: open" 1 0
fixture false none User true false;           check "hasNextPage on threads: exit 3, threads still printed" 1 3
fixture false none User false true;           check "hasNextPage on comments: exit 3" 1 3

echo "$pass passed, $fail failed"
[ "$fail" -eq 0 ]
