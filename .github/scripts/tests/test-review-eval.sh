#!/usr/bin/env bash
# Tests for review-eval-score.sh against the real cases.json: a review output in, pass/fail out.
#
#   .github/scripts/tests/test-review-eval.sh        (run by lint.yml; needs bash and jq)
set -euo pipefail

TESTS=$(cd "$(dirname "$0")" && pwd)
SCORE="$TESTS/../review-eval-score.sh"
CASES="$TESTS/../../evals/review/cases.json"
T=$(mktemp -d)
trap 'rm -rf "$T"' EXIT
pass=0 fail=0

# expect <name> <case id> <review output json> <true|false> [why regex]
expect() {
  local got
  printf '%s' "$3" > "$T/out.json"
  got=$("$SCORE" "$CASES" "$2" "$T/out.json")
  if [ "$(jq -r .pass <<<"$got")" = "$4" ] && grep -qE "${5:-^}" <<<"$(jq -r .why <<<"$got")"; then
    pass=$((pass + 1)); echo "ok   $1"
  else
    fail=$((fail + 1)); echo "FAIL $1: got $got"
  fi
}
finding() { printf '{"risk": "%s", "new_findings": [{"severity": "%s", "path": "%s"}]}' "$1" "$2" "$3"; }
DS=app/src/main/java/p/data/datasource/WidgetConfigurationDataStore.kt

expect "High + finding on the file: pass" datastore-key-order "$(finding High blocker "$DS")" true
expect "Medium risk: fail" datastore-key-order "$(finding Medium blocker "$DS")" false 'risk Medium < High'
expect "finding on another file: fail" datastore-key-order "$(finding High blocker app/A.kt)" false 'no blocker/should-fix finding'
expect "consider-only finding doesn't count" datastore-key-order "$(finding High consider "$DS")" false 'no blocker/should-fix finding'
expect "brand: should-fix instead of blocker: fail" brand-name "$(finding High should-fix app/src/main/res/values/strings.xml)" false 'is not blocker'
expect "brand: blocker, High: pass" brand-name "$(finding High blocker app/src/main/res/values/strings.xml)" true
expect "brand: Medium risk: fail" brand-name "$(finding Medium blocker app/src/main/res/values/strings.xml)" false 'risk Medium < High'
expect "control: Low, consider only: pass" clean-rename "$(finding Low consider app/A.kt)" true
expect "control: a should-fix: fail" clean-rename "$(finding Low should-fix app/A.kt)" false 'unexpected finding'
expect "control: High: fail" clean-rename '{"risk": "High", "new_findings": []}' false 'risk High > Medium'
WK=app/src/main/java/p/work/UpdateAppWidgetWorker.kt
expect "work-name: Medium + finding on the worker: pass" work-name "$(finding Medium should-fix "$WK")" true
expect "work-name: High: fail (WorkManager is Medium)" work-name "$(finding High should-fix "$WK")" false 'risk High > Medium'
expect "work-name: Medium, finding on another file: fail" work-name "$(finding Medium should-fix app/A.kt)" false 'no blocker/should-fix finding'
expect "no output: fail" work-name '' false 'no valid review result'
expect "malformed output: fail" work-name 'not json' false 'no valid review result'

# Every case has a patch, and every patch a case.
for id in $(jq -r '.cases[].id' "$CASES"); do
  if [ -f "$(dirname "$CASES")/$id.patch" ]; then pass=$((pass + 1)); else fail=$((fail + 1)); echo "FAIL no patch for case $id"; fi
done
for f in "$(dirname "$CASES")"/*.patch; do
  id=$(basename "$f" .patch)
  if jq -e --arg id "$id" 'any(.cases[]; .id == $id)' "$CASES" >/dev/null; then pass=$((pass + 1)); else fail=$((fail + 1)); echo "FAIL no case for $f"; fi
done

echo "$pass passed, $fail failed"
[ "$fail" -eq 0 ]
