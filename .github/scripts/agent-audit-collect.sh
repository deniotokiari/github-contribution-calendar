#!/usr/bin/env bash
# Collects a week of agent-loop activity for the weekly audit (agent-audit.yml). No model here:
# everything the audit reports as a number is computed in this script.
#
#   agent-audit-collect.sh <out-dir>
#
# Env: REPO, OWNER, GH_TOKEN, DAYS (default 7), MERGE_TOKEN (optional, for its expiry date).
# Writes to <out-dir>: window.json, runs.json, prs.json, merged/<n>.diff, merged/<n>.threads.json,
# needs_human.json, stuck.json, main_ci.json, reverts.txt, audit_issues.json, metrics.json (with an
# `outcome` block: owner touch, cost per loop merge, reverts and CI-fix PRs), and
# activity (the word "none" when the loop did nothing in the window).
# shellcheck disable=SC2016 # jq programs in single quotes
set -euo pipefail

out=${1:?usage: agent-audit-collect.sh <out-dir>}
: "${REPO:?}" "${OWNER:?}"
DAYS=${DAYS:-7}
mkdir -p "$out/merged"

iso() { date -u -d "$1" +%Y-%m-%dT%H:%M:%SZ 2>/dev/null || date -u -v"$2" +%Y-%m-%dT%H:%M:%SZ; }
since=$(iso "$DAYS days ago" "-${DAYS}d")
stale=$(iso "2 days ago" "-2d")
now=$(date -u +%Y-%m-%dT%H:%M:%SZ)
jq -n --arg s "$since" --arg u "$now" --argjson d "$DAYS" '{since: $s, until: $u, days: $d}' > "$out/window.json"

# gh shows bot authors as "app/<name>"; REST and the loop use "<name>[bot]".
norm='def norm: if (. // "") | startswith("app/") then "\(.[4:])[bot]" else . end;'

# gh calls inside `while read` loops get </dev/null: gh doesn't read stdin today, but this keeps the
# loops safe if a command ever does.

# ---------------------------------------------------------------- runs + Claude cost
: > "$out/runs.jsonl"
for wf in "Agent issue" "Agent judge" "Agent PR fix" "Claude CI Fix" "CI"; do
  gh run list -R "$REPO" -w "$wf" --created ">=$since" -L 200 \
    --json databaseId,workflowName,event,status,conclusion,createdAt,updatedAt,headBranch,displayTitle,url \
    --jq '.[]' >> "$out/runs.jsonl" || true
done
# Claude cost and turns from the logs of runs that start Claude (CI only for PRs: the review job).
: > "$out/costs.jsonl"
jq -c 'select(.status == "completed" and .conclusion != "skipped")
       | select(.workflowName != "Agent judge")
       | select(.workflowName != "CI" or .event == "pull_request")' "$out/runs.jsonl" \
| head -n 150 | while IFS= read -r r; do
    id=$(jq -r .databaseId <<<"$r")
    stats=$(gh run view "$id" -R "$REPO" --log 2>/dev/null </dev/null \
      | grep -oE '"(total_cost_usd|num_turns)": ?[0-9.]+' | tr -d ' "' || true)
    cost=$(grep '^total_cost_usd:' <<<"$stats" | cut -d: -f2 | paste -sd+ - | bc 2>/dev/null || true)
    turns=$(grep '^num_turns:' <<<"$stats" | cut -d: -f2 | paste -sd+ - | bc 2>/dev/null || true)
    jq -cn --argjson id "$id" --arg c "${cost:-}" --arg t "${turns:-}" \
      '{id: $id, cost_usd: (if $c == "" then null else ($c | tonumber) end), turns: (if $t == "" then null else ($t | tonumber) end)}' >> "$out/costs.jsonl"
  done
jq -s --slurpfile c <(jq -s . "$out/costs.jsonl") '
  ($c[0] | map({key: (.id | tostring), value: .}) | from_entries) as $cost
  | map(. + {
      duration_s: (((.updatedAt | fromdateiso8601) - (.createdAt | fromdateiso8601))),
      cost_usd: $cost[(.databaseId | tostring)].cost_usd,
      turns: $cost[(.databaseId | tostring)].turns })' "$out/runs.jsonl" > "$out/runs.json"

