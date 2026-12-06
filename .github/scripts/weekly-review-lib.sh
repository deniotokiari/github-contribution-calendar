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
