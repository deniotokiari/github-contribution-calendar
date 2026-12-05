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
#                      start workflows, so CI and claude-fix-ci still run on main)
#   MODE               AGENT_LOOP_MODE: off | comment | fix | merge
#   FORCE              "true": re-decide even if this review result was already acted on
#   MERGE_CAP          max auto-merges per 24 h (default 10)
#   RUN_LINK           link to this judge run, shown in the state comment
#   JUDGE_PRINT_ONLY   "true": print the decision and the commands, change nothing (local testing)
# shellcheck disable=SC2016 # backticks in single quotes are Markdown, not command substitution
set -euo pipefail

: "${REPO:?}" "${OWNER:?}"
MODE=${MODE:-off}
FORCE=${FORCE:-false}
MERGE_CAP=${MERGE_CAP:-10}
PRINT_ONLY=${JUDGE_PRINT_ONLY:-false}
RUN_LINK=${RUN_LINK:-}
MERGE_TOKEN=${MERGE_TOKEN:-}
SCRIPTS=$(cd "$(dirname "$0")" && pwd)
MARKER='<!-- claude-judge -->'
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT

log() { echo "judge: $*" >&2; }

# Commands that change something go through here.
act() {
  if [ "$PRINT_ONLY" = true ]; then echo "  would run: $*" >&2; else "$@"; fi
}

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

state_comment() {
  gh api --paginate "repos/$REPO/issues/$pr/comments" \
    --jq ".[] | select(.user.login == \"github-actions[bot]\" and (.body | startswith(\"$MARKER\"))) | {id, body}" \
    | jq -s '.[0] // empty'
}

write_state() {
  local action=$1 text=$2 state body id
  state=$(jq -cn --arg k "$KEY" --arg a "$action" '{key: $k, action: $a}')
  body=$(printf '%s\n<!-- judge-state %s -->\n### Agent judge\n\n**Decision:** %s\n\n%s\n\n---\n<sub>Head %s · mode `%s`%s</sub>\n' \
    "$MARKER" "$state" "$action" "$text" "${head:0:7}" "$MODE" "${RUN_LINK:+ · [run]($RUN_LINK)}")
  log "decision: $action"
  if [ "$PRINT_ONLY" = true ]; then printf '%s\n' "$body" >&2; return; fi
  id=$(jq -r '.id // empty' <<<"$STATE_COMMENT")
  if [ -n "$id" ]; then
    gh api -X PATCH "repos/$REPO/issues/comments/$id" -f body="$body" >/dev/null
  else
    gh api "repos/$REPO/issues/$pr/comments" -f body="$body" >/dev/null
  fi
}

# ---------------------------------------------------------------- hand-off
linked_issues() {
  grep -oiE '(fix(e[sd])?|close[sd]?|resolve[sd]?) +#[0-9]+' <<<"$pr_body" | grep -oE '[0-9]+' | sort -u || true
}

