#!/usr/bin/env bash
# Posts or updates the one Claude review summary comment on a PR (ci.yml, review job), found by
# MARKER and edited in place.
#
#   review-summary.sh
#
# Env: REPO, GH_TOKEN, PR, MARKER, HEAD_SHA, RUN_URL, OPEN_FINDINGS (may be empty), STRUCTURED (the
# review's structured output; empty or malformed means "no result"), PRINT_ONLY ("true": print the
# comment, post nothing).
set -euo pipefail

: "${REPO:?}" "${PR:?}" "${MARKER:?}" "${HEAD_SHA:?}" "${RUN_URL:?}"
SCRIPTS=$(cd "$(dirname "$0")" && pwd)
# shellcheck source=lib.sh
source "$SCRIPTS/lib.sh"

# Parsed here, not with fromJSON() in the workflow: malformed output must not fail the step and
# leave the PR without a summary.
review=$(jq -r '.review_markdown // empty' <<<"${STRUCTURED:-}" 2>/dev/null || true)
[ -n "$review" ] || review="Claude review did not produce a result. See [the run]($RUN_URL)."

body=$(printf '%s\n# Claude review\n\n%s\n\n**Open blocking findings: %s**\n\n---\n<sub>Reviewed %s · [run](%s)</sub>\n' \
  "$MARKER" "$review" "${OPEN_FINDINGS:-?}" "${HEAD_SHA:0:7}" "$RUN_URL")
[ "${PRINT_ONLY:-false}" = true ] && printf '%s\n' "$body" >&2

id=$(marker_comment "$PR" "$MARKER" | jq -r '.id // empty')
if [ -n "$id" ]; then
  act gh api -X PATCH "repos/$REPO/issues/comments/$id" -f body="$body" >/dev/null
  echo "Updated comment $id"
else
  act gh pr comment "$PR" -R "$REPO" --body "$body"
fi
