#!/usr/bin/env bash
# Hands queued weekly-review bundle issues to the issue agent (agent-issue-drip.yml), a few at a time
# so the agent loop keeps free slots for other work. Also closes a bundle as not planned when its
# agent PR was closed without merging; that also removes `in-progress` from the issue of any agent PR
# closed unmerged.
#
#   agent-issue-drip.sh
#
# Env: REPO, MODE (AGENT_LOOP_MODE), GH_TOKEN; EVENT_HEAD_REF and EVENT_MERGED on the pull_request
# event only; PRINT_ONLY ("true": print mutations, change nothing).
# shellcheck disable=SC2016 # Markdown backticks in single quotes
set -euo pipefail

here=$(dirname "$0")
# shellcheck source=lib.sh
source "$here/lib.sh"
# shellcheck source=weekly-review-lib.sh
source "$here/weekly-review-lib.sh"

: "${REPO:?}"
MODE=${MODE:-off}
CAP=3

# ---------------------------------------------------------------- rejected bundle
if [ -n "${EVENT_HEAD_REF:-}" ]; then
  n=$(wr_rejected_issue "$EVENT_HEAD_REF" "${EVENT_MERGED:-}")
  if [ -n "$n" ]; then
    remove_label "$n" in-progress
    labels=$(gh issue view "$n" -R "$REPO" --json state,labels \
      --jq 'if .state == "OPEN" then [.labels[].name] | join(",") else "" end') || {
      echo "::warning::could not look up #$n: not closing it"
      labels=""
    }
    if [[ ",$labels," == *,weekly-review,* ]]; then
      act gh issue close "$n" -R "$REPO" --reason "not planned" \
        --comment "Rejected: the agent PR (\`$EVENT_HEAD_REF\`) was closed without merging. Reopen this issue and add \`queued\` to retry."
      echo "closed #$n as not planned"
    fi
  fi
fi

# ---------------------------------------------------------------- drip
case "$MODE" in
  comment | fix | merge) ;;
  *) echo "AGENT_LOOP_MODE is '$MODE': nothing to dispatch"; exit 0 ;;
esac

# Active issue runs started by dispatch (the drip's own), or empty on failure.
dispatch_runs() {
  local s c total=0
  for s in queued in_progress; do
    c=$(gh run list -R "$REPO" -w agent-issue.yml -e workflow_dispatch -s "$s" --json databaseId --jq length) || return 1
    [[ $c =~ ^[0-9]+$ ]] || return 1
    total=$((total + c))
  done
  echo "$total"
}

if over_budget; then
  echo "budget reached: dispatching nothing"
  exit 0
fi

prs=$(gh pr list -R "$REPO" --label agent --state open --json number --jq length)
queued=$(gh run list -R "$REPO" -w agent-issue.yml -s queued --json databaseId --jq length)
running=$(gh run list -R "$REPO" -w agent-issue.yml -s in_progress --json databaseId --jq length)
for v in "$prs" "$queued" "$running"; do
  [[ $v =~ ^[0-9]+$ ]] || { echo "::error::unexpected count from gh: '$v'" >&2; exit 1; }
done
runs=$((queued + running))

free=$(wr_free_agent_slots "$CAP" "$prs" "$runs")
echo "open agent PRs: $prs, active issue runs: $runs, free slots: $free"
[ "$free" -gt 0 ] || { echo "no free slots"; exit 0; }

issues=$(mktemp)
trap 'rm -f "$issues"' EXIT
gh issue list -R "$REPO" --label weekly-review --state open -L 100 --json number,createdAt,labels,body \
  --jq '[.[] | {number, created_at: .createdAt, labels, body}]' >"$issues"

picks=$(wr_drip_pick "$free" "$issues")
[ -n "$picks" ] || { echo "nothing to dispatch"; exit 0; }

base=$(dispatch_runs) || { echo "::warning::could not count dispatch runs: not waiting for them"; base=""; }
failed=0
sent=0
while IFS= read -r n; do
  # in-progress goes on at dispatch, not when the run's gate starts: a drip in between would see
  # neither label and could hand out an overlapping bundle. The gate never reads in-progress, and
  # it removes it again when it stops before starting the agent.
  act gh issue edit "$n" -R "$REPO" --remove-label queued --add-label in-progress
  if act gh workflow run agent-issue.yml -R "$REPO" -f issue="$n"; then
    echo "dispatched #$n"
    sent=$((sent + 1))
  else
    echo "::warning::dispatch of #$n failed: queued again"
    act gh issue edit "$n" -R "$REPO" --add-label queued --remove-label in-progress || echo "::warning::could not re-add queued to #$n"
    failed=1
  fi
done <<<"$picks"

# gh workflow run returns before the run shows up in the run list. Wait until the dispatched runs
# are visible, so the next drip (and the free-slot count) sees them. The concurrency group holds
# the lock meanwhile.
if [ "$sent" -gt 0 ] && [ -n "$base" ]; then
  if [ "${PRINT_ONLY:-false}" = true ]; then
    echo "would wait for $sent dispatched run(s) to appear (baseline $base)"
  else
    want=$((base + sent))
    for _ in $(seq 12); do
      now=$(dispatch_runs) || now=0
      [ "$now" -ge "$want" ] && break
      sleep 5
    done
    [ "${now:-0}" -ge "$want" ] || echo "::warning::dispatched runs not visible after 60 s ($now of $want): continuing"
  fi
fi
exit "$failed"
