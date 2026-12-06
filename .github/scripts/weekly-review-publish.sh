#!/usr/bin/env bash
# Publishes the weekly project review (weekly-review.yml, publish job): one issue per bundle (labels
# weekly-review + queued, picked up later by the drip), one per held-back item (weekly-review +
# needs-human), and one summary issue that supersedes the previous one. Model text only ever goes
# through jq into --body, never into a command line. A week that files nothing posts nothing.
#
#   weekly-review-publish.sh <dir> <triage.json>
#
# <dir> holds known.json and slots (from weekly-review-collect.sh).
# Env: REPO, OWNER, GH_TOKEN, RUN_LINK, HEAD_SHA, PRINT_ONLY ("true": print, change nothing).
# The workflow may add a top-level missing_angles array to the triage file.
set -euo pipefail

dir=${1:?usage: weekly-review-publish.sh <dir> <triage.json>}
triage=${2:?}
: "${REPO:?}" "${OWNER:?}"
RUN_LINK=${RUN_LINK:-}
HEAD_SHA=${HEAD_SHA:-}
PRINT_ONLY=${PRINT_ONLY:-false}

# shellcheck source=weekly-review-lib.sh
source "$(dirname "$0")/weekly-review-lib.sh"

# In print-only mode, prints the command and a fake issue URL (gh issue create prints the URL).
act() { if [ "$PRINT_ONLY" = true ]; then echo "  would run: ${*//$'\n'/ }" >&2; echo "https://github.com/$REPO/issues/0"; else "$@"; fi; }

tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
today=$(date -u +%Y-%m-%d)
now=$(date -u +%Y-%m-%dT%H:%M:%SZ)

# Creates the summary issue from <body-file>, then closes the older open summaries by the actions bot.
post_summary() {
  local body new num old
  body=$(cat "$1")
  new=$(act gh issue create -R "$REPO" --title "Weekly review: $today" --label weekly-review-summary --assignee "$OWNER" --body "$body")
  echo "summary: $new"
  num=${new##*/}
  gh issue list -R "$REPO" --label weekly-review-summary --state open --json number,author --limit 50 > "$tmp/old.json"
  for old in $(jq -r --argjson new "$num" "$WR_AUTHOR_DEF"' .[] | select(login == "github-actions[bot]" and .number != $new) | .number' "$tmp/old.json"); do
    act gh issue close "$old" -R "$REPO" --reason completed --comment "Superseded by #$num." >/dev/null
  done
}

marker=""
[ -n "$HEAD_SHA" ] && marker="<!-- weekly-review-summary sha: $HEAD_SHA -->"$'\n'

if ! jq -e '(.summary_markdown | type) == "string" and (.bundles | type) == "array" and (.held_back | type) == "array"' "$triage" >/dev/null 2>&1; then
  printf '%sThe triage produced no result; nothing was filed.%s\n' "$marker" "${RUN_LINK:+ [Run]($RUN_LINK)}" > "$tmp/summary.md"
  post_summary "$tmp/summary.md"
  exit 0
fi

slots=$(tr -d '[:space:]' < "$dir/slots")
wr_filter_triage <(jq -c '.next_candidates //= [] | .missing_angles //= []' "$triage") "$dir/known.json" "$slots" "$now" > "$tmp/filtered.json"

if [ "$(jq '(.bundles | length) + (.held_back | length)' "$tmp/filtered.json")" -eq 0 ]; then
  echo "nothing to file: no new bundles or held-back items"
  exit 0
fi

echo '[]' > "$tmp/filed.json"
file_issue() {   # <kind> <item-json> <body> <label...>
  local kind=$1 item=$2 body=$3 title url
  shift 3
  title=$(jq -r .title <<<"$item")
  url=$(act gh issue create -R "$REPO" --title "[review] $title" --body "$body" "$@")
  jq --arg n "${url##*/}" --arg t "$title" --arg k "$kind" '. + [{number: ($n | tonumber), title: $t, kind: $k}]' "$tmp/filed.json" > "$tmp/filed.next"
  mv "$tmp/filed.next" "$tmp/filed.json"
}

while IFS= read -r b; do
  file_issue bundle "$b" "$(wr_bundle_body "$b" "$RUN_LINK")" --label weekly-review --label queued
done < <(jq -c '.bundles[]' "$tmp/filtered.json")
while IFS= read -r h; do
  file_issue held "$h" "$(wr_held_body "$h" "$RUN_LINK")" --label weekly-review --label needs-human --assignee "$OWNER"
done < <(jq -c '.held_back[]' "$tmp/filtered.json")

wr_summary_body "$tmp/filtered.json" "$tmp/filed.json" "$HEAD_SHA" "$RUN_LINK" > "$tmp/summary.md"
post_summary "$tmp/summary.md"
