#!/usr/bin/env bash
# Collects the state the weekly review needs (weekly-review.yml, first job, read-only token). No model
# here, and no gh call that changes anything.
#
#   weekly-review-collect.sh <out-dir>
#
# Env: REPO, GH_TOKEN, MAX_BUNDLES (non-negative integer: how many bundle issues may be open at once).
# Writes to <out-dir>: issues.json (weekly-review issues, open and closed, in wr_known's input shape),
# known.json (wr_known, minus items closed more than 90 days ago), slots, last_sha (from the newest
# weekly-review-summary issue by github-actions[bot]; empty if none), changes.txt (git log since
# last_sha; empty if there is no last_sha or git doesn't know it). Prints slots=N.
# shellcheck disable=SC2016 # jq programs in single quotes
set -euo pipefail

out=${1:?usage: weekly-review-collect.sh <out-dir>}
: "${REPO:?}" "${MAX_BUNDLES:?}"
case $MAX_BUNDLES in
  '' | *[!0-9]*) echo "MAX_BUNDLES must be a non-negative integer, got '$MAX_BUNDLES'" >&2; exit 1 ;;
esac
mkdir -p "$out"

# shellcheck source=weekly-review-lib.sh
source "$(dirname "$0")/weekly-review-lib.sh"

now=$(date -u +%Y-%m-%dT%H:%M:%SZ)

gh issue list -R "$REPO" --label weekly-review --state all -L 300 \
  --json number,state,stateReason,closedAt,author,labels,body > "$out/gh-issues.json"
[ "$(jq length "$out/gh-issues.json")" -ge 300 ] && echo "warning: 300 weekly-review issues fetched, older ones may be missing" >&2
wr_normalize_gh_issues "$out/gh-issues.json" > "$out/issues.json"
rm -f "$out/gh-issues.json"

wr_known "$out/issues.json" \
  | jq -c --arg now "$now" '
      ($now | fromdateiso8601) as $n
      | [.[] | select(.open or .closed_at == null or ($n - (.closed_at | fromdateiso8601)) <= 90 * 86400)]' \
  > "$out/known.json"

wr_review_slots "$MAX_BUNDLES" "$out/known.json" > "$out/slots"

# Newest summary issue (open or closed) written by the workflow; anyone can label an issue.
gh issue list -R "$REPO" --label weekly-review-summary --state all -L 30 --json number,author,body,createdAt \
  > "$out/gh-summary.json"
wr_last_summary_sha "$out/gh-summary.json" > "$out/last_sha"
rm -f "$out/gh-summary.json"

: > "$out/changes.txt"
sha=$(cat "$out/last_sha")
if [ -n "$sha" ] && git cat-file -e "$sha^{commit}" 2>/dev/null; then
  git log --stat "$sha..HEAD" -- . ':!.github' ':!design' > "$out/changes.txt"
fi

echo "slots=$(cat "$out/slots")"
