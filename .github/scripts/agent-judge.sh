#!/usr/bin/env bash
# The agent loop's judge: merge, start a fix round, or hand a PR to the owner. Plain rules, no model.
# Run by .github/workflows/agent-judge.yml from main; see .github/README.md ("Agent loop").
#
#   agent-judge.sh <pr>          (or PR empty and HEAD_SHA set: the PR is looked up from the commit)
#
# Env:
#   REPO, OWNER        owner/name and the owner's login
#   GH_TOKEN           GITHUB_TOKEN: reads, labels, comments, dispatch, rerun
#   MERGE_TOKEN        the owner's fine-grained PAT: merge and update-branch only (events from it
#                      start workflows, so CI still runs on main)
#   MODE               AGENT_LOOP_MODE: off | comment | fix | merge
#   FORCE              "true": re-decide even if this review result was already acted on
#   MERGE_CAP          max auto-merges per 24 h (default 20)
#   RUN_LINK           link to this judge run, shown in the state comment
#   JUDGE_PRINT_ONLY   "true": print the decision and the commands, change nothing (local testing)
#
# Labels it sets: `needs-human` (the loop is stuck: only the PR gets it, never its issues),
# `ready-to-merge` (clean but High risk: the owner's gate, not a failure), `fix-round-N`.
# shellcheck disable=SC2016 # backticks in single quotes are Markdown, not command substitution
set -euo pipefail

: "${REPO:?}" "${OWNER:?}"
MODE=${MODE:-off}
FORCE=${FORCE:-false}
MERGE_CAP=${MERGE_CAP:-20}
PRINT_ONLY=${JUDGE_PRINT_ONLY:-false}
RUN_LINK=${RUN_LINK:-}
MERGE_TOKEN=${MERGE_TOKEN:-}
SCRIPTS=$(cd "$(dirname "$0")" && pwd)
# shellcheck source=lib.sh
source "$SCRIPTS/lib.sh"   # act (PRINT_ONLY), ci_run_for_sha, ci_jobs, latest_review_artifact, review_digest, sha256_of, marker_comment, looks_flaky, main_ci_red, lint_ok_for_sha
MARKER='<!-- claude-judge -->'
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT

log() { echo "judge: $*" >&2; }

case "$MODE" in comment|fix|merge) ;; *) log "mode '$MODE': nothing to do"; exit 0 ;; esac

pr=${1:-}
if [ -z "$pr" ] && [ -n "${HEAD_SHA:-}" ]; then
  pr=$(gh api "repos/$REPO/commits/$HEAD_SHA/pulls" --jq '[.[] | select(.state == "open")][0].number // empty')
fi
[ -n "$pr" ] || { log "no open PR found"; exit 0; }

# ---------------------------------------------------------------- state comment
# One comment per PR, by github-actions[bot] (an outsider can post the marker too, so the author
# is checked). A hidden line holds {key, action}: key = head SHA + CI run + review artifact, so a
# duplicate trigger for the same review result doesn't start a second fix round.
KEY=""
head=""

state_comment() { marker_comment "$pr" "$MARKER"; }

write_state() {
  local action=$1 text=$2 state body id
  # `updates`: how many times the judge updated this PR's branch (carried over from the last state).
  # `reset`: when a review stopped by Claude's usage limit can run again (RESET, set for that wait only).
  state=$(jq -cn --arg k "$KEY" --arg a "$action" --argjson u "${UPDATES:-0}" --argjson r "${RESET:-0}" \
    '{key: $k, action: $a} + (if $u > 0 then {updates: $u} else {} end) + (if $r > 0 then {reset: $r} else {} end)')
  body=$(printf '%s\n<!-- judge-state %s -->\n### Agent judge\n\n**Decision:** %s\n\n%s\n\n---\n<sub>Head %s · mode `%s`%s</sub>\n' \
    "$MARKER" "$state" "$action" "$text" "${head:0:7}" "$MODE" "${RUN_LINK:+ · [run]($RUN_LINK)}")
  log "decision: $action"
  # `ready-to-merge` holds only while that is the decision: a new push or finding takes it away.
  if [ "$action" != "ready to merge" ] && [ "$MODE" != comment ] && grep -qx ready-to-merge <<<"$labels"; then
    remove_label "$pr" ready-to-merge
  fi
  if [ "$PRINT_ONLY" = true ]; then printf '%s\n' "$body" >&2; return; fi
  id=$(jq -r '.id // empty' <<<"$STATE_COMMENT")
  if [ -n "$id" ]; then
    gh api -X PATCH "repos/$REPO/issues/comments/$id" -f body="$body" >/dev/null
  else
    gh api "repos/$REPO/issues/$pr/comments" -f body="$body" >/dev/null
  fi
}

