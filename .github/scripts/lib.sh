#!/usr/bin/env bash
# Shared helpers for the CI and agent-loop scripts. Source it, don't run it:
#
#   source "$(dirname "$0")/lib.sh"            # from a script in .github/scripts/
#   source "$MAIN_SCRIPTS/lib.sh"              # from a workflow step
#
# Needs REPO (owner/name) and GH_TOKEN. Functions print to stdout; empty output means "none".
# shellcheck shell=bash

# Mutating commands go through act. PRINT_ONLY=true prints them to stderr instead (local testing).
act() {
  if [ "${PRINT_ONLY:-false}" = true ]; then echo "  would run: $*" >&2; else "$@"; fi
}

# Issue numbers a PR body closes ("Fixes #3", "closes #4", ...), one per line, sorted, unique.
# $1 is the PR body. Prints nothing for an empty body.
linked_issues() {
  grep -oiE '(fix(e[sd])?|close[sd]?|resolve[sd]?) +#[0-9]+' <<<"$1" | grep -oE '[0-9]+' | sort -u || true
}

# The issue number of an agent branch ("claude/issue-12", "claude/issue-12-retry"), else nothing.
# $1 is the head ref. Same pattern as wr_rejected_issue.
branch_issue() {
  if [[ $1 =~ ^claude/issue-([0-9]+)(-|$) ]]; then echo "${BASH_REMATCH[1]}"; fi
}

# Remove a label from an issue or PR. Never fails the caller (the label may not be there).
remove_label() {
  act gh api -X DELETE "repos/$REPO/issues/$1/labels/$2" >/dev/null || true
}

# The latest CI (ci.yml) pull_request run for a commit, as the API's run object (id, run_attempt,
# status, conclusion, html_url, ...). Empty if there is none.
ci_run_for_sha() {
  gh api "repos/$REPO/actions/workflows/ci.yml/runs?head_sha=$1&event=pull_request&per_page=1" \
    --jq '.workflow_runs[0] // empty'
}

# Is main red? Looks at the newest completed CI (ci.yml) push run on main. Exit 0: it failed (or
# timed out / failed to start). Exit 1: it passed, was cancelled or skipped, or there is none yet.
# Exit 2: the API call failed; callers treat that like red and wait.
main_ci_red() {
  local conclusion
  conclusion=$(gh api "repos/$REPO/actions/workflows/ci.yml/runs?branch=main&event=push&status=completed&per_page=1"     --jq '.workflow_runs[0].conclusion // ""') || return 2
  case "$conclusion" in failure|timed_out|startup_failure) return 0 ;; *) return 1 ;; esac
}

# Exit 0 when a Lint automation (lint.yml) run for commit $1 completed with success. Any other
# result, no run, or an API error: exit 1.
lint_ok_for_sha() {
  local n
  n=$(gh api "repos/$REPO/actions/workflows/lint.yml/runs?head_sha=$1&per_page=5"     --jq '[.workflow_runs[] | select(.status == "completed" and .conclusion == "success")] | length') || return 1
  [ "${n:-0}" -gt 0 ] 2>/dev/null
}

# Name of the newest review-<attempt> artifact of a CI run (the review job's review.json).
# Empty if the review never uploaded one. Any job of the run can upload an artifact with this
# name, so it proves nothing by itself: check it with review_digest (below) before trusting it.
latest_review_artifact() {
  gh api "repos/$REPO/actions/runs/$1/artifacts?per_page=100" \
    --jq '[.artifacts[] | select(.name | test("^review-[0-9]+$")) | {name, n: (.name | ltrimstr("review-") | tonumber)}] | max_by(.n) | .name // empty'
}

# The jobs of a CI run's latest attempt, as [{id, name, status, conclusion}]. CI status comes from here,
# not from check runs by name: any token with `checks: write` can create a check run called "build".
ci_jobs() {
  gh api "repos/$REPO/actions/runs/$1/jobs?filter=latest&per_page=100" \
    --jq '[.jobs[] | {id, name, status, conclusion}]'
}

# sha256 of a file (Linux runners: sha256sum; macOS: shasum).
sha256_of() {
  if command -v sha256sum >/dev/null; then sha256sum "$1" | cut -d' ' -f1; else shasum -a 256 "$1" | cut -d' ' -f1; fi
}

