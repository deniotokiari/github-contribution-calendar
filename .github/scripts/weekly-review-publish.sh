#!/usr/bin/env bash
# Publishes the weekly project review (weekly-review.yml, publish job): one issue per bundle (labels
# weekly-review + queued, picked up later by the drip), one per held-back item (weekly-review +
# needs-human), and one summary issue that supersedes the previous one. Model text only ever goes
# through jq into --body, never into a command line. A bundle issue carries a hidden
# `<!-- files: a,b -->` marker (the drip skips a bundle that shares a file with one in progress). The
# summary is posted whenever there is anything to report (filed, already known, or for the owner), with
# counts computed here from what was filed. Bundles whose files are all owner-only paths (.github/,
# .claude/, design/, CLAUDE.md), and collect's owner-suggestions.json, go to the summary's "For the
# owner" section instead of being filed: only this script sees bundles with their files, and the
# agent can't push those paths. A week with nothing at all posts nothing.
#
#   weekly-review-publish.sh <dir> <triage.json>
#
# <dir> holds known.json and, optionally, owner-suggestions.json (from weekly-review-collect.sh). The known issues are fetched again (an earlier attempt of this run may have filed some), falling back to
# <dir>/known.json when that fails. So re-running a failed publish files nothing twice.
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

# In print-only mode, prints the command and a fake issue URL (gh issue create prints the URL). This
# intentionally differs from lib.sh's act (no URL), so never source lib.sh after this definition.
act() { if [ "$PRINT_ONLY" = true ]; then echo "  would run: ${*//$'\n'/ }" >&2; echo "https://github.com/$REPO/issues/0"; else "$@"; fi; }

tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
today=$(date -u +%Y-%m-%d)
now=$(date -u +%Y-%m-%dT%H:%M:%SZ)