# ---------------------------------------------------------------- hand-off
# The loop is stuck and the owner must act. Only the PR is labeled: its "Fixes #n" issue would only
# count the same item twice (and a weekly-review bundle closed while labeled reads as rejected).
hand_off() {
  local reason=$1
  if [ "$MODE" = comment ]; then write_state "would hand off" "$reason"; return; fi
  act gh api "repos/$REPO/issues/$pr/labels" -f 'labels[]=needs-human' >/dev/null
  act gh api "repos/$REPO/issues/$pr/assignees" -f "assignees[]=$OWNER" >/dev/null
  for issue in $({ linked_issues "$pr_body"; branch_issue "$branch"; } | sort -u); do
    remove_label "$issue" in-progress
  done
  write_state "handed off" "@$OWNER $reason"
}

# Clean but High risk: the owner's review is the gate, not a failure, so `ready-to-merge` instead of
# `needs-human`. On a bot's PR the owner's Approve on this head lets the judge merge it; the owner's
# own PR (GitHub doesn't let you approve your own) the owner merges.
# $1: the facts. $2 (optional): replaces the how-to-merge line.
ready() {
  local how
  if [ -n "${2:-}" ]; then
    how=$2
  elif [ "$author" = "$OWNER" ]; then
    how="Your PR: merge it when you're happy with it."
  elif [ "$touches_workflows" = true ]; then
    how="It changes \`.github/workflows/\`, which \`MERGE_TOKEN\` can't merge: review and merge it yourself."
  else
    how="Review it and **Approve**: the judge then merges this head. Or merge it yourself."
  fi
  if [ "$MODE" = comment ]; then write_state "would mark ready to merge" "$how"$'\n\n'"$1"; return; fi
  act gh api "repos/$REPO/issues/$pr/labels" -f 'labels[]=ready-to-merge' >/dev/null
  if [ "$author" != "$OWNER" ]; then
    act gh api "repos/$REPO/issues/$pr/assignees" -f "assignees[]=$OWNER" >/dev/null
  fi
  for issue in $({ linked_issues "$pr_body"; branch_issue "$branch"; } | sort -u); do
    remove_label "$issue" in-progress
  done
  write_state "ready to merge" "$how"$'\n\n'"$1"
}

# ---------------------------------------------------------------- token expiry
# A PAT's API responses carry its expiry date. Warn two weeks ahead in one issue.
check_token_expiry() {
  [ -n "$MERGE_TOKEN" ] || return 0
  local exp exp_s now_s days
  exp=$(GH_TOKEN="$MERGE_TOKEN" gh api -i /rate_limit 2>/dev/null | tr -d '\r' \
    | awk -F': ' 'tolower($1) == "github-authentication-token-expiration" {print $2}') || true
  [ -n "$exp" ] || return 0
  exp_s=$(date -u -d "$exp" +%s 2>/dev/null || date -u -j -f '%Y-%m-%d %H:%M:%S UTC' "$exp" +%s 2>/dev/null) || return 0
  now_s=$(date -u +%s)
  days=$(( (exp_s - now_s) / 86400 ))
  [ "$days" -lt 14 ] || return 0
  if [ -z "$(gh issue list -R "$REPO" --state open --search 'MERGE_TOKEN expires in:title' --json number --jq '.[].number')" ]; then
    act gh issue create -R "$REPO" --title "MERGE_TOKEN expires on $exp" --assignee "$OWNER" \
      --body "The agent loop merges with the \`MERGE_TOKEN\` fine-grained PAT. It expires in $days days ($exp). Create a new one (this repo only; Contents and Pull requests: read and write) and update \`MERGE_TOKEN\` in both the Actions and the Dependabot secrets." >/dev/null
  fi
}

# ---------------------------------------------------------------- facts: PR
pr_json=$(gh api "repos/$REPO/pulls/$pr")
pr_state=$(jq -r .state <<<"$pr_json")
author=$(jq -r .user.login <<<"$pr_json")
head=$(jq -r .head.sha <<<"$pr_json")
head_repo=$(jq -r '.head.repo.full_name // ""' <<<"$pr_json")
branch=$(jq -r .head.ref <<<"$pr_json")
base=$(jq -r .base.ref <<<"$pr_json")
draft=$(jq -r .draft <<<"$pr_json")
title=$(jq -r .title <<<"$pr_json")
pr_body=$(jq -r '.body // ""' <<<"$pr_json")
labels=$(jq -r '.labels[].name' <<<"$pr_json")
KEY=$head

[ "$pr_state" = open ] || { log "PR #$pr is $pr_state"; exit 0; }
[ "$head_repo" = "$REPO" ] || { log "fork PR: out of scope"; exit 0; }
[ "$draft" = false ] || { log "draft"; exit 0; }
case "$author" in "$OWNER"|claude\[bot\]|dependabot\[bot\]) ;; *) log "author $author: out of scope"; exit 0 ;; esac

