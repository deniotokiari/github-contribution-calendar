#!/usr/bin/env bash
# The judge's scheduled sweep (agent-judge.yml, `schedule`): decides again on open PRs whose last
# decision was a wait that no event ends: the waits below. Merge cap: older merges leave the
# 24 h window. Mergeability unknown: GitHub computes it later. Main red, or main CI/behind/Lint
# automation unreadable: they change without an event on this PR. Any other state starts again from
# CI, a push or the owner.
#
# It also restarts the work Claude's usage limit stopped (see park_on_limit in lib.sh): the review
# through the judge ("waiting: Claude usage limit"), and the issue agent and the fix agent from the
# `claude-limit` label and its marker comment, once the marker's reset time has passed.
#
#   agent-judge-sweep.sh
#
# Env: as agent-judge.sh (REPO, OWNER, GH_TOKEN, MERGE_TOKEN, MODE, MERGE_CAP, RUN_LINK,
# JUDGE_PRINT_ONLY). JUDGE (tests only): the command run per PR instead of agent-judge.sh.
set -euo pipefail

: "${REPO:?}" "${OWNER:?}"
SCRIPTS=$(cd "$(dirname "$0")" && pwd)
JUDGE=${JUDGE:-"$SCRIPTS/agent-judge.sh"}
PRINT_ONLY=${JUDGE_PRINT_ONLY:-${PRINT_ONLY:-false}}   # act (lib.sh): print, don't dispatch
# shellcheck source=lib.sh
source "$SCRIPTS/lib.sh"   # marker_comment, limit_state, fmt_utc, remove_label, act
MARKER='<!-- claude-judge -->'

# Open, same-repo, non-draft PRs. The judge checks the rest again (author, labels, CI).
prs=$(gh pr list -R "$REPO" --state open --limit 100 --json number,isDraft,isCrossRepository \
  --jq '.[] | select((.isDraft | not) and (.isCrossRepository | not)) | .number')

n=0
for pr in $prs; do
  action=$(marker_comment "$pr" "$MARKER" | jq -r '.body // ""' \
    | sed -n 's/^<!-- judge-state \(.*\) -->$/\1/p' | head -n1 | jq -r '.action // ""' 2>/dev/null || true)
  case "$action" in
    "waiting: merge cap"|"waiting: mergeability unknown"|"waiting: main is red"|"waiting: can't read main CI"|"waiting: can't read behind"|"waiting: Lint automation"|"waiting: Claude usage limit")
      echo "sweep: PR #$pr ($action): deciding again"
      n=$((n + 1))
      "$JUDGE" "$pr" || echo "::warning::judge failed on PR #$pr"
      ;;
  esac
done
echo "sweep: $n PR(s) decided again"

# ---------------------------------------------------------------- parked by Claude's usage limit
# Open issues and PRs labeled `claude-limit` (the issues API lists both). The label is the switch:
# removing it by hand stops the retry. It goes once the run is dispatched again; the marker comment
# stays, so park_on_limit counts a new limit as the next try.
now=$(date -u +%s)
parked=$(gh api --paginate "repos/$REPO/issues?labels=claude-limit&state=open&per_page=100" --jq '.[].number') || {
  echo "::warning::could not list claude-limit issues"; parked=""; }
r=0
for number in $parked; do
  st=$(limit_state "$number")
  reset=$(jq -r '.reset // 0' <<<"${st:-null}" 2>/dev/null) || reset=0
  job=$(jq -r '.job // ""' <<<"${st:-null}" 2>/dev/null) || job=""
  [[ $reset =~ ^[0-9]+$ ]] || reset=0
  if [ -z "$st" ] || [ -z "$job" ]; then
    echo "sweep: #$number is labeled claude-limit but has no marker: label removed"
    remove_label "$number" claude-limit
    continue
  fi
  if [ "$now" -lt "$reset" ]; then
    echo "sweep: #$number ($job) waits for the usage limit until $(fmt_utc "$reset")"
    continue
  fi
  case "$job" in
    issue)
      act gh workflow run agent-issue.yml -R "$REPO" -f issue="$number" ;;
    fix)
      reason=$(jq -r '.reason // "manual"' <<<"$st")
      case "$reason" in judge|suggest|owner-review|manual) ;; *) reason=manual ;; esac
      head=$(jq -r '.head // ""' <<<"$st")
      [[ $head =~ ^[0-9a-f]{40}$ ]] || head=""
      act gh workflow run agent-pr-fix.yml -R "$REPO" -f pr="$number" -f reason="$reason" ${head:+-f sha="$head"} ;;
    *)
      echo "sweep: #$number has an unknown job '$job': label removed"
      remove_label "$number" claude-limit
      continue ;;
  esac
  remove_label "$number" claude-limit
  echo "sweep: #$number ($job): started again after the usage limit"
  r=$((r + 1))
done
echo "sweep: $r run(s) restarted after the usage limit"
