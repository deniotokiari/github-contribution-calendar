#!/usr/bin/env bash
# Posts the weekly agent-loop audit (agent-audit.yml): one summary issue, plus one issue per
# finding. A finding whose id matches an open audit issue gets a "seen again" comment instead of
# a duplicate. Issues are created with GITHUB_TOKEN, so they never start the issue agent.
#
#   agent-audit-publish.sh <data-dir> <analysis.json>
#
# Env: REPO, OWNER, GH_TOKEN, RUN_LINK, AUDIT_PRINT_ONLY ("true": print, change nothing).
# shellcheck disable=SC2016 # Markdown backticks and jq programs in single quotes
set -euo pipefail

dir=${1:?usage: agent-audit-publish.sh <data-dir> <analysis.json>}
analysis=${2:?}
: "${REPO:?}" "${OWNER:?}"
RUN_LINK=${RUN_LINK:-}
PRINT_ONLY=${AUDIT_PRINT_ONLY:-false}
LABEL=agent-audit
SUMMARY_MARKER='<!-- agent-audit-summary -->'

# In print-only mode, prints the command and a fake issue URL (gh issue create prints the URL).
act() { if [ "$PRINT_ONLY" = true ]; then echo "  would run: $1 $2 $3 $4 …" >&2; echo "https://github.com/$REPO/issues/0"; else "$@"; fi; }

since=$(jq -r '.since[0:10]' "$dir/window.json")
until=$(jq -r '.until[0:10]' "$dir/window.json")
valid=false
jq -e '(.summary_markdown | type) == "string" and (.findings | type) == "array"' "$analysis" >/dev/null 2>&1 && valid=true

[ "$PRINT_ONLY" = true ] || gh label create "$LABEL" -R "$REPO" --color 1D76DB \
  --description "Weekly audit of the agent loop: for human review" >/dev/null 2>&1 || true

# ---------------------------------------------------------------- findings
lines=""
if [ "$valid" = true ]; then
  while IFS= read -r f; do
    id=$(jq -r '.id | ascii_downcase | gsub("[^a-z0-9-]"; "-")' <<<"$f")
    title=$(jq -r .title <<<"$f")
    sev=$(jq -r .severity <<<"$f")
    existing=$(jq -r --arg id "$id" '[.[] | select(.audit_id == $id)][0].number // empty' "$dir/audit_issues.json")
    if [ -n "$existing" ]; then
      act gh api "repos/$REPO/issues/$existing/comments" \
        -f body="$(printf 'Seen again in the audit of %s – %s.%s\n\n%s' "$since" "$until" "${RUN_LINK:+ [Run]($RUN_LINK)}" "$(jq -r .evidence <<<"$f")")" >/dev/null
      lines+="- #$existing **$sev** $title (seen again)"$'\n'
    else
      body=$(jq -r --arg id "$id" --arg s "$since" --arg u "$until" --arg run "$RUN_LINK" '
        "<!-- agent-audit-id: \($id) -->\n" +
        "Found by the weekly agent-loop audit (\($s) – \($u))" + (if $run != "" then ", [run](\($run))" else "" end) + ".\n\n" +
        "**Severity:** \(.severity) · **Category:** \(.category)\n\n" +
        "## What was found\n\n\(.evidence)\n\n## Recommendation\n\n\(.recommendation)\n\n" +
        "---\n<sub>For human review. To let the agent loop fix it, add the `auto-fix` label.</sub>"' <<<"$f")
      url=$(act gh issue create -R "$REPO" --title "[audit] $title" --label "$LABEL" --assignee "$OWNER" --body "$body")
      lines+="- #${url##*/} **$sev** $title (new)"$'\n'
    fi
  done < <(jq -c '.findings[] | select(.severity == "high" or .severity == "medium" or .severity == "low")' "$analysis")
fi

# ---------------------------------------------------------------- summary
metrics_table=$(jq -r '
  def row($k; $v): "| \($k) | \($v) |";
  "| Metric | Value |", "|---|---|",
  row("**Outcome:** bot PRs merged / by the loop alone / by the owner"; (.outcome // {}) as $o | "\($o.bot_prs_merged // "?") / \(.merged_by_loop) / \($o.bot_prs_merged_by_owner // "?")"),
  row("**Outcome:** Claude cost per loop merge (USD)"; (.outcome.cost_per_loop_merge_usd // "n/a")),
  row("**Outcome:** revert PRs / CI-fix PRs (merges that broke main)"; "\(.outcome.revert_prs // "?") / \(.outcome.ci_fix_prs // "?")"),
  row("Issue agent runs / agent PRs opened"; "\(.issue_agent_runs) / \(.agent_prs_opened)"),
  row("Judge runs / merged by the loop / handed off"; "\(.judge_runs) / \(.merged_by_loop) / \(.handed_off)"),
  row("Fix agent runs / PRs with fix rounds / at the cap"; "\(.fix_runs) / \(.prs_with_rounds) / \(.prs_at_round_cap)"),
  row("PRs without a review result"; .reviews_missing),
  row("Failed agent runs"; .agent_run_failures),
  row("CI on main: runs / failures"; "\(.main_ci_runs) / \(.main_ci_failures)"),
  row("Claude CI Fix runs"; .ci_fix_runs),
  row("Open needs-human / stuck PRs"; "\(.open_needs_human) / \(.stuck_prs)"),
  row("Claude cost (USD)"; "\(.claude_cost_usd) (" + (.claude_cost_by_workflow | to_entries | map("\(.key): \(.value)") | join(", ")) + ")"),
  row("MERGE_TOKEN days left"; (.merge_token_days_left // "unknown"))' "$dir/metrics.json")

if [ "$valid" = true ]; then
  analysis_md=$(jq -r .summary_markdown "$analysis")
else
  analysis_md="**The analysis step produced no result**, so only the metrics are shown. See the run."
fi
summary=$(printf '%s\n## Agent loop audit: %s – %s\n\n%s\n\n%s\n\n## Findings\n\n%s\n---\n<sub>Weekly audit%s. Findings are separate issues labeled `%s`.</sub>\n' \
  "$SUMMARY_MARKER" "$since" "$until" "$metrics_table" "$analysis_md" "${lines:-No findings that need action.}" \
  "${RUN_LINK:+ · [run]($RUN_LINK)}" "$LABEL")

new=$(act gh issue create -R "$REPO" --title "Agent loop audit: $since – $until" --label "$LABEL" --assignee "$OWNER" --body "$summary")
echo "summary: $new"
[ "$PRINT_ONLY" = true ] && printf '%s\n' "$summary" >&2

# Only the latest summary stays open.
for old in $(jq -r '.[] | select(.summary) | .number' "$dir/audit_issues.json"); do
  act gh issue close "$old" -R "$REPO" --reason completed --comment "Superseded by $new." >/dev/null
done