hand_off() {
  local reason=$1
  if [ "$MODE" = comment ]; then write_state "would hand off" "$reason"; return; fi
  act gh api "repos/$REPO/issues/$pr/labels" -f 'labels[]=needs-human' >/dev/null
  act gh api "repos/$REPO/issues/$pr/assignees" -f "assignees[]=$OWNER" >/dev/null
  for issue in $(linked_issues); do
    act gh api "repos/$REPO/issues/$issue/labels" -f 'labels[]=needs-human' >/dev/null || true
  done
  write_state "handed off" "@$OWNER $reason"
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
if grep -qxE 'hold|needs-human' <<<"$labels"; then log "labeled hold/needs-human"; exit 0; fi

STATE_COMMENT=$(state_comment)
prev_state=$(jq -r '.body // ""' <<<"$STATE_COMMENT" | sed -n 's/^<!-- judge-state \(.*\) -->$/\1/p' | head -n1)

check_token_expiry

# ---------------------------------------------------------------- facts: owner review
# The owner's "Request changes" blocks only while it is on the current head: once the fix agent
# pushes, the review tracks the owner's threads like any other finding.
owner_review=$(gh api --paginate "repos/$REPO/pulls/$pr/reviews" \
  --jq ".[] | select(.user.login == \"$OWNER\" and (.state == \"APPROVED\" or .state == \"CHANGES_REQUESTED\" or .state == \"DISMISSED\")) | \"\(.state) \(.commit_id)\"" \
  | tail -n1)
if [ "$owner_review" = "CHANGES_REQUESTED $head" ]; then
  log "owner requested changes on this commit; the fix agent handles it"
  exit 0
fi

# ---------------------------------------------------------------- facts: CI
checks=$(gh api "repos/$REPO/commits/$head/check-runs?filter=latest&per_page=100" \
  --jq '[.check_runs[] | select(.name == "build" or .name == "unit-tests") | {name, status, conclusion}]')
if [ "$(jq '[.[] | select(.status == "completed")] | length' <<<"$checks")" -lt 2 ]; then
  log "CI not finished on ${head:0:7}"; exit 0
fi
build=$(jq -r 'map(select(.name == "build"))[0].conclusion' <<<"$checks")
tests=$(jq -r 'map(select(.name == "unit-tests"))[0].conclusion' <<<"$checks")
ci_ok=false
[ "$build" = success ] && [ "$tests" = success ] && ci_ok=true

run_json=$(gh api "repos/$REPO/actions/workflows/ci.yml/runs?head_sha=$head&event=pull_request&per_page=1" \
  --jq '.workflow_runs[0] // empty')
[ -n "$run_json" ] || { log "no CI run for ${head:0:7}"; exit 0; }
run_id=$(jq -r .id <<<"$run_json")
run_attempt=$(jq -r .run_attempt <<<"$run_json")
[ "$(jq -r .status <<<"$run_json")" = completed ] || { log "CI run $run_id still running"; exit 0; }

# ---------------------------------------------------------------- facts: review result
# Fail closed: no valid review for this exact head means no merge, no round, no label.
artifact=$(gh api "repos/$REPO/actions/runs/$run_id/artifacts?per_page=100" \
  --jq '[.artifacts[] | select(.name | test("^review-[0-9]+$")) | {name, n: (.name | ltrimstr("review-") | tonumber)}] | max_by(.n) | .name // empty')
KEY="$head:$run_id:${artifact:-none}"

prev_key=$(jq -r '.key // ""' <<<"${prev_state:-null}" 2>/dev/null || true)
prev_action=$(jq -r '.action // ""' <<<"${prev_state:-null}" 2>/dev/null || true)
if [ "$FORCE" != true ] && [ "$prev_key" = "$KEY" ] && [ "$prev_action" = "fix round started" ]; then
  log "a fix round was already started for $KEY"; exit 0
fi

review_ok=false
if [ -n "$artifact" ] && gh run download "$run_id" -R "$REPO" -n "$artifact" -D "$WORK/review" >/dev/null 2>&1 \
   && jq -e --arg h "$head" --argjson p "$pr" '.ok == true and .head_sha == $h and .pr == $p' "$WORK/review/review.json" >/dev/null 2>&1; then
  review_ok=true
fi
if [ "$review_ok" != true ]; then
  # claude-code-action refuses to run on a PR that changes workflow files (they must match main),
  # so such a PR never gets a review: hand it to the owner instead of waiting forever.
  if grep -q '^\.github/workflows/' <<<"$(gh api --paginate "repos/$REPO/pulls/$pr/files" --jq '.[].filename')"; then
    hand_off "This PR changes \`.github/workflows/\`, so the Claude review can't run on it (the action only runs workflow files identical to main). Review and merge it yourself."
    exit 0
  fi
  write_state "waiting: review unavailable" "No valid review result for \`${head:0:7}\` (CI run [$run_id]($(jq -r .html_url <<<"$run_json"))). Nothing is merged or fixed without one. Re-run the review job, or run \`gh workflow run agent-judge.yml -f pr=$pr\` once it has a result."
  exit 0
fi
review="$WORK/review/review.json"
review_risk=$(jq -r .risk "$review")
review_risk_reason=$(jq -r '.risk_reason // ""' "$review")

# ---------------------------------------------------------------- facts: path risk floor
# Parts of the High-risk rubric that show in the file list. The review can raise risk; it can't
# lower it below this.
gh api --paginate "repos/$REPO/pulls/$pr/files" --jq '.[] | {filename, patch}' | jq -s . > "$WORK/files.json"
path_reasons=$(jq -r '
  .[] | .filename as $f
  | if   ($f | test("^\\.github/"))                         then "`\($f)`: CI / repo automation"
    elif ($f == "CLAUDE.md")                                then "`\($f)`: agent and review instructions"
    elif ($f | test("(^|/)AndroidManifest\\.xml$"))          then "`\($f)`: manifest"
    elif ($f | test("(^|/)proguard-rules\\.pro$"))           then "`\($f)`: R8 rules"
    elif ($f | test("^build-logic/"))                       then "`\($f)`: build logic"
    elif ($f | test("^gradle/wrapper/"))                    then "`\($f)`: Gradle version"
    elif ($f | test("^settings\\.gradle\\.kts$"))            then "`\($f)`: build settings"
    elif ($f | test("^app/src/main/graphql/"))              then "`\($f)`: GraphQL query/schema"
    elif ($f == "app/build.gradle.kts" and ((.patch // "") | test("(?m)^[-+].*(versionCode|versionName|signing)")))
                                                            then "`\($f)`: version or signing"
    else empty end' "$WORK/files.json")
touches_workflows=false
jq -e 'any(.[]; .filename | startswith(".github/workflows/"))' "$WORK/files.json" >/dev/null && touches_workflows=true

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
REPO=$REPO OWNER=$OWNER "$SCRIPTS/pr-threads.sh" "$pr" --tracked > "$WORK/open.json"
open_threads=$(jq length "$WORK/open.json")
unposted=$(jq '(.unposted // []) | length' "$review")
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
  printf -- '- CI: build **%s**, unit-tests **%s**\n' "$build" "$tests"
  printf -- '- Open blocking findings: **%s**\n' "$open"
  jq -r '.[] | "  - \(.severity // "owner") `\(.path):\(.line // "file")` \(.body | sub("^\\s*\\*\\*[^*]+\\*\\*\\s*"; "") | split("\n")[0] | .[0:140])"' "$WORK/open.json"
  jq -r '(.unposted // [])[] | "  - \(.severity) `\(.path):\(.line)` \(.body | split("\n")[0] | .[0:140])"' "$review"
  printf -- '- Risk: **%s** (review: %s — %s)\n' "$risk" "$review_risk" "$review_risk_reason"
  [ -n "$path_reasons" ] && while IFS= read -r r; do printf '  - %s\n' "$r"; done <<<"$path_reasons"
  printf -- '- Mergeable: **%s**, behind `%s` by %s commit(s)\n' "$mergeable" "$base" "$behind"
)

if [ "$mergeable" = null ]; then
  write_state "waiting: mergeability unknown" "$facts"$'\n\n'"GitHub hasn't computed mergeability yet. Run \`gh workflow run agent-judge.yml -f pr=$pr\` to re-check."
  exit 0
fi

clean=false
[ "$ci_ok" = true ] && [ "$open" -eq 0 ] && [ "$mergeable" = true ] && clean=true

# ---------------------------------------------------------------- decision
# 1. Things the fix agent can't do: hand off without spending a round.
if [ "$dep_major" = true ]; then
  hand_off "Dependabot major update: High risk by the rubric, needs your review."$'\n\n'"$facts"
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

# 2. Flaky CI: one free re-run of the failed jobs before a fix round is spent.
if [ "$ci_ok" != true ] && [ "$run_attempt" = 1 ]; then
  failed_log=$(gh run view "$run_id" -R "$REPO" --log-failed 2>/dev/null | tail -c 300000 || true)
  if grep -qiE 'Could not (resolve|download|GET|HEAD)|Connection (reset|refused|timed out)|Read timed out|ETIMEDOUT|ECONNRESET|50[234] (Bad Gateway|Service Unavailable|Gateway Time)|lost communication with the server|runner has received a shutdown signal|Unable to (download|resolve) action' <<<"$failed_log"; then
    if [ "$MODE" = comment ]; then
      write_state "would re-run flaky CI" "$facts"
      exit 0
    fi
    act gh run rerun "$run_id" -R "$REPO" --failed
    write_state "re-running flaky CI" "The failure looks like infrastructure (network, download, runner), so the failed jobs run once more before a fix round."$'\n\n'"$facts"
    if [ "$PRINT_ONLY" != true ]; then
      sleep 30
      gh run watch "$run_id" -R "$REPO" --interval 30 >/dev/null 2>&1 || true
      gh workflow run agent-judge.yml -R "$REPO" -f pr="$pr"
    fi
    exit 0
  fi
fi

# 3. Clean.
if [ "$clean" = true ] && [ "$risk" != High ]; then
  # The ruleset doesn't require up-to-date branches: test on current main before merging.
  # Update with MERGE_TOKEN so the push starts CI (review and judge follow). Not a fix round.
  if [ "$behind" -gt 0 ]; then
    if [ "$MODE" = comment ]; then write_state "would update the branch" "$facts"; exit 0; fi
    [ -n "$MERGE_TOKEN" ] || { hand_off "Clean but behind \`$base\`, and \`MERGE_TOKEN\` is not set."$'\n\n'"$facts"; exit 0; }
    if ! out=$(GH_TOKEN="$MERGE_TOKEN" act gh api -X PUT "repos/$REPO/pulls/$pr/update-branch" -f expected_head_sha="$head" 2>&1); then
      hand_off "Clean but behind \`$base\`, and updating the branch failed: \`$out\`"$'\n\n'"$facts"
      exit 0
    fi
    write_state "updating branch" "Clean but behind \`$base\`: merged \`$base\` in. CI, the review and the judge run again."$'\n\n'"$facts"
    exit 0
  fi

  # Global circuit breaker: a loop across PRs (fix PR → merge → new fix PR) isn't bounded by the
  # per-PR round cap.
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
    hand_off "Clean, but the loop already merged $merged_count PRs in the last 24 h (cap $MERGE_CAP). Merge it yourself, or wait and run \`gh workflow run agent-judge.yml -f pr=$pr\`."$'\n\n'"$facts"
    exit 0
  fi

  if [ "$MODE" != merge ]; then write_state "would merge" "$facts"; exit 0; fi
  [ -n "$MERGE_TOKEN" ] || { hand_off "Clean, but \`MERGE_TOKEN\` is not set."$'\n\n'"$facts"; exit 0; }
  # --match-head-commit: a push after this run's facts were read makes the merge fail.
  # The owner's PAT bypasses the ruleset, which is why CI was checked above. Never --admin.
  if ! out=$(GH_TOKEN="$MERGE_TOKEN" act gh pr merge "$pr" -R "$REPO" --merge --match-head-commit "$head" 2>&1); then
    hand_off "Clean, but the merge failed: \`$out\`. If it says 401/403, \`MERGE_TOKEN\` has expired or lost access."$'\n\n'"$facts"
    exit 0
  fi
  if [[ $branch == claude/* ]]; then
    GH_TOKEN="$MERGE_TOKEN" act gh api -X DELETE "repos/$REPO/git/refs/heads/$branch" >/dev/null 2>&1 || true
  fi
  write_state "merged" "$facts"
  # GitHub closes "Fixes #n" issues on merge; say on each one what happened and why.
  for issue in $(linked_issues); do
    act gh api "repos/$REPO/issues/$issue/comments" \
      -f body="Merged in #$pr by the agent loop: CI green, no open blocking findings, risk $risk.${RUN_LINK:+ [Judge run]($RUN_LINK)}" \
      >/dev/null || true
  done
  exit 0
fi

# 4. Clean but High risk: the owner decides.
if [ "$clean" = true ]; then
  hand_off "Clean, waiting for you: High risk."$'\n\n'"$facts"
  exit 0
fi

# 5. Not clean: next fix round, or hand off at the cap.
round=$(grep -oE '^fix-round-[0-9]+$' <<<"$labels" | grep -oE '[0-9]+' | sort -n | tail -n1 || true)
round=${round:-0}
cap=3
[ "$author" = "dependabot[bot]" ] && cap=1   # majors were handed off above; red minor/patch PRs rarely fix in one go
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