# ---------------------------------------------------------------- facts: owner review
# Read before the label exits: the owner's Approve on this head is how a needs-human PR gets merged.
# The owner's "Request changes" blocks only while it is on the current head: once the fix agent
# pushes, the review tracks the owner's threads like any other finding.
owner_review=$(gh api --paginate "repos/$REPO/pulls/$pr/reviews" \
  --jq ".[] | select(.user.login == \"$OWNER\" and (.state == \"APPROVED\" or .state == \"CHANGES_REQUESTED\" or .state == \"DISMISSED\")) | \"\(.state) \(.commit_id)\"" \
  | tail -n1)
# `hold` always stops the judge. `needs-human` does too, unless the owner approved this head.
if grep -qx hold <<<"$labels"; then log "labeled hold/needs-human"; exit 0; fi
if grep -qx needs-human <<<"$labels" && [ "$owner_review" != "APPROVED $head" ]; then
  log "labeled hold/needs-human"; exit 0
fi

STATE_COMMENT=$(state_comment)
prev_state=$(jq -r '.body // ""' <<<"$STATE_COMMENT" | sed -n 's/^<!-- judge-state \(.*\) -->$/\1/p' | head -n1)
UPDATES=$(jq -r '.updates // 0' <<<"${prev_state:-null}" 2>/dev/null || echo 0)
[[ $UPDATES =~ ^[0-9]+$ ]] || UPDATES=0

check_token_expiry

if [ "$owner_review" = "CHANGES_REQUESTED $head" ]; then
  log "owner requested changes on this commit; the fix agent handles it"
  exit 0
fi
# The owner approved this exact commit: a clean PR merges even when High risk (step 3).
owner_approved=false
[ "$owner_review" = "APPROVED $head" ] && owner_approved=true

# ---------------------------------------------------------------- facts: CI
# From the jobs of this head's CI run, not from check runs by name: the build and test jobs run PR
# code, and any token with `checks: write` can create a check run called "build".
run_json=$(ci_run_for_sha "$head")
[ -n "$run_json" ] || { log "no CI run for ${head:0:7}"; exit 0; }
run_id=$(jq -r .id <<<"$run_json")
run_attempt=$(jq -r .run_attempt <<<"$run_json")
jobs=$(ci_jobs "$run_id")
if [ "$(jq '[.[] | select(.name == "build" or .name == "unit-tests" or .name == "android-test" or .name == "lint") | select(.status == "completed")] | length' <<<"$jobs")" -lt 4 ]; then
  log "CI not finished on ${head:0:7}"; exit 0
fi
[ "$(jq -r .status <<<"$run_json")" = completed ] || { log "CI run $run_id still running"; exit 0; }
job_conclusion() { jq -r --arg n "$1" 'map(select(.name == $n))[0].conclusion // "missing"' <<<"$jobs"; }
build=$(job_conclusion build)
tests=$(job_conclusion unit-tests)
ui_tests=$(job_conclusion android-test)
lint=$(job_conclusion lint)
review_job=$(job_conclusion review)
ci_ok=false
[ "$build" = success ] && [ "$tests" = success ] && [ "$ui_tests" = success ] && [ "$lint" = success ] && ci_ok=true

# ---------------------------------------------------------------- facts: review result
# Fail closed: no valid review for this exact head means no merge, no round, no label.
artifact=$(latest_review_artifact "$run_id")
KEY="$head:$run_id:${artifact:-none}"

prev_key=$(jq -r '.key // ""' <<<"${prev_state:-null}" 2>/dev/null || true)
prev_action=$(jq -r '.action // ""' <<<"${prev_state:-null}" 2>/dev/null || true)
if [ "$FORCE" != true ] && [ "$prev_key" = "$KEY" ] && [ "$prev_action" = "fix round started" ]; then
  log "a fix round was already started for $KEY"; exit 0
fi

# The artifact counts only if the review job succeeded and the file's sha256 matches the digest that
# job wrote into its summary comment (review-summary.sh). Any job of the run can upload an artifact
# named review-<n>, and the build and test jobs run PR code; only the review job can write comments.
review_ok=false
if [ -n "$artifact" ] && [ "$review_job" = success ] \
   && gh run download "$run_id" -R "$REPO" -n "$artifact" -D "$WORK/review" >/dev/null 2>&1 \
   && jq -e --arg h "$head" --argjson p "$pr" '.ok == true and .head_sha == $h and .pr == $p' "$WORK/review/review.json" >/dev/null 2>&1; then
  digest=$(review_digest "$pr")
  if [ "$digest" = "$head $(sha256_of "$WORK/review/review.json")" ]; then
    review_ok=true
  else
    log "the review artifact doesn't match the digest in the review comment (${digest:-none})"
  fi
