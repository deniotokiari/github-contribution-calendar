#!/usr/bin/env bash
# Static policy checks over the workflow and action YAML text (grep/awk only, nothing runs).
#
#   .github/scripts/tests/test-workflow-policy.sh
set -euo pipefail

GH=$(cd "$(dirname "$0")/../.." && pwd)
ACTION="$GH/actions/setup-android-env/action.yml"
CI="$GH/workflows/ci.yml"
pass=0 fail=0

# job_block <file> <job>: the text of one top-level job under `jobs:`
job_block() {
  awk -v job="$2" '
    /^jobs:/ { injobs = 1; next }
    injobs && /^  [A-Za-z0-9_-]+:/ { cur = $1; sub(/:$/, "", cur); on = (cur == job) }
    on { print }
  ' "$1"
}

# ok_if <name> <command...>: pass when the command succeeds
ok_if() {
  local name=$1; shift
  if "$@"; then pass=$((pass + 1)); echo "ok   $name"; else fail=$((fail + 1)); echo "FAIL $name"; fi
}

action_cache_expr_is_push_to_main() {
  awk '/cache-read-only:.*\$\{\{/' "$ACTION" | grep -F "github.event_name == 'push' && github.ref == 'refs/heads/main'" >/dev/null
}

job_sets_cache_read_only() {
  job_block "$CI" "$1" | grep -E '^ +cache-read-only: "true"' >/dev/null
}

ok_if "cache: action saves only on a push to main" action_cache_expr_is_push_to_main
for job in build unit-tests lint; do
  ok_if "cache: ci.yml $job is read-only" job_sets_cache_read_only "$job"
done
android_test_is_writer() { ! job_block "$CI" android-test | grep 'cache-read-only' >/dev/null; }
ok_if "cache: ci.yml android-test is the single writer" android_test_is_writer

echo "$pass passed, $fail failed"
[ "$fail" -eq 0 ]
