#!/usr/bin/env bash
# Hand-off tests for pr-fix-finish.sh: each case builds fixtures for a fake `gh` (tests/gh), runs the
# script with PRINT_ONLY=true and checks the commands it would run. Nothing reaches GitHub.
#
#   .github/scripts/tests/test-pr-fix-finish.sh        (needs bash and jq)
set -euo pipefail

TESTS=$(cd "$(dirname "$0")" && pwd)
FINISH="$TESTS/../pr-fix-finish.sh"
HEAD=1111111111111111111111111111111111111111
PR=7
pass=0 fail=0

# A fix-agent PR on claude/issue-3 that says "Fixes #3"; the agent pushed nothing (START == head).
base() {
  F=$(mktemp -d)
  jq -n --arg h "$HEAD" '{state: "open", head: {sha: $h, ref: "claude/issue-3"}, body: "Fixes #3"}' > "$F/pr.json"
  echo '[]' > "$F/findings.json"
  REASON=judge CLAUDE_OUTCOME=success START=$HEAD LOCAL_HEAD=$HEAD USAGE_LIMIT=""
  STRUCTURED='{"replies": [], "needs_human": true, "reason": "needs a decision"}'
}

# run: the script's output (stdout and stderr), plus "(exit N)" on failure
run() {
  PATH="$TESTS:$PATH" FIXTURES="$F" REPO=o/r OWNER=owner GH_TOKEN=t PR="$PR" REASON="$REASON" \
    RUN_LINK=link START="$START" LOCAL_HEAD="$LOCAL_HEAD" FIX_DIR="$F" CLAUDE_OUTCOME="$CLAUDE_OUTCOME" STRUCTURED="$STRUCTURED" USAGE_LIMIT="$USAGE_LIMIT" \
    PRINT_ONLY=true bash "$FINISH" 2>&1 || echo "(exit $?)"
}

# expect <name> <regex> / expect_not <name> <regex>: match the script's output against regex
check() {
  local name=$1 want=$2 negate=$3 log
  log=$(run)
  if grep -qE "$want" <<<"$log"; then found=true; else found=false; fi
  if [ "$found" = "$negate" ]; then
    fail=$((fail + 1)); echo "FAIL $name: $([ "$negate" = true ] && echo "did not expect" || echo expected) /$want/"
    awk '{print "     | " $0}' <<<"$log"
  else
    pass=$((pass + 1)); echo "ok   $name"
  fi
  rm -rf "$F"
}
expect() { check "$1" "$2" false; }
expect_not() { check "$1" "$2" true; }

base; expect "needs_human: hands off" 'Handed off: needs a decision'
base; expect "needs_human: removes in-progress from the linked issue" 'DELETE repos/o/r/issues/3/labels/in-progress'
base; expect_not "needs_human: doesn't label the linked issue" 'issues/3/labels -f labels\[\]=needs-human'
base; expect "needs_human: adds needs-human to the PR" 'issues/7/labels -f labels\[\]=needs-human'
base; jq '.body = "Fixes #3, closes #4"' "$F/pr.json" > "$F/p" && mv "$F/p" "$F/pr.json"
      expect "needs_human: clears every linked issue" 'issues/4/labels/in-progress'
base; jq '.body = ""' "$F/pr.json" > "$F/p" && mv "$F/p" "$F/pr.json"
      expect "no linked issue: clears the branch issue" 'issues/3/labels/in-progress'
base; jq '.body = ""' "$F/pr.json" > "$F/p" && mv "$F/p" "$F/pr.json"
      expect_not "branch-only issue does not get needs-human" 'issues/3/labels -f labels\[\]=needs-human'
base; jq '.body = "" | .head.ref = "feature/x"' "$F/pr.json" > "$F/p" && mv "$F/p" "$F/pr.json"
      expect_not "no linked and no branch issue: no issue label call" 'labels/in-progress'
base; jq '.body = "" | .head.ref = "feature/x"' "$F/pr.json" > "$F/p" && mv "$F/p" "$F/pr.json"
      expect "no linked and no branch issue: still hands off" 'Handed off'
base; CLAUDE_OUTCOME=failure STRUCTURED=''
      expect "agent failed: hands off and clears in-progress" 'DELETE repos/o/r/issues/3/labels/in-progress'
base; STRUCTURED='{"replies": [], "needs_human": false, "reason": "x"}'
      expect "no progress: hands off and clears in-progress" 'DELETE repos/o/r/issues/3/labels/in-progress'
base; STRUCTURED='{"replies": [], "needs_human": false, "reason": "x"}'; START=2222222222222222222222222222222222222222
      expect_not "pushed a fix: no hand-off, label stays" 'in-progress|Handed off'
base; START=2222222222222222222222222222222222222222
      expect_not "pushed and needs_human: no hand-off" 'Handed off|labels\[\]=needs-human'
base; START=2222222222222222222222222222222222222222
      expect "pushed and needs_human: the note goes in a comment" 'Fix agent pushed 1111111.*left a note'
