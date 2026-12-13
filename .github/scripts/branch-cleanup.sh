#!/usr/bin/env bash
# Deletes old branches on the remote (branch-cleanup.yml). Never touches the default branch, `main`,
# `archive/*`, a branch that is the head of an open PR, or one that is the base of an open PR (the
# PR would be closed with it). Deletes the rest when either:
#   - merged: a merged PR has the branch's current head commit (nothing was pushed after);
#   - closed: a PR closed without merging has the current head commit and was closed more than
#             STALE_DAYS ago (a grace period, so abandoned work can be picked up again);
#   - stale:  no PR has the current head commit, and that commit is older than STALE_DAYS.
# Accepted edge case: the stale rule reads the head commit's date, not when the branch was pushed, so
# a branch cut from an old commit and pushed with no PR counts as stale on the next run.
#
#   branch-cleanup.sh
#
# Env: REPO (owner/name), GH_TOKEN, STALE_DAYS [14], DRY_RUN ("true": list, delete nothing),
# NOW (epoch seconds, for tests) [now], BRANCHES_JSON (file with the GraphQL pages, for tests: skips
# the API read).
set -euo pipefail

: "${REPO:?}"
STALE_DAYS=${STALE_DAYS:-14}
DRY_RUN=${DRY_RUN:-false}
NOW=${NOW:-$(date +%s)}
[[ "$STALE_DAYS" =~ ^[0-9]+$ ]] || { echo "::error::STALE_DAYS must be a number: $STALE_DAYS" >&2; exit 1; }

# shellcheck disable=SC2016 # GraphQL variables, not shell
QUERY='query($owner: String!, $name: String!, $endCursor: String) {
  repository(owner: $owner, name: $name) {
    defaultBranchRef { name }
    refs(refPrefix: "refs/heads/", first: 100, after: $endCursor) {
      pageInfo { hasNextPage endCursor }
      nodes {
        name
        target { ... on Commit { oid committedDate } }
        associatedPullRequests(first: 20) { nodes { number state headRefOid closedAt baseRefName } }
      }
    }
  }
}'

if [ -n "${BRANCHES_JSON:-}" ]; then
  pages=$(cat "$BRANCHES_JSON")
else
  pages=$(gh api graphql --paginate -f query="$QUERY" -F owner="${REPO%%/*}" -F name="${REPO#*/}")
fi

# One line per branch: <action>\t<name>\t<reason>, action is keep or delete.
plan=$(jq -rs --argjson now "$NOW" --argjson days "$STALE_DAYS" '
  (.[0].data.repository.defaultBranchRef.name) as $default
  | [.[].data.repository.refs.nodes[]] as $refs
  | ([$refs[].associatedPullRequests.nodes // [] | .[] | select(.state == "OPEN") | .baseRefName]) as $bases
  | $refs | sort_by(.name)[]
  | .name as $n
  | (.target.oid // "") as $oid
  | (.associatedPullRequests.nodes // []) as $prs
  | ((.target.committedDate // null) | if . then fromdateiso8601 else null end) as $at
  | ($prs | map(select(.state == "OPEN")) | first) as $open
  | ($prs | map(select(.headRefOid == $oid)) | map(select(.state == "MERGED")) | first) as $merged
  | ($prs | map(select(.headRefOid == $oid and .state == "CLOSED")) | first) as $closed
  | (($closed.closedAt // null) | if . then ($now - fromdateiso8601) / 86400 | floor else null end) as $closed_days
  | if $n == $default or $n == "main" then ["keep", $n, "default branch"]
    elif $n | startswith("archive/") then ["keep", $n, "archived"]
    elif $open then ["keep", $n, "open PR #\($open.number)"]
    elif $bases | index($n) then ["keep", $n, "base of an open PR"]
    elif $merged then ["delete", $n, "PR #\($merged.number) merged"]
    elif $closed and ($closed_days == null or $closed_days >= $days) then ["delete", $n, "PR #\($closed.number) closed \($closed_days // "?") days ago"]
    elif $closed then ["keep", $n, "PR #\($closed.number) closed \($closed_days) days ago, kept for \($days)"]
    elif $at == null then ["keep", $n, "head is not a commit"]
    elif $at < $now - $days * 86400 then ["delete", $n, "stale: last commit \(($now - $at) / 86400 | floor) days ago"]
    else ["keep", $n, "active: last commit \(($now - $at) / 86400 | floor) days ago"]
    end
  | @tsv' <<<"$pages")

deleted=0 failed=0
while IFS=$'\t' read -r action name reason; do
  [ -n "$name" ] || continue
  if [ "$action" != delete ]; then
    echo "keep    $name ($reason)"
  elif [ "$DRY_RUN" = true ]; then
    echo "would delete $name ($reason)"
    deleted=$((deleted + 1))
  elif gh api -X DELETE "repos/$REPO/git/refs/heads/$name" >/dev/null; then
    echo "deleted $name ($reason)"
    deleted=$((deleted + 1))
  else
    echo "::warning::could not delete $name ($reason)"
    failed=$((failed + 1))
  fi
done <<<"$plan"

verb=$([ "$DRY_RUN" = true ] && echo "would delete" || echo "deleted")
echo "$verb $deleted branch(es), $failed failed"
if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then
  {
    echo "### Branch cleanup$([ "$DRY_RUN" = true ] && echo " (dry run)")"
    echo
    echo "$verb $deleted branch(es), $failed failed, stale after $STALE_DAYS days."
    echo
    echo '```'
    echo "$plan" | awk -F'\t' 'NF { printf "%-7s %s (%s)\n", $1, $2, $3 }'
    echo '```'
  } >>"$GITHUB_STEP_SUMMARY"
fi
[ "$failed" -eq 0 ]
