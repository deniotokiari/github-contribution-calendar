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
# an array of open issues {number, created_at, labels: [{name}]}. An issue needs weekly-review and
# queued, and neither needs-human nor hold.
wr_drip_pick() {
  jq -r --argjson free "$1" '
    [.[] | select(([.labels[].name] as $l
        | ($l | index("weekly-review")) and ($l | index("queued"))
          and ($l | index("needs-human") | not) and ($l | index("hold") | not)))]
    | sort_by(.created_at, .number) | .[:$free][] | .number' "$2"
}

# Issue number of a closed-unmerged agent PR: prints N when <head_ref> is claude/issue-N (optionally
# followed by -suffix) and <merged> is false.
wr_rejected_issue() {
  [ "$2" = false ] || return 0
  if [[ $1 =~ ^claude/issue-([0-9]+)(-|$) ]]; then echo "${BASH_REMATCH[1]}"; fi
}

# Known weekly-review issues, from <issues.json> (open and closed issues {number, state, state_reason,
# closed_at, author, labels: [{name}], body}). Only issues authored by github-actions[bot] with a
# weekly-review-id marker count. Prints [{number, id, kind, finding_ids, open, rejected, closed_at,
# needs_human}]. rejected = closed as not_planned, or closed while labeled needs-human.
wr_known() {
  jq -c '
    [.[] | select(.author == "github-actions[bot]")
      | (.body // "") as $b
      | ((.labels // []) | map(.name) | index("needs-human") != null) as $nh
      | ($b | capture("<!-- weekly-review-id: (?<id>[a-z0-9-]+) -->")? // null) as $idm
      | select($idm != null)
      | ($b | capture("<!-- weekly-review-kind: (?<k>bundle|held) -->")? // null) as $km
      | (.state == "closed") as $closed
      | {number, id: $idm.id, kind: ($km.k // "bundle"),
         finding_ids: [$b | scan("<!-- weekly-review-finding: ([a-z0-9-]+) -->") | .[0]],
         open: (.state == "open"),
         rejected: ($closed and (.state_reason == "not_planned" or $nh)),
         closed_at, needs_human: $nh}]' "$1"
}

# Filter a triage result: <triage.json> <known.json (wr_known output)> <slots> <now_iso>. Drops bundles
# and held_back items whose id or finding_ids match a known item that is open, or rejected within 90
# days of now; then cuts bundles to <slots> and held_back to 3 (overflow reason "over cap"). Prints the
# triage JSON with bundles, held_back and dropped [{id, title, reason}]. Order is kept.
wr_filter_triage() {
  jq -c --slurpfile known "$2" --argjson slots0 "$3" --arg now "$4" '
    ($now | fromdateiso8601) as $n
    | ([$slots0, 0] | max) as $slots
    | [$known[0][]
        | select(.open or (.rejected and .closed_at != null and ($n - (.closed_at | fromdateiso8601)) <= 90 * 86400))
        | .id, .finding_ids[]] as $block
    | def hit: ([.id] + (.finding_ids // [])) | any(. as $i | $block | index($i) != null);
      def gone(r): {id, title, reason: r};
      def cut($cap): {keep: .[:$cap], over: [.[$cap:][] | gone("over cap")]};
      (.bundles | map(select(hit | not)) | cut($slots)) as $b
    | (.held_back | map(select(hit | not)) | cut(3)) as $h
    | .dropped = ([.bundles[], .held_back[] | select(hit) | gone("already known (open or recently rejected)")]
                  + $b.over + $h.over)
    | .bundles = $b.keep | .held_back = $h.keep' "$1"
}

# Free review slots: max(0, <max> - open bundles without needs-human), from <known.json> (wr_known
# output). Held items and handed-off bundles don't hold a slot.
wr_review_slots() {
  jq -r --argjson max "$1" '
    [.[] | select(.open and .kind == "bundle" and (.needs_human | not))] | length as $used
    | [$max - $used, 0] | max' "$2"
}

# gh bot authors come as {is_bot: true, login: "app/<name>"}; the REST API and the markers use "<name>[bot]".
# shellcheck disable=SC2016 # jq program in single quotes
WR_AUTHOR_DEF='def login: if (.author.is_bot // false) and ((.author.login // "") | startswith("app/"))
                          then "\(.author.login[4:])[bot]" else (.author.login // "") end;'

# `gh issue list --json number,state,stateReason,closedAt,author,labels,body` output -> the input shape
# of wr_known: lowercase state and state_reason (null when empty), closed_at, author as a login string.
wr_normalize_gh_issues() {
  jq -c "$WR_AUTHOR_DEF"'
    [.[] | {number, state: (.state | ascii_downcase),
            state_reason: (if (.stateReason // "") == "" then null else (.stateReason | ascii_downcase) end),
            closed_at: .closedAt, author: login, labels, body}]' "$1"
}

# Commit sha from the newest weekly-review-summary issue written by github-actions[bot] (<gh.json> is
# `gh issue list --json number,author,body,createdAt` output). Prints nothing when there is none.
wr_last_summary_sha() {
  jq -r "$WR_AUTHOR_DEF"'
    [.[] | select(login == "github-actions[bot]")] | sort_by(.createdAt) | reverse
    | [.[] | (.body // "") | capture("<!-- weekly-review-summary sha: (?<sha>[0-9a-f]{7,40}) -->")? | .sha][0] // empty' "$1"
}
