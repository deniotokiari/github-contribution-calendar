#!/usr/bin/env bash
# Posts the weekly agent-loop audit (agent-audit.yml): one summary issue, plus one issue per
# finding. A finding whose id matches an open audit issue gets a "seen again" comment instead of
# a duplicate; one the owner closed as not planned (audit_closed.json, same id or same title) is
# not filed again unless it is high severity. Counts (merged PRs by class) are computed here from prs.json, one population.
# Merged PRs the analysis didn't list in `reviewed_prs` are flagged. Issues are created with GITHUB_TOKEN, so they never start the issue agent.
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

closed_file="$dir/audit_closed.json"
[ -f "$closed_file" ] || { closed_file="$dir/.audit_closed.empty.json"; echo '[]' > "$closed_file"; }

# ---------------------------------------------------------------- findings
lines=""
if [ "$valid" = true ]; then
  while IFS= read -r f; do
    id=$(jq -r '.id | ascii_downcase | gsub("[^a-z0-9-]"; "-")' <<<"$f")
    title=$(jq -r .title <<<"$f")
    sev=$(jq -r .severity <<<"$f")
    existing=$(jq -r --arg id "$id" '[.[] | select(.audit_id == $id)][0].number // empty' "$dir/audit_issues.json")
    declined=$(jq -r --arg id "$id" --arg t "[audit] $title" '[.[] | select(.audit_id == $id or .title == $t)][0].number // empty' "$closed_file")
    # A high finding is filed even when the owner declined an earlier one: only lower severities stay quiet.
    if [ -z "$existing" ] && [ -n "$declined" ] && [ "$sev" != high ]; then
      lines+="- #$declined **$sev** $title (closed as not planned: not filed again)"$'\n'
    elif [ -n "$existing" ]; then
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
# Merged bot PRs, one population (prs.json, merge_class): by the judge alone, after the owner's
# approval, or by the owner. The parts always add up to the total.
merged_counts=$(jq -r '[.[] | select(.merge_class != null)] as $m
  | "\($m | length) / \([$m[] | select(.merge_class == "loop")] | length) / \([$m[] | select(.merge_class == "owner_approved")] | length) / \([$m[] | select(.merge_class == "owner")] | length)"' "$dir/prs.json")
metrics_table=$(jq -r --arg merged "$merged_counts" '
  def row($k; $v): "| \($k) | \($v) |";
  "| Metric | Value |", "|---|---|",
  row("**Outcome:** bot PRs merged / by the loop alone / owner-approved / by the owner (total = the three parts)"; $merged),
  row("**Outcome:** Claude cost per loop merge (USD)"; (.outcome.cost_per_loop_merge_usd // "n/a")),
  row("Issue agent runs / agent PRs opened"; "\(.issue_agent_runs) / \(.agent_prs_opened)"),
  row("Judge runs / PRs whose last judge decision is a hand-off"; "\(.judge_runs) / \(.handed_off)"),
  row("Fix agent runs / PRs with fix rounds / at the cap"; "\(.fix_runs) / \(.prs_with_rounds) / \(.prs_at_round_cap)"),
  row("PRs without a review result"; .reviews_missing),
  row("Failed agent runs"; .agent_run_failures),
  row("CI on main: runs / failures"; "\(.main_ci_runs) / \(.main_ci_failures)"),
  row("Open needs-human / ready-to-merge / stuck PRs"; "\(.open_needs_human) / \(.ready_to_merge // 0) / \(.stuck_prs)"),
  row("Claude cost (USD)"; "\(.claude_cost_usd) (" + (.claude_cost_by_workflow | to_entries | map("\(.key): \(.value)") | join(", ")) + ")"),
  row("MERGE_TOKEN days left"; (.merge_token_days_left // "unknown"))' "$dir/metrics.json")

if [ "$valid" = true ]; then
  analysis_md=$(jq -r .summary_markdown "$analysis")
  # The judge's merges (alone or owner-approved) must each have been re-reviewed.
  missing=$(jq -r --slurpfile a "$analysis" '($a[0].reviewed_prs | if type == "array" then . else [] end) as $r
    | [.[] | select(.merge_class == "loop" or .merge_class == "owner_approved") | .number | select(. as $n | $r | index($n) | not)]
    | map("#\(.)") | join(", ")' "$dir/prs.json")
  if [ -n "$missing" ]; then
    analysis_md+=$'\n\n'"**Merged PRs not reported as reviewed:** $missing. The analysis skipped them; re-review them by hand."
  fi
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
