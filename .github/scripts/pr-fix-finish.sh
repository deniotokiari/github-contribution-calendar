#!/usr/bin/env bash
# The fix agent's last step (agent-pr-fix.yml, job `finish`, "Post replies and decide what's next"): answer the
# threads the agent handled and decide what happens next. Every run ends in progress or a hand-off,
# never in silence.
# - Suggest mode: post the agent's edits as suggested changes (post-suggestions.py), answer the
#   threads, and stop. The PR is already handed off; never push, never hand off again.
# - Fix round / owner review / manual: reply "Fixed in <sha>" (only when something was pushed) or
#   "Not changed"; then wait for CI on the push, re-run only the review when the agent only
#   replied "Not changed", or hand off (needs-human on the PR only, owner assigned, a comment).
#   A push is progress even when the agent asks for a human: CI, the review and the judge decide
#   on it, and the agent's note goes in a comment.
#
#   pr-fix-finish.sh
#
# Env: REPO, OWNER, GH_TOKEN, PR, REASON (judge | suggest | owner-review | manual), RUN_LINK,
# START (PR head when the agent started), FIX_DIR (holds findings.json), CLAUDE_OUTCOME (the Claude
# step's outcome), STRUCTURED (its structured output, may be empty), USAGE_LIMIT (the transcript
# action's usage-limit output: set when the run stopped on Claude's usage limit), PRINT_ONLY ("true": change
# nothing; also makes post-suggestions.py print only). The job `finish` runs on a fresh runner with no
# checkout, so what the workspace of the Claude job knew comes in as env, read there after Claude:
# LOCAL_HEAD (the agent's HEAD; when set, even empty, git is not asked), UNPUSHED (commits in
# START..HEAD; when set, git is not asked) and SUGGEST_DIFF (suggest mode: the agent's diff against
# START, for post-suggestions.py). Unset, LOCAL_HEAD and UNPUSHED fall back to git in GITHUB_WORKSPACE.
# shellcheck disable=SC2016 # GraphQL variables and jq programs in single quotes
set -euo pipefail

: "${REPO:?}" "${OWNER:?}" "${PR:?}" "${REASON:?}" "${START:?}" "${FIX_DIR:?}"
RUN_LINK=${RUN_LINK:-}
CLAUDE_OUTCOME=${CLAUDE_OUTCOME:-}
SCRIPTS=$(cd "$(dirname "$0")" && pwd)
# shellcheck source=lib.sh
source "$SCRIPTS/lib.sh"

# findings.json is missing when the inputs never arrived (the prepare job failed): no thread is known.
findings_file="$FIX_DIR/findings.json"
if [ ! -f "$findings_file" ]; then
  findings_file=$(mktemp)
  echo '[]' > "$findings_file"
fi

reply_q='mutation($t: ID!, $b: String!) { addPullRequestReviewThreadReply(input: {pullRequestReviewThreadId: $t, body: $b}) { comment { id } } }'
reply() {   # <thread id> <body>
  act gh api graphql -f query="$reply_q" -f t="$1" -f b="$2" >/dev/null </dev/null || echo "::warning::reply on $1 failed"
}
comment() {
  act gh pr comment "$PR" -R "$REPO" --body "$1" </dev/null
}
hand_off() {
  local body ref pr_info issue
  pr_info=$(gh api "repos/$REPO/pulls/$PR" --jq '[.head.ref // "", (.body // "")] | @json') || pr_info='["",""]'
  ref=$(jq -r '.[0]' <<<"$pr_info" 2>/dev/null) || ref=""
  body=$(jq -r '.[1]' <<<"$pr_info" 2>/dev/null) || body=""
  # Only the PR: its "Fixes #n" issue would count the same item twice.
  act gh api "repos/$REPO/issues/$PR/labels" -f 'labels[]=needs-human' >/dev/null
  for issue in $({ linked_issues "$body"; branch_issue "$ref"; } | sort -u); do
    remove_label "$issue" in-progress
  done
  act gh api "repos/$REPO/issues/$PR/assignees" -f "assignees[]=$OWNER" >/dev/null || true
  comment "$(printf '**Agent PR fix stopped** (%s): %s\n\n[Run](%s)' "$REASON" "$1" "$RUN_LINK")"
  echo "Handed off: $1"
}
# The agent's replies for threads in findings.json only, one JSON object per line.
handled_replies() {
  jq -c --slurpfile t "$findings_file" \
    '.replies[] | select(.thread_id as $id | $t[0] | any(.id == $id))' <<<"$out"
}

