#!/usr/bin/env bash
# Collects the state the weekly review needs (weekly-review.yml, first job, read-only token). No model
# here, and no gh call that changes anything.
#
#   weekly-review-collect.sh <out-dir>
#
# Env: REPO, GH_TOKEN.
# Writes to <out-dir>: issues.json (weekly-review issues, open and closed, in wr_known's input shape),
# known.json (wr_known, minus items closed more than 90 days ago), last_sha (from the newest
# weekly-review-summary issue by github-actions[bot]; empty if none), changes.txt (git log since
# last_sha, subjects only; empty if there is no last_sha or git doesn't know it), suggestions.json
# (consider items from the "Claude review" comments of PRs merged since last_sha's commit, or the
# last 7 days; up to HEAD's commit time; [] if none), without those about owner-only paths, which go to
# owner-suggestions.json. Prints suggestions=N.
# shellcheck disable=SC2016 # jq programs in single quotes
set -euo pipefail

out=${1:?usage: weekly-review-collect.sh <out-dir>}
: "${REPO:?}"
mkdir -p "$out"

# shellcheck source=weekly-review-lib.sh
source "$(dirname "$0")/weekly-review-lib.sh"

now=$(date -u +%Y-%m-%dT%H:%M:%SZ)

gh issue list -R "$REPO" --label weekly-review --state all -L 300 \
  --json number,state,stateReason,closedAt,author,labels,body,title > "$out/gh-issues.json"
[ "$(jq length "$out/gh-issues.json")" -ge 300 ] && echo "warning: 300 weekly-review issues fetched, older ones may be missing" >&2
wr_normalize_gh_issues "$out/gh-issues.json" > "$out/issues.json"
rm -f "$out/gh-issues.json"

wr_known "$out/issues.json" > "$out/known-all.json"
wr_known_recent "$out/known-all.json" "$now" > "$out/known.json"
rm -f "$out/known-all.json"

# Newest summary issue (open or closed) written by the workflow; anyone can label an issue.
gh issue list -R "$REPO" --label weekly-review-summary --state all -L 30 --json number,author,body,createdAt \
  > "$out/gh-summary.json"
wr_last_summary_sha "$out/gh-summary.json" > "$out/last_sha"
rm -f "$out/gh-summary.json"

: > "$out/changes.txt"
sha=$(cat "$out/last_sha")
if [ -n "$sha" ] && git cat-file -e "$sha^{commit}" 2>/dev/null; then
  git log --stat --format='%h %s' "$sha..HEAD" -- . ':!.github' ':!design' > "$out/changes.txt"
fi

# Consider items from PRs merged since the last review.
commit_time=
if [ -n "$sha" ] && git cat-file -e "$sha^{commit}" 2>/dev/null; then
  commit_time=$(git show -s --format=%ct "$sha" | jq -Rr 'tonumber | todate')
fi
# Upper bound: this run records HEAD (github.sha) as the next last_sha, but the PR search below runs
# later; a PR merged in between must wait for next week, not appear in both windows.
head_time=$(git show -s --format=%ct HEAD | jq -Rr 'tonumber | todate')
since=$(wr_suggestions_since "$commit_time" "$now")
gh pr list -R "$REPO" --state merged --search "merged:>=$since" -L 100 --json number,mergedAt \
  > "$out/gh-prs.json"
[ "$(jq length "$out/gh-prs.json")" -ge 100 ] && echo "warning: 100 merged PRs fetched, older ones may be missing" >&2
# Strictly after: the last review's commit is usually a PR's merge commit, so that PR (already
# covered last week) has mergedAt == since and must not be suggested again. Up to and including
# HEAD's time: windows (since, head] of consecutive reviews don't overlap.
jq --arg s "$since" --arg h "$head_time" '[.[] | select(.mergedAt > $s and .mergedAt <= $h)]' "$out/gh-prs.json" > "$out/gh-prs-new.json"
mv "$out/gh-prs-new.json" "$out/gh-prs.json"
: > "$out/pr-comments.ndjson"
while read -r pr merged_at; do
  gh api "repos/$REPO/issues/$pr/comments" --paginate \
    --jq '.[] | {author: {login: .user.login, is_bot: (.user.type == "Bot")}, body: .body}' \
    | jq -sc --argjson pr "$pr" --arg merged_at "$merged_at" \
      '{pr: $pr, merged_at: $merged_at, comments: .}' >> "$out/pr-comments.ndjson"
done < <(jq -r '.[] | "\(.number) \(.mergedAt)"' "$out/gh-prs.json")
jq -s '.' "$out/pr-comments.ndjson" > "$out/pr-comments.json"
wr_consider_items "$out/pr-comments.json" 40 > "$out/suggestions-all.json"
# Suggestions about owner-only paths (.github/, .claude/, design/, CLAUDE.md) can't be fixed by the agent:
# they skip the angles and go verbatim into the summary's owner section (owner-suggestions.json).
wr_split_owner_suggestions "$out/suggestions-all.json" > "$out/split.json"
jq -c .rest "$out/split.json" > "$out/suggestions.json"
jq -c .owner "$out/split.json" > "$out/owner-suggestions.json"
rm -f "$out/suggestions-all.json" "$out/split.json"
rm -f "$out/gh-prs.json" "$out/pr-comments.ndjson" "$out/pr-comments.json"

echo "suggestions=$(jq length "$out/suggestions.json")"