# Creates the summary issue from <body-file>, then closes the older open summaries by the actions bot.
post_summary() {
  local body new num old
  body=$(wr_cap_body "$(cat "$1")")
  new=$(act gh issue create -R "$REPO" --title "Weekly review: $today" --label weekly-review-summary --assignee "$OWNER" --body "$body")
  echo "summary: $new"
  num=${new##*/}
  gh issue list -R "$REPO" --label weekly-review-summary --state open --json number,author --limit 50 > "$tmp/old.json"
  for old in $(jq -r --argjson new "$num" "$WR_AUTHOR_DEF"' .[] | select(login == "github-actions[bot]" and .number != $new) | .number' "$tmp/old.json"); do
    act gh issue close "$old" -R "$REPO" --reason completed --comment "Superseded by #$num." >/dev/null
  done
}

# Invalid triage: no sha marker, so the next run still looks at the commits this one saw nothing for.
if ! jq -e '(.summary_markdown | type) == "string" and (.bundles | type) == "array" and (.held_back | type) == "array"' "$triage" >/dev/null 2>&1 \
  || ! wr_sanitize_triage <(jq -c '.missing_angles //= []' "$triage") > "$tmp/clean.json" 2>/dev/null; then
  printf 'The triage produced no result; nothing was filed.%s\n' "${RUN_LINK:+ [Run]($RUN_LINK)}" > "$tmp/summary.md"
  missing=$(jq -r '[(.missing_angles // [])[] | strings | gsub("[^a-z0-9-]"; "") | select(. != "") | "- \(.)"] | join("\n")' "$triage" 2>/dev/null || true)
  [ -z "$missing" ] || printf '\n## Angles that produced nothing\n\n%s\n' "$missing" >> "$tmp/summary.md"
  post_summary "$tmp/summary.md"
  exit 0
fi

if gh issue list -R "$REPO" --label weekly-review --state all -L 300 \
     --json number,state,stateReason,closedAt,author,labels,body,title > "$tmp/gh-issues.json" 2>/dev/null \
  && wr_normalize_gh_issues "$tmp/gh-issues.json" > "$tmp/issues.json" 2>/dev/null \
  && wr_known "$tmp/issues.json" > "$tmp/known-all.json" 2>/dev/null \
  && wr_known_recent "$tmp/known-all.json" "$now" > "$tmp/known.json" 2>/dev/null; then
  known="$tmp/known.json"
else
  echo "::warning::could not re-fetch weekly-review issues; deduping against the run's known.json" >&2
  known="$dir/known.json"
fi
wr_filter_triage "$tmp/clean.json" "$known" "$now" > "$tmp/filtered.json"

# Owner-only work is not filed: bundles whose files are all owner paths, plus collect's owner suggestions.
# Text is shown as written; only "@word" (no mentions) and "<!--" (no hidden text) are defused.
if [ -f "$dir/owner-suggestions.json" ] && jq -e 'type == "array"' "$dir/owner-suggestions.json" >/dev/null 2>&1; then
  owner_sugg="$dir/owner-suggestions.json"
else
  echo '[]' > "$tmp/owner-sugg.json"; owner_sugg="$tmp/owner-sugg.json"
fi
jq -c --slurpfile os "$owner_sugg" "$WR_FILES_DEF $WR_OWNER_DEF"'
  def owned: wr_files as $f | ($f | length) > 0 and ($f | all(wr_owner_path));
  .owner = ([.bundles[] | select(owned)
              | {where: "\(.title) (\(wr_files | map("`\(.)`") | join(", ")))",
                 text: ([.findings[] | "\(.problem) Fix: \(.suggested_fix)"] | join("\n"))}]
            + [$os[0][] | {where: "`\(.path)\(if .line != null then ":\(.line)" else "" end)` (PR #\(.pr))", text: (.text | tostring)}]
            | walk(if type == "string" then gsub("@(?<w>[A-Za-z0-9_-])"; "@\u200b\(.w)") | gsub("<!--"; "&lt;!--") else . end))
  | .bundles |= [.[] | select(owned | not)]' "$tmp/filtered.json" > "$tmp/filtered1.json"
mv "$tmp/filtered1.json" "$tmp/filtered.json"

if [ "$(jq '(.bundles | length) + (.held_back | length) + (.dropped | length) + (.owner | length) + (.missing_angles // [] | length)' "$tmp/filtered.json")" -eq 0 ]; then
  echo "nothing to file or report: no new bundles, held-back items, known items or owner suggestions"
  exit 0
fi

echo '[]' > "$tmp/filed.json"
echo '[]' > "$tmp/failed.json"
failures=0
fail_item() {   # <kind> <item-json> <why>
  failures=$((failures + 1))
  echo "::warning::could not file $1 '$(jq -r '.title // .id // "?"' <<<"$2" 2>/dev/null | head -c 100)': $3" >&2
  jq --arg k "$1" --argjson i "$2" '. + [{title: ($i.title // $i.id // "?" | tostring), kind: $k}]' "$tmp/failed.json" > "$tmp/failed.next" 2>/dev/null \
    && mv "$tmp/failed.next" "$tmp/failed.json" || true
}
file_issue() {   # <kind> <item-json> <body-renderer> <label...>; never fails the script
  local kind=$1 item=$2 render=$3 body title url
  shift 3
  if ! body=$("$render" "$item" "$RUN_LINK") || ! title=$(jq -r '.title | strings' <<<"$item") || [ -z "$title" ]; then
    fail_item "$kind" "$item" "malformed item"; return 0
  fi
  body=$(wr_cap_body "$body")
  if url=$(act gh issue create -R "$REPO" --title "[review] $title" --body "$body" "$@"); then
    jq --arg n "${url##*/}" --arg t "$title" --arg k "$kind" '. + [{number: ($n | tonumber), title: $t, kind: $k}]' "$tmp/filed.json" > "$tmp/filed.next" \
      && mv "$tmp/filed.next" "$tmp/filed.json"
  else
    fail_item "$kind" "$item" "gh issue create failed"
  fi
}

while IFS= read -r b; do
  file_issue bundle "$b" wr_bundle_body --label weekly-review --label queued
done < <(jq -c '.bundles[]' "$tmp/filtered.json")
while IFS= read -r h; do
  file_issue held "$h" wr_held_body --label weekly-review --label needs-human --assignee "$OWNER"
done < <(jq -c '.held_back[]' "$tmp/filtered.json")

jq -c --slurpfile f "$tmp/failed.json" '.failed = $f[0]' "$tmp/filtered.json" > "$tmp/filtered2.json"
wr_summary_body "$tmp/filtered2.json" "$tmp/filed.json" "$HEAD_SHA" "$RUN_LINK" > "$tmp/summary.md"
post_summary "$tmp/summary.md"
[ "$failures" -eq 0 ] || { echo "::error::$failures item(s) could not be filed" >&2; exit 1; }
