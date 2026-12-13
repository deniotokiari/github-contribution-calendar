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

# The audit's model never runs next to a write token: collect (read-only, no model), analyze (Claude,
# contents: read) and publish (issues: write, no model). Like weekly-review's angle jobs, analyze passes
# the read-only GITHUB_TOKEN to claude-code-action, so it needs no id-token.
AUDIT="$GH/workflows/agent-audit.yml"
audit_analyze_is_read_only() {
  local b; b=$(job_block "$AUDIT" analyze | grep -vE '^ *#')
  [ -n "$b" ] || return 1
  grep -qF 'anthropics/claude-code-action' <<<"$b" || return 1
  ! grep -qE 'id-token: write|issues: write|pull-requests: write|contents: write|MERGE_TOKEN|GH_TOKEN' <<<"$b" || return 1
  grep -qE '^ +github_token: \$\{\{ github\.token \}\}$' <<<"$b"
}
ok_if "agent-audit: the Claude job has no id-token, issues: write, GH_TOKEN or MERGE_TOKEN" audit_analyze_is_read_only
# audit_code <job>: the job's text without comment lines
audit_code() { local t; t=$(job_block "$AUDIT" "$1"); grep -vE '^ *#' <<<"$t" || true; }
audit_only_claude_job_runs_model() {
  local j t
  for j in collect publish; do
    t=$(audit_code "$j"); ! grep -qF 'claude-code-action' <<<"$t" || return 1
  done
}
ok_if "agent-audit: collect and publish run no model" audit_only_claude_job_runs_model
audit_merge_token_only_in_collect() {
  local a p c
  a=$(audit_code analyze); p=$(audit_code publish); c=$(audit_code collect)
  ! grep -q MERGE_TOKEN <<<"$a" && ! grep -q MERGE_TOKEN <<<"$p" && grep -qF 'secrets.MERGE_TOKEN' <<<"$c"
}
ok_if "agent-audit: MERGE_TOKEN is only in the collect job" audit_merge_token_only_in_collect
audit_write_only_in_publish() {
  local c p
  c=$(audit_code collect); p=$(audit_code publish)
  ! grep -q ': write' <<<"$c" && grep -q 'issues: write' <<<"$p"
}
ok_if "agent-audit: only publish holds a write permission" audit_write_only_in_publish

