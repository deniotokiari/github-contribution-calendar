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

# Permission mode: claude-code-action adds --permission-mode auto, where --allowedTools only
# pre-approves and unlisted tools go to a classifier. A last `--permission-mode dontAsk` in claude_args wins.
every_claude_step_sets_dontask() {
  local f uses mode bad=0
  for f in "$GH"/workflows/*.yml; do
    uses=$(grep -cE '^ +uses: anthropics/claude-code-action' "$f" || true)
    mode=$(grep -cE '^ +--permission-mode dontAsk$' "$f" || true)
    if [ "$uses" != "$mode" ]; then echo "  $(basename "$f"): $uses steps, $mode dontAsk" >&2; bad=1; fi
  done
  return $bad
}
ok_if "every claude-code-action step sets --permission-mode dontAsk" every_claude_step_sets_dontask

# dontAsk is the last claude_args line of its block
dontask_is_last_flag() {
  local f bad=0
  for f in "$GH"/workflows/*.yml; do
    awk '
      /^ +claude_args: \|/ { inblk = 1; match($0, /^ +/); ind = RLENGTH; last = ""; next }
      inblk { match($0, /^ */); if (RLENGTH > ind && length($0) > RLENGTH) { last = $0; next }
              if (last !~ /^ +--permission-mode dontAsk$/) { print FILENAME ": block ends with: " last > "/dev/stderr"; bad = 1 } inblk = 0 }
      END { if (inblk && last !~ /^ +--permission-mode dontAsk$/) { bad = 1 } exit bad }
    ' "$f" || bad=1
  done
  return $bad
}
ok_if "dontAsk is the last flag of every claude_args block" dontask_is_last_flag

read_only_jobs_disallow_web() {
  local f n bad=0
  for f in weekly-review.yml:2 review-eval.yml:1 agent-audit.yml:1 release.yml:1 ci.yml:1; do
    n=$(grep -cF -- '--disallowedTools "WebFetch,WebSearch"' "$GH/workflows/${f%:*}" || true)
    [ "$n" = "${f#*:}" ] || { echo "  ${f%:*}: $n disallowedTools lines, want ${f#*:}" >&2; bad=1; }
  done
  return $bad
}
ok_if "read-only Claude jobs disallow web tools" read_only_jobs_disallow_web

release_cache_read_only() {
  grep -E '^ +cache-read-only: "true"' "$GH/workflows/release.yml" >/dev/null
}
ok_if "release.yml keeps the Gradle cache read-only" release_cache_read_only

budget_var_passed() {
  local f bad=0
  for f in agent-issue.yml agent-pr-fix.yml agent-issue-drip.yml; do
    grep -qE '^ +AGENT_DAILY_CLAUDE_RUNS: \$\{\{ vars\.AGENT_DAILY_CLAUDE_RUNS \}\}$' "$GH/workflows/$f" \
      || { echo "  $f: no AGENT_DAILY_CLAUDE_RUNS env" >&2; bad=1; }
  done
  return $bad
}
ok_if "workflows that check the budget pass AGENT_DAILY_CLAUDE_RUNS" budget_var_passed

recovers_structured() {
  local f bad=0
  for f in agent-issue.yml agent-pr-fix.yml; do
    grep -qF 'structured-from-transcript.sh' "$GH/workflows/$f" \
      || { echo "  $f: no structured-from-transcript.sh fallback" >&2; bad=1; }
  done
  return $bad
}
ok_if "agent workflows recover structured output from the transcript" recovers_structured

# claude_args can't expand $RUNNER_TEMP, so inputs outside the workspace need --add-dir
# (without it every run starts with denied cd/cat attempts).
agents_add_input_dir() {
  local f d bad=0
  for f in agent-pr-fix:fix agent-issue:issue; do
    d=${f#*:}; f=${f%:*}
    grep -qE "^ +--add-dir \\\$\\{\\{ runner\\.temp \\}\\}/$d\$" "$GH/workflows/$f.yml" \
      || { echo "  $f.yml: no --add-dir for $d" >&2; bad=1; }
  done
  return $bad
}
ok_if "agent workflows' claude_args have --add-dir for their inputs" agents_add_input_dir

echo "$pass passed, $fail failed"
[ "$fail" -eq 0 ]
