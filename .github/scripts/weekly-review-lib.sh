#!/usr/bin/env bash
# Decision functions for the weekly-review drip. Source it, don't run it:
#
#   source "$(dirname "$0")/weekly-review-lib.sh"
#
# Pure: arguments and files in, stdout out. No gh, no network. Empty output means "none".
# shellcheck shell=bash

# Free agent slots: max(0, cap - open agent PRs - active issue runs).
wr_free_agent_slots() {
  local free=$(($1 - $2 - $3))
  [ "$free" -lt 0 ] && free=0
  echo "$free"
}

# Up to <free> issue numbers to hand to the agent loop, oldest first, one per line. <issues.json> is
# an array of open issues {number, created_at, labels: [{name}], body}. An issue needs weekly-review and
# queued, and neither needs-human nor hold. A candidate is skipped when one of its files (the hidden
# `<!-- files: a,b -->` marker in its body) equals a file of an `in-progress` issue or of a candidate
# picked before it: two bundles on the same file would conflict. An issue without a marker never blocks.
wr_drip_pick() {
  jq -r --argjson free "$1" '
    def files: ((.body // "") | capture("(?m)^<!-- files: (?<f>[^ >]+) -->\r?$")? | .f | split(",")) // [];
    [.[] | select([.labels[].name] | index("in-progress")) | files[]] as $busy
    | [.[] | select(([.labels[].name] as $l
        | ($l | index("weekly-review")) and ($l | index("queued"))
          and ($l | index("needs-human") | not) and ($l | index("hold") | not)))]
    | sort_by(.created_at, .number)
    | reduce .[] as $i ({blocked: $busy, picked: []};
        . as $st | ($i | files) as $f
        | if ($st.picked | length) < $free and ($f | all(. as $x | $st.blocked | index($x) | not))
          then .picked += [$i.number] | .blocked += $f else . end)
    | .picked[]' "$2"
}

# Issue number of a closed-unmerged agent PR: prints N when <head_ref> is claude/issue-N (optionally
# followed by -suffix) and <merged> is false.
wr_rejected_issue() {
  [ "$2" = false ] || return 0
  if [[ $1 =~ ^claude/issue-([0-9]+)(-|$) ]]; then echo "${BASH_REMATCH[1]}"; fi
}

# Known weekly-review issues, from <issues.json> (open and closed issues {number, state, state_reason,
# closed_at, author, labels: [{name}], body, title}). Only issues authored by github-actions[bot] with a
# weekly-review-id marker count. Prints [{number, id, title, kind, finding_ids, open, rejected,
# closed_at, needs_human}]. rejected = closed as not_planned, or a held item closed while still
# labeled needs-human (the owner never queued it). A bundle closed with needs-human was done, not
# rejected: hand-offs used to copy the label onto the bundle from its PR.
wr_known() {
  jq -c '
    [.[] | select(.author == "github-actions[bot]")
      | (.body // "") as $b
      | ((.labels // []) | map(.name) | index("needs-human") != null) as $nh
      | ($b | capture("<!-- weekly-review-id: (?<id>[a-z0-9-]+) -->")? // null) as $idm
      | select($idm != null)
      | ($b | capture("<!-- weekly-review-kind: (?<k>bundle|held) -->")? // null) as $km
      | (.state == "closed") as $closed
      | {number, id: $idm.id, title, kind: ($km.k // "bundle"),
         finding_ids: [$b | scan("<!-- weekly-review-finding: ([a-z0-9-]+) -->") | .[0]],
         open: (.state == "open"),
         rejected: ($closed and (.state_reason == "not_planned" or ($nh and ($km.k // "bundle") == "held"))),
         closed_at, needs_human: $nh}]' "$1"
}

# Known items still worth deduping against: <known.json (wr_known output)> <now_iso>. Drops items closed
# more than 90 days before now.
wr_known_recent() {
  jq -c --arg now "$2" '
    ($now | fromdateiso8601) as $n
    | [.[] | select(.open or .closed_at == null or ($n - (.closed_at | fromdateiso8601)) <= 90 * 86400)]' "$1"
}

# Filter a triage result: <triage.json> <known.json (wr_known output)> <now_iso>. Drops bundles and
# held_back items whose id or finding_ids match a known item that is open, or rejected within 90 days of
# now; then drops bundles and held_back items whose id or finding_ids overlap an earlier kept item of
# the same triage (bundles first, reason "duplicate in this triage"). There is no cap: every new item
# is filed, and the drip limits how many bundles the agent works on at once. Prints the triage JSON
# with bundles, held_back and dropped [{id, title, reason}]. Order is kept.
wr_filter_triage() {
  jq -c --slurpfile known "$2" --arg now "$3" '
    ($now | fromdateiso8601) as $n
    | [$known[0][]
        | select(.open or (.rejected and .closed_at != null and ($n - (.closed_at | fromdateiso8601)) <= 90 * 86400))
        | .id, .finding_ids[]] as $block
    | def ikeys: [.id] + (.finding_ids // []);
      def hit: ikeys | any(. as $i | $block | index($i) != null);
      def gone(r): {id, title, reason: r};
      (reduce ((.bundles | map(select(hit | not)) | map({k: "b", v: .}))
               + (.held_back | map(select(hit | not)) | map({k: "h", v: .})))[] as $x
         ({seen: [], b: [], h: [], dup: []};
          . as $st | ($x.v | ikeys) as $ks
          | if ($ks | any(. as $i | $st.seen | index($i) != null))
            then .dup += [$x.v | gone("duplicate in this triage")]
            else .seen += $ks | .[$x.k] += [$x.v] end)) as $u
    | .dropped = ([.bundles[], .held_back[] | select(hit) | gone("already known (open or recently rejected)")]
                  + $u.dup)
    | .bundles = $u.b | .held_back = $u.h' "$1"
}

# gh bot authors come as {is_bot: true, login: "app/<name>"}; the REST API and the markers use "<name>[bot]".
# shellcheck disable=SC2016 # jq program in single quotes
WR_AUTHOR_DEF='def login: if (.author.is_bot // false) and ((.author.login // "") | startswith("app/"))
                          then "\(.author.login[4:])[bot]" else (.author.login // "") end;'

# `gh issue list --json number,state,stateReason,closedAt,author,labels,body,title` output -> the input
# shape of wr_known: lowercase state and state_reason (null when empty), closed_at, author as a login
# string.
wr_normalize_gh_issues() {
  jq -c "$WR_AUTHOR_DEF"'
    [.[] | {number, state: (.state | ascii_downcase),
            state_reason: (if (.stateReason // "") == "" then null else (.stateReason | ascii_downcase) end),
            closed_at: .closedAt, author: login, labels, body, title}]' "$1"
}

# Commit sha from the newest weekly-review-summary issue written by github-actions[bot] (<gh.json> is
# `gh issue list --json number,author,body,createdAt` output). Prints nothing when there is none.
wr_last_summary_sha() {
  jq -r "$WR_AUTHOR_DEF"'
    [.[] | select(login == "github-actions[bot]")] | sort_by(.createdAt) | reverse
    | [.[] | (.body // "") | capture("<!-- weekly-review-summary sha: (?<sha>[0-9a-f]{7,40}) -->")? | .sha][0] // empty' "$1"
}

# Non-blocking review suggestions: <comments.json> <max> -> JSON array [{pr, merged_at, path, line, text}].
# The input is [{pr, merged_at, comments: [{author: {login, is_bot}, body}]}], one entry per merged PR.
# Only the last github-actions[bot] comment that carries the <!-- claude-pr-review --> marker counts:
# a human can't forge a suggestion by pasting the marker. From it, only lines of the form
# `**consider** `path[:line]` — text` (CR and a leading "- " or "* " ignored) are kept; mid-line
# mentions and other severities are not. line is a number or null. Newest merge first, then source
# order; cut to <max>, and a warning on stderr says how many were dropped.
# shellcheck disable=SC2016 # jq programs and Markdown backticks in single quotes
wr_consider_items() {
  local all n
  all=$(jq -c "$WR_AUTHOR_DEF"'
    def parse: split("\n") | map(rtrimstr("\r") | sub("^[-*] "; ""))
      | map(capture("^\\*\\*consider\\*\\* `(?<path>[^`]+?)(:(?<line>[0-9]+))?` — (?<text>.+)$")
            | {path, line: (if .line == null then null else (.line | tonumber) end), text});
    [.[] | . as $pr
      | ([.comments[] | select(login == "github-actions[bot]" and ((.body // "") | startswith("<!-- claude-pr-review -->")))] | last // empty)
      | (.body | parse[]) | {pr: $pr.pr, merged_at: $pr.merged_at} + .]
    | to_entries | sort_by([-(.value.merged_at | fromdate), .key]) | map(.value)' "$1")
  n=$(jq 'length' <<<"$all")
  [ "$n" -gt "$2" ] && echo "warning: $((n - $2)) consider items dropped (cap $2)" >&2
  jq -c --argjson max "$2" '.[:$max]' <<<"$all"
}

# ISO time to look for merged PRs from: <commit-time-or-empty> <now-iso>. The commit time when given,
# else now minus 7 days. jq does the date math so macOS and Linux agree.
wr_suggestions_since() {
  if [ -n "$1" ]; then echo "$1"; else jq -rn --arg now "$2" '($now | fromdate - 7 * 86400) | todate'; fi
}

# A bundle's files without line numbers, sorted and unique; only plain paths (no comma, space or angle
# bracket) so a path can't break out of the `<!-- files: a,b -->` marker.
# shellcheck disable=SC2016 # jq program in single quotes
WR_FILES_DEF='def wr_files: [.findings[]?.files[]? | tostring | sub(":[0-9]+(-[0-9]+)?$"; "")
                              | select(test("^[^,\\s<>]+$"))] | unique;'

# Owner paths: only the owner changes these (agent config, CLAUDE.md, design). jq def for a path.
# shellcheck disable=SC2016
WR_OWNER_DEF='def wr_owner_path: startswith(".github/") or startswith(".claude/") or startswith("design/") or . == "CLAUDE.md";'

# Splits review suggestions: <suggestions.json> -> {owner: [...], rest: [...]}. A suggestion whose path is
# under .github/, .claude/ or design/, or is CLAUDE.md, is for the owner.
wr_split_owner_suggestions() {
  jq -c "$WR_OWNER_DEF"'{owner: [.[] | select(.path | wr_owner_path)], rest: [.[] | select(.path | wr_owner_path | not)]}' "$1"
}

# Issue body of a bundle: <bundle-json> <run_link>. Hidden markers (id, kind, one per finding id), then
# angles, expected risk, why, findings (files as `path:line`), acceptance, out of scope and the footer.
# shellcheck disable=SC2016 # Markdown backticks and jq programs in single quotes
wr_bundle_body() {
  jq -r --arg run "$2" "$WR_FILES_DEF"'
    "<!-- weekly-review-id: \(.id) -->\n<!-- weekly-review-kind: bundle -->\n"
    + (wr_files | if length == 0 then "" else "<!-- files: \(join(",")) -->\n" end)
    + ([.finding_ids[] | "<!-- weekly-review-finding: \(.) -->\n"] | join(""))
    + "\n**Angles:** \(.angles | join(", "))\n**Expected risk:** \(.expected_risk)\n\n"
    + "## Why\n\n\(.why)\n\n## Findings\n\n"
    + ([.findings[] | "- \(.files | map("`\(.)`") | join(", "))\n  - Problem: \(.problem)\n  - Fix: \(.suggested_fix)\n"] | join("\n"))
    + "\n## Acceptance\n\n\(.acceptance)\n\n## Out of scope\n\n\(.out_of_scope)\n\n---\n"
    + "<sub>Filed by the weekly project review; the agent loop picks it up when a slot is free. Close as not planned to reject."
    + (if $run != "" then " [Run](\($run))." else "" end) + "</sub>\n"' <<<"$1"
}

# Issue body of a held-back item: <held-json> <run_link>. Hidden markers (id, kind, one per finding id)
# first, like a bundle.
# shellcheck disable=SC2016
wr_held_body() {
  jq -r --arg run "$2" '
    "<!-- weekly-review-id: \(.id) -->\n<!-- weekly-review-kind: held -->\n"
    + ([(.finding_ids // [])[] | "<!-- weekly-review-finding: \(.) -->\n"] | join("")) + "\n"
    + "## Why it is held back\n\n\(.reason)\n\n## Files\n\n"
    + ([.files[] | "- `\(.)`\n"] | join(""))
    + "\n## What you must decide\n\n\(.what_the_owner_must_decide)\n\n---\n"
    + "<sub>To hand it to the agent loop after deciding: remove `needs-human` and add `queued`. Close as not planned to reject."
    + (if $run != "" then " [Run](\($run))." else "" end) + "</sub>\n"' <<<"$1"
}

# Summary issue body: <filtered-triage.json> <filed.json: [{number, title, kind}]> <head_sha> <run_link>.
# The triage may carry dropped [{id, title, reason}], missing_angles [string], failed [{title, kind}]
# and owner [{where, text}] (suggestions for owner-only paths, printed as they are). The counts line is
# computed here from filed.json, dropped and owner, never taken from the model's summary_markdown. An
# empty head_sha leaves out the sha marker.
# shellcheck disable=SC2016
wr_summary_body() {
  jq -r --slurpfile filed "$2" --arg sha "$3" --arg run "$4" '
    def section($h; $items): if ($items | length) == 0 then "" else "\n## \($h)\n\n" + ($items | join("\n")) + "\n" end;
    def n($k): [$filed[0][] | select(.kind == $k)] | length;
    (if $sha != "" then "<!-- weekly-review-summary sha: \($sha) -->\n" else "" end)
    + "\(.summary_markdown)\n"
    + "\nFiled: \(n("bundle")) bundles, \(n("held")) held back. Already known: \([(.dropped // [])[] | select(.reason | startswith("already known"))] | length). For the owner: \((.owner // []) | length).\n"
    + section("Filed"; [$filed[0][] | "- #\(.number) \(.title) (\(.kind))"])
    + section("For the owner"; [(.owner // [])[] | "- \(.where)\n  \(.text | gsub("\n"; "\n  "))"])
    + section("Failed to file"; [(.failed // [])[] | "- \(.title) (\(.kind))"])
    + section("Dropped"; [(.dropped // [])[] | "- \(.title) (`\(.id)`): \(.reason)"])
    + section("Angles that produced nothing"; [(.missing_angles // [])[] | "- \(.)"])
    + "\n---\n<sub>Weekly project review" + (if $run != "" then " · [run](\($run))" else "" end) + "</sub>\n"' "$1"
}

# Make model-written triage output safe to put into markers and titles: <triage.json> -> triage JSON.
# Ids (bundle, held_back and every finding_ids entry) become [a-z0-9-] slugs, the only shape wr_known
# reads back; items whose id slugs to nothing are dropped, empty finding ids too. Titles lose newlines
# and are cut to 200 chars. An item without finding_ids gets []. Non-object items are dropped. In every
# string, "@word" gets a zero-width space after the @ (no mentions, no @claude trigger) and "<!--"
# becomes "&lt;!--" (no forged markers).
wr_sanitize_triage() {
  jq -c '
    def slug: tostring | ascii_downcase | gsub("[^a-z0-9-]+"; "-") | gsub("-+"; "-") | ltrimstr("-") | rtrimstr("-");
    def fids: [(.finding_ids // [])[] | slug | select(. != "")];
    def clean: (.id |= slug) | select(.id != "")
      | (if has("title") then .title |= (tostring | gsub("[\r\n]+"; " ") | gsub("^\\s+|\\s+$"; "") | .[:200]) else . end);
    .bundles |= [.[] | select(type == "object") | (.finding_ids = fids) | clean]
    | .held_back |= [.[] | select(type == "object") | (.finding_ids = fids) | clean]
    | walk(if type == "string" then gsub("@(?<w>[A-Za-z0-9_-])"; "@\u200b\(.w)") | gsub("<!--"; "&lt;!--") else . end)' "$1"
}

# Cap an issue body at 60000 chars (GitHub allows 65536); markers sit at the top so they survive.
wr_cap_body() {
  if [ "${#1}" -gt 60000 ]; then printf '%s\n\n_(truncated)_' "${1:0:60000}"; else printf '%s' "$1"; fi
}