fi
if [ "$review_ok" != true ] && [ "$review_job" = failure ]; then
  # The review stopped on Claude's usage limit: nothing is wrong with the PR, so no hand-off (not even
  # for a workflow PR). The transcript action wrote a `claude-usage-limit <json>` line in the review
  # job's log; only that job writes it, and a forged line could at most start a review re-run.
  # Wait until the reset, then re-run the review job; the sweep (every 2 h) decides again meanwhile.
  # After LIMIT_REVIEW_ATTEMPTS attempts of the CI run, the usual rules below apply.
  review_job_id=$(jq -r 'map(select(.name == "review"))[0].id // empty' <<<"$jobs")
  limit=""
  if [ -n "$review_job_id" ]; then
    limit=$(usage_limit_json "$(gh run view "$run_id" -R "$REPO" --job "$review_job_id" --log 2>/dev/null \
      | grep -oE 'claude-usage-limit \{.*\}' | tail -n1 | cut -d' ' -f2- || true)")
  fi
  if [ -n "$limit" ] && [ "$run_attempt" -lt "${LIMIT_REVIEW_ATTEMPTS:-4}" ]; then
    reset=$(jq -r .reset <<<"$limit")
    msg=$(jq -r .message <<<"$limit")
    if [ "$(date -u +%s)" -ge "$reset" ]; then
      act gh run rerun "$run_id" -R "$REPO" --job "$review_job_id"
      write_state "review re-run: Claude usage limit" "The review of \`${head:0:7}\` stopped on Claude's usage limit (\"$msg\"), which has reset: re-ran the review job of CI run [$run_id]($(jq -r .html_url <<<"$run_json")). The judge decides when it finishes."
    else
      RESET=$reset write_state "waiting: Claude usage limit" "The review of \`${head:0:7}\` stopped on Claude's usage limit (\"$msg\"). Nothing is wrong with the PR. The judge's sweep re-runs the review after **$(fmt_utc "$reset")**."
    fi
    exit 0
  fi
  [ -z "$limit" ] || log "usage limit on attempt $run_attempt of CI run $run_id: no more automatic re-runs"
fi
if [ "$review_ok" != true ]; then
  # A PR that changes workflow files may have no review: claude-code-action refuses one whose
  # workflows differ from main when it mints a Claude App token (the review job passes github_token,
  # so it normally runs). Hand it to the owner instead of waiting forever.
  if grep -q '^\.github/workflows/' <<<"$(gh api --paginate "repos/$REPO/pulls/$pr/files" --jq '.[].filename')"; then
    hand_off "This PR changes \`.github/workflows/\` and has no valid Claude review result. Review and merge it yourself."
    exit 0
  fi
  write_state "waiting: review unavailable" "No valid review result for \`${head:0:7}\` (CI run [$run_id]($(jq -r .html_url <<<"$run_json"))). Nothing is merged or fixed without one. Re-run the review job: the judge runs again when it finishes."
  exit 0
fi
review="$WORK/review/review.json"
review_risk=$(jq -r .risk "$review")
review_risk_reason=$(jq -r '.risk_reason // ""' "$review")