base; STRUCTURED='{"replies": [], "needs_human": false, "reason": "pushed it"}'
      git_repo=$(mktemp -d); git -C "$git_repo" init -q; git -C "$git_repo" -c user.name=t -c user.email=t@t commit -q --allow-empty -m a
      START=$(git -C "$git_repo" rev-parse HEAD); git -C "$git_repo" -c user.name=t -c user.email=t@t commit -q --allow-empty -m b
      jq --arg h "$START" '.head.sha = $h' "$F/pr.json" > "$F/p" && mv "$F/p" "$F/pr.json"
      export GITHUB_WORKSPACE=$git_repo
      expect "commits that never reached the branch: hand off saying so" 'Handed off: nothing reached the branch. The agent made 1 commit'
      unset GITHUB_WORKSPACE; rm -rf "$git_repo"
# The inputs never arrived (prepare failed after the gate): no findings.json, no outcome, no answer.
base; rm "$F/findings.json"; CLAUDE_OUTCOME='' STRUCTURED=''
      expect "no findings.json, empty outcome: hands off" 'Handed off: the fix agent failed or returned no result'
base; rm "$F/findings.json"; CLAUDE_OUTCOME='' STRUCTURED=''
      expect_not "no findings.json, empty outcome: no crash" '\(exit'
base; rm "$F/findings.json"
      expect "no findings.json, valid answer: still no crash" 'Handed off: needs a decision'
# A local HEAD that isn't a sha (it came through an output) counts as unknown: the branch moved.
base; START=2222222222222222222222222222222222222222; LOCAL_HEAD='not-a-sha'
      expect "local_head not a sha: treated as unknown, nothing applied" 'nothing applied'
# UNPUSHED (counted in the Claude job; this job has no checkout) is used when set, and git isn't asked.
base; STRUCTURED='{"replies": [], "needs_human": false, "reason": "pushed it"}'; START=$HEAD; LOCAL_HEAD=$HEAD
      export UNPUSHED=2
      expect "UNPUSHED override: hand off saying 2 commits never reached the branch" 'Handed off: nothing reached the branch. The agent made 2 commit'
      unset UNPUSHED
base; STRUCTURED='{"replies": [], "needs_human": false, "reason": "x"}'; export UNPUSHED=0
      expect "UNPUSHED=0: no lost commits, plain no-progress hand-off" 'Handed off: no progress'
      unset UNPUSHED
base; STRUCTURED='{"replies": [], "needs_human": false, "reason": "x"}'; export UNPUSHED=junk
      expect "UNPUSHED not a number: treated as 0" 'Handed off: no progress'
      unset UNPUSHED
base; REASON=suggest; CLAUDE_OUTCOME=failure STRUCTURED=''
      expect "suggest mode: agent failed, only a note" 'Fix agent \(suggest mode\)'
base; REASON=suggest; CLAUDE_OUTCOME=failure STRUCTURED=''
      expect_not "suggest mode: never hands off, label stays" 'in-progress|Handed off|needs-human'

# Branch ref moved while the PR head is stale (run 49021015827): the push counts.
ref2='{"object":{"sha":"2222222222222222222222222222222222222222"}}'
pushed_stale() {
  base; STRUCTURED='{"replies": [{"thread_id": "T1", "kind": "fixed", "text": "done"}], "needs_human": false, "reason": "x"}'
  echo '[{"id": "T1"}]' > "$F/findings.json"; echo "$ref2" > "$F/ref.json"; LOCAL_HEAD=2222222222222222222222222222222222222222
}
pushed_stale; expect "pushed (branch ref moved, PR head stale): replies \"Fixed in\"" 'Fixed in 2222222'
pushed_stale; expect_not "pushed (branch ref moved, PR head stale): no hand-off" 'Handed off'
pushed_stale; expect "pushed: waits for CI" 'Pushed 2222222: CI, the review and the judge run on it'
pushed_stale; expect_not "pushed: not needs-human" 'needs-human'
# A push is progress even when the run then failed (turn cap): no hand-off, the loop goes on.
pushed_failed() { pushed_stale; CLAUDE_OUTCOME=failure; }
pushed_failed; expect "outcome failure but pushed: progress path" 'Pushed 2222222: CI, the review and the judge run on it'
pushed_failed; expect_not "outcome failure but pushed: no needs-human, no hand-off" 'needs-human|Handed off'
pushed_failed; STRUCTURED=''
      expect_not "outcome failure, pushed, no result: no hand-off" 'needs-human|Handed off'
pushed_failed; STRUCTURED=''
      expect "outcome failure, pushed, no result: progress path" 'Pushed 2222222'
base; CLAUDE_OUTCOME=failure
      expect "outcome failure, nothing pushed: still hands off" 'Handed off: the fix agent failed'
base; jq '.state = "closed" | .merged = true' "$F/pr.json" > "$F/p" && mv "$F/p" "$F/pr.json"
      expect "PR merged meanwhile: says closed" 'PR #7 is closed \(merged: true\); nothing to do'