# ---------------------------------------------------------------- PRs in scope
gh pr list -R "$REPO" --state all --search "updated:>=$since" -L 100 \
  --json number,title,author,state,createdAt,mergedAt,mergedBy,labels,headRefName,url,additions,deletions,changedFiles \
  | jq "$norm"' [ .[] | .author = (.author.login | norm) | .mergedBy = (.mergedBy.login // null)
           | .labels = [.labels[].name]
           | select(.author == "'"$OWNER"'" or .author == "claude[bot]" or .author == "dependabot[bot]") ]' \
  > "$out/prs.base.json"

echo '[]' > "$out/prs.json"
jq -c '.[]' "$out/prs.base.json" | while IFS= read -r p; do
  n=$(jq -r .number <<<"$p")
  comments=$(gh api --paginate "repos/$REPO/issues/$n/comments" \
    --jq '.[] | select(.user.login == "github-actions[bot]") | {body}' </dev/null | jq -s .)
  judge=$(jq '[.[] | .body | select(startswith("<!-- claude-judge -->"))][0] // ""' <<<"$comments")
  review=$(jq '[.[] | .body | select(startswith("<!-- claude-pr-review -->"))][0] // ""' <<<"$comments")
  jq --argjson j "$judge" --argjson r "$review" '
    . + {
      judge_action: ([$j | capture("judge-state (?<s>\\{.*\\}) -->")? | .s | fromjson? | .action] | first // null),
      judge_text: ($j | split("\n") | map(select(startswith("- ") or startswith("  - ") or startswith("@"))) | join("\n") | .[0:1500]),
      review_risk: ([$r | capture("## Risk: (?<x>Low|Medium|High)")? | .x] | first // null),
      review_open_findings: ([$r | capture("Open blocking findings: (?<x>[0-9?]+)")? | .x] | first // null),
      review_ran: (if $r == "" then null else ($r | contains("did not produce a result") | not) end),
      fix_rounds: ([.labels[] | capture("^fix-round-(?<n>[0-9]+)$").n | tonumber] | max // 0)
    }' <<<"$p" > "$out/pr.json"
  jq --slurpfile p "$out/pr.json" '. + $p' "$out/prs.json" > "$out/prs.tmp" && mv "$out/prs.tmp" "$out/prs.json"

  # Merged by the loop in the window: keep the diff and every thread for the re-review.
  if [ "$(jq -r '.judge_action == "merged" and (.mergedAt // "") >= "'"$since"'"' "$out/pr.json")" = true ]; then
    gh pr diff "$n" -R "$REPO" </dev/null | head -c 60000 > "$out/merged/$n.diff" || true
    [ "$(wc -c < "$out/merged/$n.diff")" -ge 60000 ] && printf '\n[diff truncated at 60 KB]\n' >> "$out/merged/$n.diff"
    REPO=$REPO OWNER=$OWNER "$(dirname "$0")/pr-threads.sh" "$n" </dev/null > "$out/merged/$n.threads.json" || echo '[]' > "$out/merged/$n.threads.json"
  fi
done
rm -f "$out/pr.json" "$out/prs.base.json"

# ---------------------------------------------------------------- open hand-offs and stuck PRs
{
  gh pr list -R "$REPO" --state open --label needs-human --json number,title,url,createdAt,updatedAt --jq '.[] | . + {kind: "pr"}'
  gh issue list -R "$REPO" --state open --label needs-human --json number,title,url,createdAt,updatedAt --jq '.[] | . + {kind: "issue"}'
} | jq -s . > "$out/needs_human.json"
jq --arg stale "$stale" '[ .[] | select(.state == "OPEN" and .updatedAt < $stale
      and ((.labels | index("needs-human")) | not) and ((.labels | index("hold")) | not)) ]' \
  <(gh pr list -R "$REPO" --state open -L 100 --json number,title,url,author,updatedAt,labels,state \
      | jq "$norm"' [ .[] | .author = (.author.login | norm) | .labels = [.labels[].name]
               | select(.author == "'"$OWNER"'" or .author == "claude[bot]" or .author == "dependabot[bot]") ]') \
  > "$out/stuck.json"

# ---------------------------------------------------------------- main
jq '[ .[] | select(.workflowName == "CI" and .event == "push" and .headBranch == "main")
      | {conclusion, createdAt, url} ]' "$out/runs.json" > "$out/main_ci.json"
git log --since="$since" --format='%h %an %s' origin/main 2>/dev/null | grep -E ' Revert ' > "$out/reverts.txt" || true

# ---------------------------------------------------------------- earlier audit issues
gh issue list -R "$REPO" --state open --label agent-audit -L 100 --json number,title,body,url \
  --jq '[ .[] | {number, title, url, audit_id: ([.body | capture("<!-- agent-audit-id: (?<id>[a-z0-9-]+) -->")? | .id] | first // null),
                 summary: (.body | contains("<!-- agent-audit-summary -->"))} ]' > "$out/audit_issues.json"

