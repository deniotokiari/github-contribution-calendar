#!/usr/bin/env bash
# The judge's scheduled sweep (agent-judge.yml, `schedule`): decides again on open PRs whose last
# decision was a wait that no event ends: the waits below. Merge cap: older merges leave the
# 24 h window. Mergeability unknown: GitHub computes it later. Main red, or main CI/behind/Lint
# automation unreadable: they change without an event on this PR. Any other state starts again from
# CI, a push or the owner.
#
#   agent-judge-sweep.sh
#
# Env: as agent-judge.sh (REPO, OWNER, GH_TOKEN, MERGE_TOKEN, MODE, MERGE_CAP, RUN_LINK,
# JUDGE_PRINT_ONLY). JUDGE (tests only): the command run per PR instead of agent-judge.sh.
set -euo pipefail

: "${REPO:?}" "${OWNER:?}"
SCRIPTS=$(cd "$(dirname "$0")" && pwd)
JUDGE=${JUDGE:-"$SCRIPTS/agent-judge.sh"}
# shellcheck source=lib.sh
source "$SCRIPTS/lib.sh"   # marker_comment
MARKER='<!-- claude-judge -->'

# Open, same-repo, non-draft PRs. The judge checks the rest again (author, labels, CI).
prs=$(gh pr list -R "$REPO" --state open --limit 100 --json number,isDraft,isCrossRepository \
  --jq '.[] | select((.isDraft | not) and (.isCrossRepository | not)) | .number')

n=0
for pr in $prs; do
  action=$(marker_comment "$pr" "$MARKER" | jq -r '.body // ""' \
    | sed -n 's/^<!-- judge-state \(.*\) -->$/\1/p' | head -n1 | jq -r '.action // ""' 2>/dev/null || true)
  case "$action" in
    "waiting: merge cap"|"waiting: mergeability unknown"|"waiting: main is red"|"waiting: can't read main CI"|"waiting: can't read behind"|"waiting: Lint automation")
      echo "sweep: PR #$pr ($action): deciding again"
      n=$((n + 1))
      "$JUDGE" "$pr" || echo "::warning::judge failed on PR #$pr"
      ;;
  esac
done
echo "sweep: $n PR(s) decided again"