base; jq '.state = "closed" | .merged = true' "$F/pr.json" > "$F/p" && mv "$F/p" "$F/pr.json"
      expect_not "PR merged meanwhile: no labels, no hand-off" 'labels|Handed off|gh pr comment'
base; REASON=suggest; jq '.state = "closed"' "$F/pr.json" > "$F/p" && mv "$F/p" "$F/pr.json"
      expect_not "PR closed in suggest mode: no comment" 'suggest mode'
base; REASON=suggest; jq '.state = "closed"' "$F/pr.json" > "$F/p" && mv "$F/p" "$F/pr.json"
      expect "PR closed in suggest mode: says closed" 'PR #7 is closed \(merged: false\); nothing to do'
base; STRUCTURED='{"replies": [], "needs_human": false, "reason": "x"}'; START=2222222222222222222222222222222222222222
      expect "ref lookup fails: falls back to the PR head" 'Pushed 1111111'
base; expect "ref lookup fails: no push, still hands off" 'Handed off: needs a decision'

# The tip moved: only the agent's own commit on the branch counts as its push.
fix_reply() {
  STRUCTURED='{"replies": [{"thread_id": "T1", "kind": "fixed", "text": "done"}], "needs_human": false, "reason": "x"}'
  echo '[{"id": "T1"}]' > "$F/findings.json"
}
L3=3333333333333333333333333333333333333333
base; fix_reply; echo "$ref2" > "$F/ref.json"; LOCAL_HEAD=2222222222222222222222222222222222222222
      expect "agent pushed, tip == local: Fixed in <local>" 'Fixed in 2222222'
base; fix_reply; echo "$ref2" > "$F/ref.json"; LOCAL_HEAD=$L3; echo '{"status":"ahead"}' > "$F/compare.json"
      expect "someone pushed on top: Fixed in <local>" 'Fixed in 3333333'
base; fix_reply; echo "$ref2" > "$F/ref.json"; LOCAL_HEAD=$L3; echo '{"status":"ahead"}' > "$F/compare.json"
      expect_not "someone pushed on top: not <tip>" 'Fixed in 2222222'
base; fix_reply; echo "$ref2" > "$F/ref.json"; LOCAL_HEAD=$HEAD
      expect "owner pushed, agent made no commit: moved comment" 'branch moved to 2222222.*not applied'
base; fix_reply; echo "$ref2" > "$F/ref.json"; LOCAL_HEAD=$HEAD
      expect_not "owner pushed, agent made no commit: no Fixed in / needs-human / reply" 'Fixed in|needs-human|graphql'
base; fix_reply; echo "$ref2" > "$F/ref.json"; LOCAL_HEAD=$L3; echo '{"status":"diverged"}' > "$F/compare.json"
      expect "diverged: moved path" 'branch moved to 2222222.*not applied'
base; fix_reply; echo "$ref2" > "$F/ref.json"; LOCAL_HEAD=$L3
      expect_not "compare fails: moved path, no Fixed in" 'Fixed in'

# ---------------------------------------------------------------- Claude usage limit
limit() {   # the run stopped on the usage limit; [$1]: the earlier marker's tries (reset an hour ago)
  CLAUDE_OUTCOME=failure STRUCTURED=''
  USAGE_LIMIT="{\"message\":\"You've hit your 5-hour limit · resets 5:50pm (UTC)\",\"reset\":$(( $(date -u +%s) + 3600 ))}"
  if [ -n "${1:-}" ]; then
    jq -n --arg s "{\"reset\":$(( $(date -u +%s) - 3600 )),\"job\":\"fix\",\"reason\":\"judge\",\"head\":\"\",\"tries\":$1}" \
      '[{id: 9, user: {login: "github-actions[bot]"}, body: "<!-- claude-usage-limit \($s) -->\nx"}]' > "$F/comments.json"
  fi
}
base; limit; expect "usage limit: parked, not handed off" 'Claude usage limit: parked #7 \(fix, judge\)'
base; limit; expect "usage limit: labels the PR claude-limit" 'issues/7/labels -f labels\[\]=claude-limit'
base; limit; expect "usage limit: marker comment with reason and start head" "claude-usage-limit \\{.*\"job\":\"fix\",\"reason\":\"judge\",\"head\":\"$HEAD\",\"tries\":1\\}"
base; limit; expect_not "usage limit: no needs-human" 'labels\[\]=needs-human'
base; limit 1; expect "usage limit again: next try, comment edited" 'PATCH repos/o/r/issues/comments/9'
base; limit 3; expect "usage limit a 4th time: hands off as before" 'Handed off: the fix agent failed'
base; limit; REASON=suggest; expect "suggest mode at the usage limit: parked" 'parked #7 \(fix, suggest\)'
base; limit; USAGE_LIMIT='{"message":"x","reset":"soon"}'; expect "malformed limit: hands off as before" 'Handed off: the fix agent failed'

echo "$pass passed, $fail failed"
[ "$fail" -eq 0 ]