# ---------------------------------------------------------------- facts: risk floor
# Parts of the High-risk rubric that show in the file list and the patches, found without a model.
# The review can raise risk; it can't lower it below this.
gh api --paginate "repos/$REPO/pulls/$pr/files" --jq '.[] | {filename, status, additions, deletions, patch}' | jq -s . > "$WORK/files.json"
path_reasons=$(jq -r '
  .[] | .filename as $f
  | if   ($f | test("^\\.github/"))                         then "`\($f)`: CI / repo automation"
    elif ($f == "CLAUDE.md")                                then "`\($f)`: agent and review instructions"
    elif ($f | test("^\\.claude/"))                          then "`\($f)`: agent skills and settings"
    elif ($f == ".mcp.json")                                then "`\($f)`: agent MCP servers"
    elif ($f == "app/build.gradle.kts" and ((.patch // "") | test("(?m)^[-+].*(versionCode|versionName|signing)")))
                                                            then "`\($f)`: version or signing"
    else empty end' "$WORK/files.json")

# Quality gates (no model): fewer tests, ignored tests. Each one raises the risk to High, so the
# owner decides.
gate_reasons=$(jq -r '
  def is_test: test("^(app|core/[^/]+)/src/(test|androidTest)/");
  def count($re): [.[] | select(.filename | is_test) | (.patch // "") | scan($re)] | length;
  count("(?m)^-\\s*@Test\\b") as $removed | count("(?m)^\\+\\s*@Test\\b") as $added
  | [.[] | select((.filename | is_test) and .status == "removed") | .filename] as $deleted
  | [.[] | select((.patch // "") | test("(?m)^\\+.*@(Ignore|Disabled)\\b")) | .filename] as $ignored
  | (if $removed > $added then "tests: \($removed) `@Test` removed, \($added) added" else empty end),
    (if ($deleted | length) > 0 then "test files deleted: \($deleted | join(", "))" else empty end),
    (if ($ignored | length) > 0 then "adds `@Ignore`/`@Disabled`: \($ignored | join(", "))" else empty end)
  ' "$WORK/files.json")
[ -n "$gate_reasons" ] && path_reasons=$(printf '%s\n%s' "$path_reasons" "$gate_reasons" | sed '/^$/d')
touches_workflows=false
jq -e 'any(.[]; .filename | startswith(".github/workflows/"))' "$WORK/files.json" >/dev/null && touches_workflows=true
touches_dotgithub=false
jq -e 'any(.[]; .filename | startswith(".github/"))' "$WORK/files.json" >/dev/null && touches_dotgithub=true

# Dependabot: "Bump x from 1.2.3 to 2.0.0" is a major update (and 0.x minor bumps break too).
# Grouped minor/patch PRs ("Bump the … group …") have no single version pair.
dep_major=false
if [ "$author" = "dependabot[bot]" ] \
   && [[ $title =~ from[[:space:]]v?([0-9]+)(\.([0-9]+))?[^[:space:]]*[[:space:]]to[[:space:]]v?([0-9]+)(\.([0-9]+))? ]]; then
  fm=${BASH_REMATCH[1]} fmin=${BASH_REMATCH[3]:-0} tm=${BASH_REMATCH[4]} tmin=${BASH_REMATCH[6]:-0}
  if [ "$fm" != "$tm" ] || { [ "$fm" = 0 ] && [ "$fmin" != "$tmin" ]; }; then dep_major=true; fi
fi
[ "$dep_major" = true ] && path_reasons=$(printf '%s\n%s' "$path_reasons" "Dependabot major update" | sed '/^$/d')

risk=$review_risk
[ -n "$path_reasons" ] && risk=High

# ---------------------------------------------------------------- facts: findings
# Open = unresolved blocking threads (the review resolved the ones it judged fixed; a thread it
# didn't mention stays unresolved, so it counts) + findings it couldn't post as a thread.
threads_rc=0
REPO=$REPO OWNER=$OWNER "$SCRIPTS/pr-threads.sh" "$pr" --tracked > "$WORK/open.json" || threads_rc=$?
if [ "$threads_rc" = 3 ]; then
  # More threads than pr-threads.sh reads: the open count would be too low, so don't judge.
  hand_off "too many review threads to judge reliably"
  exit 0
elif [ "$threads_rc" != 0 ]; then
  exit "$threads_rc"
fi
open_threads=$(jq length "$WORK/open.json")
jq '.unposted // []' "$review" > "$WORK/unposted.json"
unposted=$(jq length "$WORK/unposted.json")
open=$((open_threads + unposted))

# ---------------------------------------------------------------- facts: mergeability
mergeable=null
for _ in 1 2 3 4 5 6; do
  mergeable=$(gh api "repos/$REPO/pulls/$pr" --jq '.mergeable')
  [ "$mergeable" != null ] && break
  [ "$PRINT_ONLY" = true ] && break
  sleep 10
done
behind=$(gh api "repos/$REPO/compare/$base...$head" --jq .behind_by)

facts=$(
  printf -- '- CI: build **%s**, unit-tests **%s**, android-test **%s**, lint **%s**\n' "$build" "$tests" "$ui_tests" "$lint"
  printf -- '- Open blocking findings: **%s**\n' "$open"
  jq -r '.[] | "  - \(.severity // "owner") `\(.path):\(.line // "file")` \(.body | sub("^\\s*\\*\\*[^*]+\\*\\*\\s*"; "") | split("\n")[0] | .[0:140])"' "$WORK/open.json"
  jq -r '.[] | "  - \(.severity) `\(.path):\(.line // "file")` \(.body | split("\n")[0] | .[0:140])"' "$WORK/unposted.json"
  printf -- '- Risk: **%s** (review: %s — %s)\n' "$risk" "$review_risk" "$review_risk_reason"
  [ -n "$path_reasons" ] && while IFS= read -r r; do printf '  - %s\n' "$r"; done <<<"$path_reasons"
  printf -- '- Mergeable: **%s**, behind `%s` by %s commit(s)\n' "$mergeable" "$base" "$behind"
)

# Fail closed: an unreadable behind count must not read as "up to date".
[[ $behind =~ ^[0-9]+$ ]] || { write_state "waiting: can't read behind" "$facts"; exit 0; }

if [ "$mergeable" = null ]; then
  write_state "waiting: mergeability unknown" "$facts"$'\n\n'"GitHub hasn't computed mergeability yet. Run \`gh workflow run agent-judge.yml -f pr=$pr\` to re-check."
  exit 0
fi

clean=false
[ "$ci_ok" = true ] && [ "$open" -eq 0 ] && [ "$mergeable" = true ] && clean=true

# The owner's Approve gets a needs-human PR past the label exit only to merge it. Not clean: stop
# here, before any re-run, fix round or hand-off (a fix push would void the Approve and strand it).
if grep -qx needs-human <<<"$labels" && [ "$owner_approved" = true ] && [ "$clean" != true ]; then
  write_state "approved, but not clean" "Approved by @$OWNER, but this PR is labeled \`needs-human\` and isn't clean, so the judge neither merges it nor sends it to the fix agent. Fix it and Approve the new head, or merge it yourself."$'\n\n'"$facts"
  exit 0
fi

# ---------------------------------------------------------------- decision
# 1. Things the fix agent can't do: hand off without spending a round. (A clean Dependabot major
# goes to step 4 like any clean High-risk PR.)
if [ "$dep_major" = true ] && [ "$clean" != true ]; then
  hand_off "Dependabot major update, not clean: High risk by the rubric, and the loop runs no fix rounds on Dependabot PRs."$'\n\n'"$facts"
  exit 0
fi
# A PR that changes workflows: the fix agent can't push there, so it runs in suggest mode instead
# and posts its fixes as one-click suggested changes for the owner to commit.
if [ "$clean" != true ] && [ "$touches_workflows" = true ]; then
  if [ "$MODE" != comment ]; then
    act gh workflow run agent-pr-fix.yml -R "$REPO" -f pr="$pr" -f reason=suggest -f run_id="$run_id" -f sha="$head"
  fi
  hand_off "Not clean, and the PR changes \`.github/workflows/\`, which the fix agent can't push to. It is posting its fixes as **suggested changes** on the PR (a few minutes): commit them with \"Commit suggestion\", or fix by hand."$'\n\n'"$facts"
  exit 0
fi

# 2. Flaky CI: one free re-run of the failed jobs before a fix round is spent. Infrastructure-looking
# logs in any job, or a UI test that timed out when android-test is the only failed job.
if [ "$ci_ok" != true ] && [ "$run_attempt" = 1 ]; then
  failed_log=$(gh run view "$run_id" -R "$REPO" --log-failed 2>/dev/null | tail -c 300000 || true)
  flaky_why=""
  if looks_flaky <<<"$failed_log"; then
    flaky_why="The failure looks like infrastructure (network, download, runner, emulator)"
  elif [ "$build" = success ] && [ "$tests" = success ] && [ "$lint" = success ] && looks_ui_flaky <<<"$failed_log"; then
    flaky_why="Only android-test failed, on a UI test timeout or a dead instrumentation run (usually the shared emulator, not the code)"
  fi
  if [ -n "$flaky_why" ]; then
    if [ "$MODE" = comment ]; then
      write_state "would re-run flaky CI" "$facts"
      exit 0
    fi
    # The re-run's completion fires workflow_run again (attempt 2), which runs the judge: no need
    # to wait for it here or dispatch the judge by hand.
    act gh run rerun "$run_id" -R "$REPO" --failed
    write_state "re-running flaky CI" "$flaky_why, so the failed jobs run once more before a fix round. The judge runs again when they finish."$'\n\n'"$facts"
    exit 0
  fi
fi

# Wait (exit) while main's CI is red, or when it can't be read: a merge or an update now would build
# on a broken main. The owner's PAT bypasses the ruleset, so nothing else stops it.
wait_if_main_red() {
  local rc=0
  main_ci_red || rc=$?
  case $rc in
    0) write_state "waiting: main is red" "Clean, but the latest CI run on \`$base\` failed. Nothing is merged or updated onto a red \`$base\`; the judge decides again once it is fixed."$'\n\n'"$facts"; exit 0 ;;
    2) write_state "waiting: can't read main CI" "Clean, but the latest CI run on \`$base\` couldn't be read, so the judge doesn't know whether \`$base\` is green. Nothing is merged or updated until it can tell."$'\n\n'"$facts"; exit 0 ;;
  esac
}

# Merge the base branch into this PR with MERGE_TOKEN (so the push starts CI; review and judge
# follow). Not a fix round. $1: the state text. Exits.
update_branch() {
  if [ "$MODE" = comment ]; then write_state "would update the branch" "$facts"; exit 0; fi
  [ -n "$MERGE_TOKEN" ] || { hand_off "Clean but behind \`$base\`, and \`MERGE_TOKEN\` is not set."$'\n\n'"$facts"; exit 0; }
  if ! out=$(GH_TOKEN="$MERGE_TOKEN" act gh api -X PUT "repos/$REPO/pulls/$pr/update-branch" -f expected_head_sha="$head" 2>&1); then
    hand_off "Clean but behind \`$base\`, and updating the branch failed: \`$out\`"$'\n\n'"$facts"
    exit 0
  fi
  UPDATES=$((UPDATES + 1))
  write_state "updating branch" "$1"$'\n\n'"$facts"
  exit 0
}

MAX_UPDATES=3
# Do the commits the base gained since this head all classify as "no Gradle checks" (ci-changes.sh)?
# A rename counts under both names (a move out of app/ into docs/ is a source change). Fails closed: an API error, an empty or truncated (300 files) list says no.
main_gain_needs_no_ci() {
  local files out
  files=$(gh api "repos/$REPO/compare/$head...$base" --jq '.files[] | .filename, (.previous_filename // empty)' 2>/dev/null) || return 1
  [ -n "$files" ] && [ "$(wc -l <<<"$files")" -lt 300 ] || return 1
  out=$("$SCRIPTS/ci-changes.sh" <<<"$files") || return 1
  [ "$(grep -cx -e 'build=false' -e 'unit=false' -e 'android=false' -e 'lint=false' <<<"$out")" = 4 ]
}

# Behind the base branch: update. When the owner's Approve is what lets this PR merge (High risk, or
# labeled needs-human), it was for the old head: say that they approve the updated head. Exits.
# Not when main only gained docs/design/repo-automation commits (nothing CI builds), and not a 4th
# time: a PR that needed 3 updates goes to the owner. In both cases it returns (skip) or exits (cap).
update_behind() {
  if main_gain_needs_no_ci; then
    log "behind \`$base\` only by commits that need no Gradle CI: not updating"
    return 0
  fi
  if [ "$UPDATES" -ge "$MAX_UPDATES" ]; then
    ready "Clean but still behind \`$base\`."$'\n\n'"$facts" \
      "The judge already updated the branch $UPDATES times and stops there. Merge it yourself, or update the branch and then merge."
    exit 0
  fi
  if [ "$owner_approved" = true ] && { [ "$risk" = High ] || grep -qx needs-human <<<"$labels"; }; then
    update_branch "Approved by @$OWNER, but behind \`$base\`: merged \`$base\` in. The approval was on the old head: once CI is green on the updated head, Approve the updated head to merge it."
  fi
  update_branch "Clean but behind \`$base\`: merged \`$base\` in. CI, the review and the judge run again."
}

# Merge this head with MERGE_TOKEN and tidy up. $1: why, for the issue comments.
merge_pr() {
  wait_if_main_red
  # Main may have moved since the facts were read (the merge-cap scan takes a while): re-check, and
  # update instead of merging a head that wasn't tested on current main.
  behind=$(gh api "repos/$REPO/compare/$base...$head" --jq .behind_by)
  [[ $behind =~ ^[0-9]+$ ]] || { write_state "waiting: can't read behind" "$facts"; exit 0; }
  [ "$behind" -gt 0 ] && update_behind
  if [ "$MODE" != merge ]; then write_state "would merge" "$facts"; exit 0; fi
  [ -n "$MERGE_TOKEN" ] || { hand_off "Clean, but \`MERGE_TOKEN\` is not set."$'\n\n'"$facts"; exit 0; }
  # --match-head-commit: a push after this run's facts were read makes the merge fail.
  # The owner's PAT bypasses the ruleset, which is why CI, main and behind were checked above. Never --admin.
  if ! out=$(GH_TOKEN="$MERGE_TOKEN" act gh pr merge "$pr" -R "$REPO" --merge --match-head-commit "$head" 2>&1); then
    hand_off "Clean, but the merge failed: \`$out\`. If it says 401/403, \`MERGE_TOKEN\` has expired or lost access."$'\n\n'"$facts"
    exit 0
  fi
  # An owner's Approve on a needs-human PR got it here: the hand-off is over.
  if grep -qx needs-human <<<"$labels"; then remove_label "$pr" needs-human; fi
  if [[ $branch == claude/* ]]; then
    GH_TOKEN="$MERGE_TOKEN" act gh api -X DELETE "repos/$REPO/git/refs/heads/$branch" >/dev/null 2>&1 || true
  fi
  write_state "merged" "$facts"
  # GitHub closes "Fixes #n" issues on merge; say on each one what happened and why.
  for issue in $({ linked_issues "$pr_body"; branch_issue "$branch"; } | sort -u); do
    remove_label "$issue" in-progress
  done
  for issue in $(linked_issues "$pr_body"); do
    act gh api "repos/$REPO/issues/$issue/comments" \
      -f body="Merged in #$pr by the agent loop: $1.${RUN_LINK:+ [Judge run]($RUN_LINK)}" \
      >/dev/null || true
  done
  exit 0
}

# 3. Clean.
if [ "$clean" = true ] && [ "$risk" != High ]; then
  # The ruleset doesn't require up-to-date branches: test on current main before merging.
  # Update with MERGE_TOKEN so the push starts CI (review and judge follow). Not a fix round.
  # Not onto a red main, though: that just re-tests the PR against the breakage.
  if [ "$behind" -gt 0 ]; then
    wait_if_main_red
    update_behind
  fi

  # Global circuit breaker: a loop across PRs (fix PR → merge → new fix PR) isn't bounded by the
  # per-PR round cap. At the cap the PR waits (no hand-off): agent-judge.yml's scheduled sweep
  # decides again once older merges leave the 24 h window.
  since=$(date -u -d '24 hours ago' +%Y-%m-%dT%H:%M:%SZ 2>/dev/null || date -u -v-24H +%Y-%m-%dT%H:%M:%SZ)
  merged_count=0
  for n in $(gh pr list -R "$REPO" --state merged --search "merged:>=$since" --json number --jq '.[].number'); do
    ids=$(gh api "repos/$REPO/issues/$n/comments" \
      --jq ".[] | select(.user.login == \"github-actions[bot]\" and (.body | startswith(\"$MARKER\")) and (.body | contains(\"\\\"action\\\":\\\"merged\\\"\"))) | .id")
    if [ -n "$ids" ]; then
      merged_count=$((merged_count + 1))
    fi
  done
  if [ "$merged_count" -ge "$MERGE_CAP" ]; then
    write_state "waiting: merge cap" "Clean, but the loop already merged $merged_count PRs in the last 24 h (cap $MERGE_CAP). The scheduled sweep decides again later; merge it yourself to skip the wait."$'\n\n'"$facts"
    exit 0
  fi

  merge_pr "CI green, no open blocking findings, risk $risk"
fi

# 4. Clean but High risk: the owner's gate. Their Approve on this head merges it (no merge cap: a
# human decided), once main is green and the head is up to date: a behind head is updated, and the
# owner approves the new head. MERGE_TOKEN can't merge workflow changes, so those stay with the owner.
# A `.github/` change also needs a green Lint automation run (not one of the four CI jobs).
if [ "$clean" = true ]; then
  if [ "$owner_approved" = true ] && [ "$touches_workflows" != true ]; then
    if [ "$touches_dotgithub" = true ] && ! lint_ok_for_sha "$head"; then
      write_state "waiting: Lint automation" "Approved, but this PR changes \`.github/\` and has no successful Lint automation run for \`${head:0:7}\`. The judge merges once it passes: re-run it with \`gh workflow run agent-judge.yml -f pr=$pr\`."$'\n\n'"$facts"
      exit 0
    fi
    merge_pr "CI green, no open blocking findings, risk $risk, approved by @$OWNER"
  fi
  ready "Clean, High risk."$'\n\n'"$facts"
  exit 0
fi

# 5. Not clean: next fix round, or hand off at the cap.
round=$(grep -oE '^fix-round-[0-9]+$' <<<"$labels" | grep -oE '[0-9]+' | sort -n | tail -n1 || true)
round=${round:-0}
cap=3
# No fix rounds on Dependabot PRs: a round runs the new dependency's code next to a push token, and red
# minor/patch PRs rarely fix in one round anyway (majors were handed off above).
if [ "$author" = "dependabot[bot]" ]; then
  hand_off "Dependabot PR not clean. The loop runs no fix rounds on Dependabot PRs: usually Kotlin needs a bump first (see .github/README.md, Dependabot). Submit \"Request changes\" to start the fix agent anyway."$'\n\n'"$facts"
  exit 0
fi
if [ "$round" -ge "$cap" ]; then
  hand_off "Still not clean after $round fix round(s) (cap $cap)."$'\n\n'"$facts"
  exit 0
fi
next=$((round + 1))
if [ "$MODE" = comment ]; then write_state "would start fix round $next" "$facts"; exit 0; fi
[ "$round" -gt 0 ] && act gh api -X DELETE "repos/$REPO/issues/$pr/labels/fix-round-$round" >/dev/null 2>&1 || true
act gh api "repos/$REPO/issues/$pr/labels" -f "labels[]=fix-round-$next" >/dev/null
act gh workflow run agent-pr-fix.yml -R "$REPO" -f pr="$pr" -f reason=judge -f run_id="$run_id" -f sha="$head"
write_state "fix round started" "Round $next of $cap."$'\n\n'"$facts"