# The review digest the review job wrote into its summary comment (review-summary.sh):
# "<head sha> <sha256 of review.json>". Only github-actions[bot] posts it, from the review job, which is
# the only job of the run with a token that can write comments. Empty if there is none.
review_digest() {
  marker_comment "$1" '<!-- claude-pr-review -->' \
    | jq -r '.body // ""' | sed -n 's/^<!-- review-digest \([0-9a-f]\{40\}\) \([0-9a-f]\{64\}\) -->$/\1 \2/p' | head -n1
}

# Runs of the autonomous agent loop in the last 24 hours: unexpired transcript artifacts named
# claude-transcript-(issue|fix|claude)-<run attempt> (agent-issue, agent-pr-fix, @claude). CI review
# transcripts (review, review-eval-*), weekly-review-* and audit are not counted: the budget bounds the
# loop, not the review. Paginated (the repo holds hundreds of artifacts: one page is ~1.5 h) and counted
# as lines, since per-page lengths from --jq don't sum. The output is captured first so that a gh failure
# fails the function (over_budget then doesn't block) instead of being hidden by the pipe.
claude_runs_24h() {
  local since ids
  since=$(date -u -d '24 hours ago' +%Y-%m-%dT%H:%M:%SZ 2>/dev/null || date -u -v-24H +%Y-%m-%dT%H:%M:%SZ)
  ids=$(gh api --paginate "repos/$REPO/actions/artifacts?per_page=100" \
    --jq ".artifacts[] | select((.name | test(\"^claude-transcript-(issue|fix|claude)-[0-9]+\$\")) and (.expired | not) and .created_at >= \"$since\") | .id") || return 1
  printf '%s' "$ids" | grep -c . || true
}

# Exit 0 when the loop's daily Claude budget is used up: AGENT_DAILY_CLAUDE_RUNS (default 40) loop runs
# (claude_runs_24h) in 24 h. Automated starts (judge rounds, drip dispatches, CI fixes) check it;
# the owner's own requests don't. Bounds a loop that stays inside every per-PR cap
# (CI fix → PR → rounds → warnings → CI fix).
over_budget() {
  local cap=${AGENT_DAILY_CLAUDE_RUNS:-40} n
  [[ $cap =~ ^[0-9]+$ ]] || cap=40
  n=$(claude_runs_24h) || return 1   # can't tell: don't block
  echo "Claude runs in the last 24 h: $n (budget $cap)" >&2
  [ "$n" -ge "$cap" ]
}

# The first comment on an issue/PR by github-actions[bot] whose body starts with a marker, as
# {id, body}. The author is checked: on a public repo anyone can post the marker. Empty if none.
marker_comment() {
  local number=$1 marker=$2
  gh api --paginate "repos/$REPO/issues/$number/comments" \
    --jq ".[] | select(.user.login == \"github-actions[bot]\" and (.body | startswith(\"$marker\"))) | {id, body}" \
    | jq -cs '.[0] // empty'
}

# Does a failed-job log (stdin) look like infrastructure (network, downloads, runner, emulator) rather
# than the code? Used by the judge to re-run failed jobs once before spending a fix round. Exit status 0 = flaky.
# The emulator patterns are the Gradle Managed Device setup errors from AGP's AvdSnapshotHandler
# (EmulatorStartFailedException, snapshot setup) and adb's "device offline". A failing UI test
# (AssertionError, "There were failing tests") matches none of them.
looks_flaky() {
  grep -qiE 'Could not (resolve|download|GET|HEAD)|Connection (reset|refused|timed out)|Read timed out|ETIMEDOUT|ECONNRESET|50[234] (Bad Gateway|Service Unavailable|Gateway Time)|lost communication with the server|runner has received a shutdown signal|Unable to (download|resolve) action|Unable to start Android emulator for|Emulator process exited unexpectedly|Unable to find device serial for|Gradle was not able to complete device setup for|error: device offline'
}

# Does an android-test log (stdin) show a UI test that timed out or an instrumentation run that died,
# rather than a failed assertion? The judge re-runs android-test once for these when it is the only
# failed job: on the shared CI emulator they are usually timing, not the code. Exit status 0 = flaky.
looks_ui_flaky() {
  grep -qE 'ComposeTimeoutException|IdlingResourceTimeoutException|AppNotIdleException|Test run failed to complete|Instrumentation run failed due to'
}

# ---------------------------------------------------------------- Claude usage limit
# At the subscription's usage limit a Claude step fails at once, with no model call. The transcript
# action (claude-limit.py) then outputs {"message", "reset"}. Instead of handing the work off, the
# loop parks it: the PR or issue gets the `claude-limit` label and one marker comment (below), and the
# judge's sweep (agent-judge-sweep.sh) starts it again once `reset` has passed. See .github/README.md
# ("Claude usage limit").
LIMIT_MARKER='<!-- claude-usage-limit'
LIMIT_MAX_TRIES=${LIMIT_MAX_TRIES:-3}

