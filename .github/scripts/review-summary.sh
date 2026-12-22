#!/usr/bin/env bash
# Posts or updates the one Claude review summary comment on a PR (ci.yml, review job), found by
# MARKER and edited in place.
#
#   review-summary.sh
#
# Env: REPO, GH_TOKEN, PR, MARKER, HEAD_SHA, RUN_URL, OPEN_FINDINGS (may be empty), STRUCTURED (the
# review's structured output; empty or malformed means "no result"), USAGE_LIMIT (the transcript
# action's usage-limit output, may be empty), REVIEW_DIR (holds review.json, as
# written by review-record.sh and uploaded as the review-<attempt> artifact), PRINT_ONLY ("true":
# print the comment, post nothing).
#
# The comment carries a hidden "review-digest <head> <sha256 of review.json>" line. agent-judge.sh
# trusts the review artifact only when its hash matches: the build and test jobs run PR code and could
# upload an artifact with the same name, but they can't write this comment.
set -euo pipefail

: "${REPO:?}" "${PR:?}" "${MARKER:?}" "${HEAD_SHA:?}" "${RUN_URL:?}"
SCRIPTS=$(cd "$(dirname "$0")" && pwd)
# shellcheck source=lib.sh
source "$SCRIPTS/lib.sh"

# Parsed here, not with fromJSON() in the workflow: malformed output must not fail the step and
# leave the PR without a summary.
review=$(jq -r '.review_markdown // empty' <<<"${STRUCTURED:-}" 2>/dev/null || true)
if [ -z "$review" ]; then
  limit=$(usage_limit_json "${USAGE_LIMIT:-}")
  if [ -n "$limit" ]; then
    review="Claude review did not run: **Claude usage limit reached** ($(jq -r .message <<<"$limit")). Nothing is wrong with this PR. The agent judge re-runs the review after $(fmt_utc "$(jq -r .reset <<<"$limit")"), or re-run the review job of [the run]($RUN_URL) yourself then."
  else
    review="Claude review did not produce a result. See [the run]($RUN_URL)."
  fi
fi

digest=""
if [ -f "${REVIEW_DIR:-}/review.json" ]; then
  # $'\n' after the substitution, which drops trailing newlines: the digest must be a line of its own.
  digest="<!-- review-digest $HEAD_SHA $(sha256_of "$REVIEW_DIR/review.json") -->"$'\n'
fi

body=$(printf '%s\n%s# Claude review\n\n%s\n\n**Open blocking findings: %s**\n\n---\n<sub>Reviewed %s · [run](%s)</sub>\n' \
  "$MARKER" "$digest" "$review" "${OPEN_FINDINGS:-?}" "${HEAD_SHA:0:7}" "$RUN_URL")
[ "${PRINT_ONLY:-false}" = true ] && printf '%s\n' "$body" >&2

id=$(marker_comment "$PR" "$MARKER" | jq -r '.id // empty')
if [ -n "$id" ]; then
  act gh api -X PATCH "repos/$REPO/issues/comments/$id" -f body="$body" >/dev/null
  echo "Updated comment $id"
else
  act gh pr comment "$PR" -R "$REPO" --body "$body"
fi