# The branch ref, not the PR's head.sha: GitHub updates the PR head a moment after the push, and a
# read right after the push saw the old head and handed off a fix that had landed (run 49021015827).
branch_head() {   # <branch>: its tip sha, or empty when the lookup fails
  gh api "repos/$REPO/git/ref/heads/$1" --jq .object.sha 2>/dev/null </dev/null || true
}

pr_json=$(gh api "repos/$REPO/pulls/$PR")
pr_state=$(jq -r '.state // "open"' <<<"$pr_json")
if [ "$pr_state" != open ]; then
  # Closed or merged while the agent ran (PR #182): no labels, no hand-off, no comment.
  echo "PR #$PR is closed (merged: $(jq -r '.merged // false' <<<"$pr_json")); nothing to do"
  exit 0
fi
pr_head=$(jq -r '.head.sha' <<<"$pr_json")
pr_ref=$(jq -r '.head.ref // ""' <<<"$pr_json")
now=""
[ -n "$pr_ref" ] && now=$(branch_head "$pr_ref")
[ -n "$now" ] || now=$pr_head
# "Pushed" means the agent's own commit is on the branch: the tip moving alone is not enough, since
# the owner or the judge (update-branch) may have moved it during the run.
local_head=${LOCAL_HEAD-$(git -C "${GITHUB_WORKSPACE:-.}" rev-parse HEAD 2>/dev/null || true)}
[[ $local_head =~ ^[0-9a-f]{40}$ ]] || local_head=""   # a value from an artifact or output: a sha or nothing
echo "local HEAD ${local_head:0:7}, branch tip ${now:0:7}, start ${START:0:7}" >&2
pushed=false moved=false
if [ "$now" != "$START" ]; then
  if [ -z "$local_head" ] || [ "$local_head" = "$START" ]; then
    moved=true
  elif [ "$local_head" = "$now" ]; then
    pushed=true
  else
    rel=$(gh api "repos/$REPO/compare/$local_head...$now" --jq .status 2>/dev/null </dev/null || true)
    case "$rel" in identical | ahead) pushed=true ;; *) moved=true ;; esac
  fi
fi
shown=$now; [ "$pushed" = true ] && shown=$local_head   # the commit to cite
out=${STRUCTURED:-}
valid=false
jq -e '(.replies | type) == "array"' <<<"$out" >/dev/null 2>&1 && valid=true

# ---------------------------------------------------------------- suggest mode
if [ "$REASON" = suggest ]; then
  note() { comment "$(printf '**Fix agent (suggest mode):** %s\n\n[Run](%s)' "$1" "$RUN_LINK")"; }
  if [ "$CLAUDE_OUTCOME" != success ] || [ "$valid" != true ]; then
    park_on_limit "$PR" fix "$REASON" "$START" && exit 0
    note "the agent failed or returned no result (outcome: $CLAUDE_OUTCOME); no suggestions."
    exit 0
  fi
  if [ "$pushed" = true ] || [ "$moved" = true ]; then
    note "the PR moved to ${now:0:7} while the agent worked, so its suggestions would be stale; none posted."
    exit 0
  fi
  summary=$(SUGGEST_PRINT_ONLY=${PRINT_ONLY:-false} python3 "$SCRIPTS/post-suggestions.py" "$START")
  n=$(jq '.posted | length' <<<"$summary"); fb=$(jq .fallback <<<"$summary")
  handled_replies | while IFS= read -r r; do
    text=$(jq -r .text <<<"$r")
    case "$(jq -r .kind <<<"$r")" in
      fixed) body="Suggested fix posted on the PR: commit it with \"Commit suggestion\". $text" ;;
      *) body="Not changed: $text" ;;
    esac
    reply "$(jq -r .thread_id <<<"$r")" "$body"
  done
  if [ "$n" -eq 0 ] && [ "$fb" -eq 0 ]; then
    note "no fix to suggest. $(jq -r .reason <<<"$out")"
  else
    more=""; [ "$fb" -gt 0 ] && more=", $fb more in a comment to apply by hand"
    note "$n suggested change(s) posted on the PR's lines$more. Commit them with \"Commit suggestion\" (or \"Add suggestion to batch\" for one commit); CI and the review run again on your commit. $(jq -r .reason <<<"$out")"
  fi
  exit 0