# $1: a usage-limit JSON from a step output, a log line or a comment. Prints it again as
# {"message", "reset"} with the message cut down to plain text (no Markdown, HTML or line breaks), or
# nothing when it isn't one. The value may come from a job where the agent ran, so nothing is trusted:
# a reset must be an integer no more than 8 days ahead.
usage_limit_json() {
  local now
  now=$(date -u +%s)
  jq -c --argjson now "$now" 'select(type == "object" and (.reset | type) == "number"
      and .reset == (.reset | floor) and .reset <= $now + 8 * 86400 and (.message | type) == "string")
    | {message: (.message | gsub("[^A-Za-z0-9 .,:;()/+·'\''-]"; "") | .[0:200]), reset}' <<<"${1:-}" 2>/dev/null || true
}

# $1: epoch seconds. Prints e.g. "2026-12-21 17:55 UTC" (GNU date, or BSD date on macOS).
fmt_utc() {
  date -u -d "@$1" '+%Y-%m-%d %H:%M UTC' 2>/dev/null || date -u -r "$1" '+%Y-%m-%d %H:%M UTC'
}

# The state in an issue's or PR's limit marker comment, as compact JSON
# ({reset, job, reason, head, tries}), or nothing.
limit_state() {
  marker_comment "$1" "$LIMIT_MARKER" | jq -r '.body // ""' \
    | sed -n 's/^<!-- claude-usage-limit \(.*\) -->$/\1/p' | head -n1 | jq -c 'select(type == "object")' 2>/dev/null || true
}

# park_on_limit <number> <job: issue|fix> <reason> [head]
# When USAGE_LIMIT (the transcript action's output) is a valid limit: writes the marker comment,
# adds `claude-limit`, prints a line for the log and exits 0. Exits 1 when there is no limit, or when
# this is the LIMIT_MAX_TRIES-th limit in a row (marker from the last 24 h): the caller then hands off
# as for any failure, so the loop can't wait on a limit forever.
park_on_limit() {
  local number=$1 job=$2 reason=$3 head=${4:-} limit prev tries now reset at state body id
  limit=$(usage_limit_json "${USAGE_LIMIT:-}")
  [ -n "$limit" ] || return 1
  now=$(date -u +%s)
  prev=$(limit_state "$number")
  [ -n "$prev" ] || prev='{}'
  tries=$(jq -r --argjson now "$now" 'if (.reset // 0) > $now - 86400 then (.tries // 0) else 0 end' <<<"$prev" 2>/dev/null) || tries=0
  [[ $tries =~ ^[0-9]+$ ]] || tries=0
  tries=$((tries + 1))
  if [ "$tries" -gt "$LIMIT_MAX_TRIES" ]; then
    echo "usage limit again ($tries times in 24 h): not parking" >&2
    return 1
  fi
  reset=$(jq -r .reset <<<"$limit")
  at=$(fmt_utc "$reset")
  state=$(jq -cn --argjson r "$reset" --arg j "$job" --arg why "$reason" --arg h "$head" --argjson t "$tries" \
    '{reset: $r, job: $j, reason: $why, head: $h, tries: $t}')
  # shellcheck disable=SC2016 # backticks are Markdown
  body=$(printf '%s %s -->\n**Claude usage limit reached:** %s\n\nNothing is wrong with this %s: the run made no model call. The agent loop starts it again after **%s** (judge sweep, every 2 h), try %s of %s. To stop that, remove the `claude-limit` label.%s\n' \
    "$LIMIT_MARKER" "$state" "$(jq -r .message <<<"$limit")" "$([ "$job" = fix ] && echo PR || echo issue)" \
    "$at" "$tries" "$LIMIT_MAX_TRIES" "${RUN_LINK:+ [Run]($RUN_LINK)}")
  id=$(marker_comment "$number" "$LIMIT_MARKER" | jq -r '.id // empty')
  if [ -n "$id" ]; then
    act gh api -X PATCH "repos/$REPO/issues/comments/$id" -f body="$body" >/dev/null
  else
    act gh api "repos/$REPO/issues/$number/comments" -f body="$body" >/dev/null
  fi
  act gh api "repos/$REPO/issues/$number/labels" -f 'labels[]=claude-limit' >/dev/null
  echo "Claude usage limit: parked #$number ($job, $reason) until $at, try $tries of $LIMIT_MAX_TRIES"
}
