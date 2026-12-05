#!/usr/bin/env bash
# Shared helpers for the CI and agent-loop scripts. Source it, don't run it:
#
#   source "$(dirname "$0")/lib.sh"            # from a script in .github/scripts/
#   source "$MAIN_SCRIPTS/lib.sh"              # from a workflow step
#
# Needs REPO (owner/name) and GH_TOKEN. Functions print to stdout; empty output means "none".
# shellcheck shell=bash

# Mutating commands go through act. PRINT_ONLY=true prints them to stderr instead (local testing).
act() {
  if [ "${PRINT_ONLY:-false}" = true ]; then echo "  would run: $*" >&2; else "$@"; fi
}

# The latest CI (ci.yml) pull_request run for a commit, as the API's run object (id, run_attempt,
# status, conclusion, html_url, ...). Empty if there is none.
ci_run_for_sha() {
  gh api "repos/$REPO/actions/workflows/ci.yml/runs?head_sha=$1&event=pull_request&per_page=1" \
    --jq '.workflow_runs[0] // empty'
}

# Name of the newest review-<attempt> artifact of a CI run (the review job's review.json).
# Empty if the review never uploaded one.
latest_review_artifact() {
  gh api "repos/$REPO/actions/runs/$1/artifacts?per_page=100" \
    --jq '[.artifacts[] | select(.name | test("^review-[0-9]+$")) | {name, n: (.name | ltrimstr("review-") | tonumber)}] | max_by(.n) | .name // empty'
}

# The first comment on an issue/PR by github-actions[bot] whose body starts with a marker, as
# {id, body}. The author is checked: on a public repo anyone can post the marker. Empty if none.
marker_comment() {
  local number=$1 marker=$2
  gh api --paginate "repos/$REPO/issues/$number/comments" \
    --jq ".[] | select(.user.login == \"github-actions[bot]\" and (.body | startswith(\"$marker\"))) | {id, body}" \
    | jq -cs '.[0] // empty'
}