fi

# ---------------------------------------------------------------- fix round
if [ "$moved" = true ]; then
  comment "$(printf '**Agent PR fix** (%s): the branch moved to %s while the agent worked and the agent'"'"'s own commit is not on it, so its result was not applied. CI and the judge run on the new head.\n\n[Run](%s)' "$REASON" "${now:0:7}" "$RUN_LINK")"
  echo "Branch moved to ${now:0:7} without the agent's commit; nothing applied."
  exit 0
fi
not_changed=0
if [ "$valid" = true ]; then
  # "Fixed" only when something was pushed.
  handled_replies | while IFS= read -r r; do
    kind=$(jq -r .kind <<<"$r"); text=$(jq -r .text <<<"$r")
    if [ "$kind" = fixed ] && [ "$pushed" = true ]; then
      body="Fixed in ${shown:0:7}: $text"
    elif [ "$kind" = not_changed ]; then
      body="Not changed: $text"
    else
      continue
    fi
    reply "$(jq -r .thread_id <<<"$r")" "$body"
  done
  not_changed=$(jq '[.replies[] | select(.kind == "not_changed")] | length' <<<"$out")
fi

# Commits the agent made on the runner that never reached the branch (a failed or skipped push).
# START is the PR head the agent started from; the workspace is the PR branch checkout. UNPUSHED
# (counted in the Claude job) wins when set: this job has no checkout.
unpushed=0
if [ "$pushed" != true ]; then
  if [ -n "${UNPUSHED+set}" ]; then
    unpushed=$UNPUSHED
  else
    unpushed=$(git -C "${GITHUB_WORKSPACE:-.}" rev-list --count "$START..HEAD") || unpushed=0
  fi
  [[ $unpushed =~ ^[0-9]+$ ]] || unpushed=0
fi
lost=""
[ "$unpushed" -gt 0 ] && lost=" The agent made $unpushed commit(s) on the runner that never reached the branch (the push failed or was skipped): see the run's transcript."

# A push is progress even when the run then failed (the turn cap, a late error): CI, the review and
# the judge take it from there. Only a failure with nothing pushed is a hand-off.
if [ "$pushed" != true ] && { [ "$CLAUDE_OUTCOME" != success ] || [ "$valid" != true ]; }; then
  # Claude's usage limit: nothing was tried, so no hand-off; the judge's sweep starts this run again
  # after the reset (park_on_limit, lib.sh). The 3rd limit in a row hands off as below.
  if [ "$unpushed" -eq 0 ] && park_on_limit "$PR" fix "$REASON" "$START"; then exit 0; fi
  hand_off "the fix agent failed or returned no result (outcome: $CLAUDE_OUTCOME).$lost"
elif [ "$pushed" = true ]; then
  if [ "$(jq -r .needs_human <<<"$out")" = true ]; then
    comment "$(printf '**Fix agent pushed %s** and left a note; the loop goes on (CI, the review and the judge run on the push):\n\n%s\n\n[Run](%s)' "${shown:0:7}" "$(jq -r .reason <<<"$out")" "$RUN_LINK")"
  fi
  echo "Pushed ${shown:0:7}: CI, the review and the judge run on it."
elif [ "$(jq -r .needs_human <<<"$out")" = true ]; then
  hand_off "$(jq -r .reason <<<"$out")$lost"
elif [ "$unpushed" -gt 0 ]; then
  hand_off "nothing reached the branch.$lost Agent's note: $(jq -r .reason <<<"$out")"
elif [ "$not_changed" -gt 0 ]; then
  # Nothing to rebuild: re-run only the review so it can weigh the replies. The re-run's
  # completion fires workflow_run again, so the judge follows by itself.
  rid=$(ci_run_for_sha "$now" | jq -r '.id // empty')
  jid=""
  if [ -n "$rid" ]; then
    jid=$(gh api "repos/$REPO/actions/runs/$rid/jobs" --jq '.jobs[] | select(.name == "review") | .id' | head -n1)
  fi
  if [ -z "$jid" ]; then
    hand_off "only replied 'Not changed', and no review job was found to re-run."
    exit 0
  fi
  act gh run rerun "$rid" -R "$REPO" --job "$jid"
  echo "Re-running the review (run $rid); the judge runs when it finishes."
else
  hand_off "no progress: nothing was pushed and no finding was answered."
fi