# The job where Claude runs executes ./gradlew and git on the PR's code, so it holds neither
# `issues: write` nor `actions: write`: what writes to GitHub after it runs in a `finish` job on a
# fresh runner (`needs:` the Claude job).
claude_job_has_no_issue_or_actions_write() {
  local pair f j b bad=0
  for pair in agent-pr-fix.yml:fix agent-issue.yml:issue; do
    f=${pair%:*} j=${pair#*:}
    b=$(job_block "$GH/workflows/$f" "$j" | grep -vE '^ *#')
    [ -n "$b" ] || { echo "  $f: no job $j" >&2; bad=1; continue; }
    grep -qF 'anthropics/claude-code-action' <<<"$b" || { echo "  $f: job $j runs no claude-code-action" >&2; bad=1; }
    if grep -qE 'issues: write|actions: write|GH_TOKEN' <<<"$b"; then echo "  $f: job $j has issues: write, actions: write or GH_TOKEN" >&2; bad=1; fi
  done
  return $bad
}
ok_if "agent-pr-fix, agent-issue: the Claude job has no issues: write, actions: write or GH_TOKEN" claude_job_has_no_issue_or_actions_write
finish_job_on_fresh_runner() {
  local pair f j b bad=0
  for pair in agent-pr-fix.yml:fix agent-issue.yml:issue; do
    f=${pair%:*} j=${pair#*:}
    b=$(job_block "$GH/workflows/$f" finish | grep -vE '^ *#')
    [ -n "$b" ] || { echo "  $f: no finish job" >&2; bad=1; continue; }
    grep -qE "^    needs: \\[.*\\b$j\\b" <<<"$b" || { echo "  $f: finish doesn't need $j" >&2; bad=1; }
    if grep -qE 'actions/checkout|claude-code-action' <<<"$b"; then echo "  $f: finish checks out code or runs a model" >&2; bad=1; fi
  done
  return $bad
}
ok_if "agent-pr-fix, agent-issue: the finish job needs the Claude job, has no checkout and no model" finish_job_on_fresh_runner

# agent-issue's workflow-level concurrency group repeats the `if` of its first job (runs that job
# skips must get a group of their own), so the two share their condition terms.
issue_concurrency_matches_prepare_if() {
  local f="$GH/workflows/agent-issue.yml" group cond term bad=0
  group=$(awk '/^concurrency:/{on=1} on&&/^permissions:/{exit} on' "$f" | grep -vE '^ *#')
  cond=$(job_block "$f" prepare | awk '/^    if:/{on=1;next} on&&/^    [a-z-]+:/{exit} on' | grep -vE '^ *#')
  [ -n "$group" ] && [ -n "$cond" ] || { echo "  agent-issue.yml: no group or no prepare if" >&2; return 1; }
  for term in "vars.AGENT_LOOP_MODE" "github.event_name == 'workflow_dispatch'" "github.event.action == 'opened'" \
              "github.event.label.name == 'auto-fix'" "github.event.issue.pull_request" "contains(github.event.issue.labels.*.name, 'needs-info')" \
              "!contains(github.event.comment.body, '@claude')" "agent-issue-skip-"; do
    [ "$term" = "agent-issue-skip-" ] || grep -qF -- "$term" <<<"$cond" || { echo "  prepare if lacks: $term" >&2; bad=1; }
    grep -qF -- "$term" <<<"$group" || { echo "  concurrency group lacks: $term" >&2; bad=1; }
  done
  return $bad
}
ok_if "agent-issue: the concurrency group repeats the prepare job's condition" issue_concurrency_matches_prepare_if

# The drip dispatches agent-issue.yml with GITHUB_TOKEN, so the actor is github-actions[bot]; the Claude
# action refuses a bot actor unless it is allowed.
issue_allows_actions_bot() {
  grep -qE '^ +allowed_bots: "github-actions\[bot\]"$' "$GH/workflows/agent-issue.yml"
}
ok_if "agent-issue allows github-actions[bot]" issue_allows_actions_bot

# GitHub delays or drops crons at minute 0 under load: every schedule runs at an off-minute.
no_top_of_hour_cron() {
  ! grep -nE '^\s*-?\s*cron:\s*"?0?0 ' "$GH"/workflows/*.yml
}
ok_if "no workflow cron runs at minute 0" no_top_of_hour_cron

# Re-adding `queued` starts the drip at once, but only the owner's `queued` (other labels skip the job).
drip_starts_on_owner_queued() {
  local f="$GH/workflows/agent-issue-drip.yml" on_block
  on_block=$(awk '/^on:/{on=1;next} on&&/^[a-z]/{exit} on' "$f")
  grep -qE '^  issues:' <<<"$on_block" &&
    grep -qE 'types: \[labeled\]' <<<"$on_block" &&
    grep -qF "github.event.label.name == 'queued'" "$f" &&
    grep -qF "github.event.sender.login == github.repository_owner" "$f" &&
    grep -qF "github.event_name != 'issues'" "$f"
}
ok_if "agent-issue-drip: starts on the owner adding queued" drip_starts_on_owner_queued

# A dispatched run that stops because a PR is already open must keep in-progress: the label belongs to
# that PR, and removing it would let the drip hand out an overlapping bundle.
issue_open_pr_stop_keeps_label() {
  local f="${ISSUE_YML:-$GH/workflows/agent-issue.yml}"
  grep -qF '&& stop_keep "a PR for this issue is already open"' "$f" &&
    grep -qE '^ +stop_keep\(\) \{' "$f" &&
    ! grep -qF ' stop "a PR for this issue is already open"' "$f"
}
ok_if "agent-issue: the open-PR stop keeps in-progress" issue_open_pr_stop_keeps_label

# A dispatched run whose setup fails before the gate opens must not leave the drip's in-progress label on
# the bundle: prepare ends with a failure() step that releases it, and prepare can write labels.
# shellcheck disable=SC2016
issue_prepare_releases_on_failed_setup() {
  local f="$GH/workflows/agent-issue.yml" bad=0
  grep -qF -- "if: failure() && github.event_name == 'workflow_dispatch' && steps.gate.outputs.go != 'true'" "$f" \
    || { echo "  agent-issue.yml: no failure() release step in prepare" >&2; bad=1; }
  grep -qF -- "- name: Release the dispatched issue after a failed setup" "$f" || bad=1
  grep -qF '[[ $ISSUE =~ ^[0-9]+$ ]] || { echo "::warning::issue input is not a number; nothing to release"' "$f" \
    || { echo "  agent-issue.yml: release step lacks the digit guard" >&2; bad=1; }
  grep -qF 'id: gate' "$f" || { echo "  agent-issue.yml: no gate step id" >&2; bad=1; }
  return $bad
}
ok_if "agent-issue: prepare releases in-progress when setup fails on a dispatch" issue_prepare_releases_on_failed_setup

# release.yml hardening: environment only on the signing job, dry_run, no persisted token, brand check.
REL="$GH/workflows/release.yml"
release_env_only_on_release() {
  local job n
  job=$(job_block "$REL" release)
  grep -qE '^    environment: release$' <<<"$job" || return 1
  n=$(grep -cE '^    environment:' "$REL" || true)
  [ "$n" = 1 ]
}
ok_if "release.yml: environment: release only on the release job" release_env_only_on_release

release_has_dry_run() { grep -qE '^      dry_run:$' "$REL"; }
ok_if "release.yml: has a dry_run input" release_has_dry_run

release_checkout_no_persist() {
  local job
  job=$(job_block "$REL" release)
  grep -qE '^ +persist-credentials: false$' <<<"$job"
}
ok_if "release.yml: the release job checkout drops credentials" release_checkout_no_persist

release_brand_grep() { grep -qF "grep -Eiq 'github|octocat'" "$REL"; }
ok_if "release.yml: notes brand grep present" release_brand_grep

# ci.yml build job: an R8/minify smoke (assembleRelease), gated on a push to main so PR CI stays fast.
build_has_release_smoke() {
  local job
  job=$(job_block "$CI" build)
  grep -qF 'run: ./gradlew :app:assembleRelease -x uploadCrashlyticsMappingFileRelease' <<<"$job" &&
    grep -qF "if: env.RUN == 'true' && github.event_name == 'push' && github.ref == 'refs/heads/main'" <<<"$job"
}
ok_if "ci.yml: build runs assembleRelease only on a push to main" build_has_release_smoke

# Task 12.1: claude.yml starts only from comments and reviews (an `issues` trigger ran on outsiders'
# text and never matched a real event); the owner's approve doesn't start the judge when its body
# mentions @claude; the fix run is named so the merge can cancel it; merged only acts on the default branch.
claude_has_no_issues_trigger() {
  local on_block
  on_block=$(awk '/^on:/{on=1;next} on&&/^[a-z]/{exit} on' "$GH/workflows/claude.yml" | grep -vE '^ *#')
  [ -n "$on_block" ] && ! grep -qE '^  issues:' <<<"$on_block" &&
    ! grep -qF "github.event_name == 'issues'" "$GH/workflows/claude.yml"
}
ok_if "claude.yml: no issues trigger" claude_has_no_issues_trigger

events_approve_skips_claude_mention() {
  local cond
  cond=$(job_block "$GH/workflows/agent-events.yml" approve | awk '/^    if:/{on=1;next} on&&/^    [a-z-]+:/{exit} on')
  grep -qF "!contains(github.event.review.body, '@claude')" <<<"$cond"
}
ok_if "agent-events: the approve job skips a review that mentions @claude" events_approve_skips_claude_mention

pr_fix_has_run_name() {
  # shellcheck disable=SC2016 # a literal workflow expression
  grep -qxF 'run-name: fix PR #${{ inputs.pr }}' "$GH/workflows/agent-pr-fix.yml"
}
ok_if "agent-pr-fix: run-name is fix PR #<n>" pr_fix_has_run_name

events_merged_checks_default_branch() {
  local cond
  cond=$(job_block "$GH/workflows/agent-events.yml" merged | awk '/^    if:/{on=1;next} on&&/^    [a-z-]+:/{exit} on')
  grep -qF 'github.event.pull_request.base.ref == github.event.repository.default_branch' <<<"$cond"
}
ok_if "agent-events: the merged job only acts on the default branch" events_merged_checks_default_branch

# Task 13.1: lint tooling is pinned, and ci.yml's concurrency keeps main's pending push runs alive.
LINT="$GH/workflows/lint.yml"
lint_pins_shellcheck_with_sha256() {
  grep -qE '^ +SHELLCHECK_VERSION: [0-9]+\.[0-9]+\.[0-9]+$' "$LINT" &&
    grep -qE '^ +SHELLCHECK_SHA256: [0-9a-f]{64}$' "$LINT" &&
    grep -qF 'sha256sum -c -' "$LINT"
}
ok_if "lint.yml pins shellcheck with a sha256" lint_pins_shellcheck_with_sha256

lint_zizmor_action_is_sha_pinned() {
  grep -qE '^ +uses: zizmorcore/zizmor-action@[0-9a-f]{40} # v[0-9]+\.[0-9]+\.[0-9]+$' "$LINT" &&
    grep -qE '^ +version: [0-9]+\.[0-9]+\.[0-9]+$' "$LINT"
}
ok_if "lint.yml: zizmor-action is pinned to a commit SHA, with a zizmor version" lint_zizmor_action_is_sha_pinned

lint_pins_python_tools() {
  grep -qE '^ +RUFF_VERSION: [0-9]+\.[0-9]+\.[0-9]+$' "$LINT" &&
    grep -qE '^ +CHECK_JSONSCHEMA_VERSION: [0-9]+\.[0-9]+\.[0-9]+$' "$LINT"
}
ok_if "lint.yml pins ruff and check-jsonschema" lint_pins_python_tools

ci_concurrency_is_per_sha_on_push() {
  local group
  group=$(awk '/^concurrency:/{on=1;next} on&&/^[a-z]/{exit} on' "$CI" | grep -E '^ +group:')
  grep -qF "github.event_name == 'push' && github.sha || github.ref" <<<"$group"
}
ok_if "ci.yml: a push run gets a per-commit concurrency group" ci_concurrency_is_per_sha_on_push

# `0 || 14` is 14: a stale_days of 0 must reach the script as 0.
branch_cleanup_keeps_zero_stale_days() {
  ! grep -qE 'inputs\.stale_days \|\|' "$GH/workflows/branch-cleanup.yml"
}
ok_if "branch-cleanup.yml: stale_days 0 isn't turned into the default" branch_cleanup_keeps_zero_stale_days

# The three dangerous triggers are ignored on their own lines, not for the whole file.
dangerous_triggers_ignored_inline() {
  local pair f t bad=0
  for pair in agent-issue.yml:issue_comment agent-judge.yml:workflow_run claude.yml:issue_comment; do
    f=${pair%:*} t=${pair#*:}
    grep -qE "^  $t: # zizmor: ignore\[dangerous-triggers\]\$" "$GH/workflows/$f" || { echo "  $f: no inline ignore on $t" >&2; bad=1; }
  done
  if grep -qE '^ +ignore:' "$GH/zizmor.yml"; then echo "  zizmor.yml still has a whole-file ignore" >&2; bad=1; fi
  return $bad
}
ok_if "zizmor: dangerous-triggers is ignored inline on the trigger lines" dangerous_triggers_ignored_inline

# agent-pr-fix: a gate crash before go hands the PR off.
# shellcheck disable=SC2016
prfix_prepare_hands_off_on_failed_setup() {
  local f="$GH/workflows/agent-pr-fix.yml" bad=0
  grep -qF -- "if: failure() && steps.gate.outputs.go != 'true'" "$f" || bad=1
  grep -qF '[[ $PR =~ ^[0-9]+$ ]] || { echo "::warning::pr input is not a number; nothing to hand off"' "$f" \
    || { echo "  agent-pr-fix.yml: hand-off step lacks the digit guard" >&2; bad=1; }
  grep -qF '[[ $PR =~ ^[0-9]+$ ]] || stop "pr input is not a number"' "$f" \
    || { echo "  agent-pr-fix.yml: gate lacks the digit check" >&2; bad=1; }
  return $bad
}
ok_if "agent-pr-fix: prepare hands off when setup fails before the gate opens" prfix_prepare_hands_off_on_failed_setup

# The Claude jobs run up to 120 turns: the job timeout must leave room.
claude_jobs_have_60_minutes() {
  local pair f j bad=0
  for pair in agent-pr-fix.yml:fix agent-issue.yml:issue; do
    f=${pair%:*} j=${pair#*:}
    awk -v j="  $j:" '$0 == j {on=1; next} on && /^  [a-z-]+:$/ {exit} on && /timeout-minutes: 60$/ {found=1} END {exit !found}' "$GH/workflows/$f" \
      || { echo "  $f: $j job lacks timeout-minutes: 60" >&2; bad=1; }
  done
  return $bad
}
ok_if "agent-pr-fix, agent-issue: the Claude job times out at 60 minutes" claude_jobs_have_60_minutes

echo "$pass passed, $fail failed"
[ "$fail" -eq 0 ]
