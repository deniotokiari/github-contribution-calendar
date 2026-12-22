#!/usr/bin/env bash
# Creates (or updates) the labels the agent loop uses. Run once when setting the loop up:
#   .github/scripts/create-labels.sh [owner/repo]
set -euo pipefail
repo=${1:-$(gh repo view --json nameWithOwner --jq .nameWithOwner)}
label() { gh label create "$1" -R "$repo" --color "$2" --description "$3" --force; }
label auto-fix    0E8A16 "Owner approves this issue for the agent loop"
label agent       5319E7 "PR opened by the issue agent"
label fix-round-1 FBCA04 "Agent loop: fix rounds done on this PR"
label fix-round-2 F9A825 "Agent loop: fix rounds done on this PR"
label fix-round-3 E65100 "Agent loop: fix rounds done on this PR"
label needs-human B60205 "Agent loop stopped here; the owner must act"
label ready-to-merge 0E8A16 "Clean but High risk: the owner approves or merges"
label needs-info  D4C5F9 "Issue agent asked a question; the owner's reply starts it again"
label in-progress FEF2C0 "Agent loop is working on this issue"
label hold        000000 "Agent loop: judge and fix agent leave this PR alone"
label agent-audit 1D76DB "Weekly audit of the agent loop: for human review"
label weekly-review         0052CC "Filed by the weekly project review"
label weekly-review-summary C5DEF5 "Weekly project review summary"
label queued                BFDADC "Weekly-review bundle waiting for a free agent slot"
label claude-limit          C2E0C6 "Claude usage limit stopped the agent here; the judge sweep retries after the reset"