# ---------------------------------------------------------------- MERGE_TOKEN expiry
token_days=null
if [ -n "${MERGE_TOKEN:-}" ]; then
  exp=$(GH_TOKEN="$MERGE_TOKEN" gh api -i /rate_limit 2>/dev/null | tr -d '\r' \
    | awk -F': ' 'tolower($1) == "github-authentication-token-expiration" {print $2}') || true
  if [ -n "$exp" ]; then
    exp_s=$(date -u -d "$exp" +%s 2>/dev/null || date -u -j -f '%Y-%m-%d %H:%M:%S UTC' "$exp" +%s 2>/dev/null || echo "")
    [ -n "$exp_s" ] && token_days=$(( (exp_s - $(date -u +%s)) / 86400 ))
  fi
fi

# ---------------------------------------------------------------- metrics
jq -n --slurpfile runs "$out/runs.json" --slurpfile prs "$out/prs.json" --slurpfile nh "$out/needs_human.json" \
      --slurpfile stuck "$out/stuck.json" --slurpfile main "$out/main_ci.json" --argjson token_days "$token_days" \
      --arg since "$since" '
  ($runs[0]) as $r | ($prs[0]) as $p |
  def by_wf($w): [$r[] | select(.workflowName == $w and .conclusion != "skipped")];
  {
    issue_agent_runs:  (by_wf("Agent issue") | length),
    agent_prs_opened:  ([$p[] | select(.author == "claude[bot]" and (.headRefName | startswith("claude/issue-")) and .createdAt >= $since)] | length),
    judge_runs:        (by_wf("Agent judge") | length),
    fix_runs:          (by_wf("Agent PR fix") | length),
    ci_fix_runs:       (by_wf("Claude CI Fix") | length),
    merged_by_loop:    ([$p[] | select(.judge_action == "merged")] | length),
    handed_off:        ([$p[] | select(.judge_action == "handed off")] | length),
    prs_with_rounds:   ([$p[] | select(.fix_rounds > 0)] | length),
    prs_at_round_cap:  ([$p[] | select(.fix_rounds >= 3)] | length),
    reviews_missing:   ([$p[] | select(.review_ran == false)] | length),
    agent_run_failures: ([$r[] | select((.workflowName | test("^Agent|Claude CI Fix")) and .conclusion == "failure")] | length),
    main_ci_failures:  ([$main[0][] | select(.conclusion == "failure")] | length),
    main_ci_runs:      ($main[0] | length),
    open_needs_human:  ($nh[0] | length),
    stuck_prs:         ($stuck[0] | length),
    claude_cost_usd:   ([$r[] | .cost_usd // 0] | add // 0 | . * 100 | round / 100),
    claude_cost_by_workflow: ($r | group_by(.workflowName) | map({key: .[0].workflowName, value: ([.[] | .cost_usd // 0] | add | . * 100 | round / 100)}) | from_entries),
    merge_token_days_left: $token_days
  }
  # Outcome: is the loop worth it? Owner touch, cost per result, and merges that had to be undone.
  | ([$p[] | select((.author == "claude[bot]" or .author == "dependabot[bot]") and (.mergedAt // "") >= $since)]) as $merged
  | ([$merged[] | select(.judge_action == "merged")] | length) as $by_loop
  | . + { outcome: {
      bot_prs_merged:          ($merged | length),
      bot_prs_merged_by_owner: (($merged | length) - $by_loop),
      cost_per_loop_merge_usd: (if $by_loop > 0 then (.claude_cost_usd / $by_loop * 100 | round / 100) else null end),
      revert_prs:              ([$p[] | select((.headRefName // "") | startswith("claude/revert-")) | select(.createdAt >= $since)] | length),
      ci_fix_prs:              ([$p[] | select((.headRefName // "") | startswith("claude/fix-ci-")) | select(.createdAt >= $since)] | length)
    } }' > "$out/metrics.json"

if [ "$(jq '.issue_agent_runs + .judge_runs + .fix_runs + .ci_fix_runs + .open_needs_human + .stuck_prs' "$out/metrics.json")" -eq 0 ]; then
  echo none > "$out/activity"
else
  echo some > "$out/activity"
fi
cat "$out/metrics.json"
