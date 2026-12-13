#!/usr/bin/env bash
# Records the Claude review's result (ci.yml, review job, step "Record findings"). Threads are the
# state the judge reads:
# - earlier threads the review judged fixed (only threads in tracked.json) get a "Resolved:" reply,
#   which pr-threads.sh counts as closed;
# - new blocking findings are posted as review threads, on the line, else on the file; the ones
#   GitHub rejects go to review.json's `unposted`;
# - writes $REVIEW_DIR/review.json for agent-judge.sh and agent-pr-fix.yml.
#
#   review-record.sh
#
# Env: REPO, OWNER, GH_TOKEN, PR, HEAD_SHA, RUN_ID, RUN_ATTEMPT, REVIEW_DIR (holds tracked.json),
# STRUCTURED (the review's structured output, may be empty), PRINT_ONLY ("true": change nothing).
# Appends OPEN_FINDINGS=<n> to $GITHUB_ENV when it is set.
# shellcheck disable=SC2016 # GraphQL variables and jq programs in single quotes
set -euo pipefail

: "${REPO:?}" "${OWNER:?}" "${PR:?}" "${HEAD_SHA:?}" "${RUN_ID:?}" "${RUN_ATTEMPT:?}" "${REVIEW_DIR:?}"
SCRIPTS=$(cd "$(dirname "$0")" && pwd)
# shellcheck source=lib.sh
source "$SCRIPTS/lib.sh"

out="$REVIEW_DIR/out.json"
printf '%s' "${STRUCTURED:-}" > "$out"
: > "$REVIEW_DIR/unposted.jsonl"
ok=false
if jq -e '(.review_markdown | type) == "string" and (.risk | IN("Low", "Medium", "High"))' "$out" >/dev/null 2>&1; then
  ok=true
  jq -c --slurpfile t "$REVIEW_DIR/tracked.json" \
    '.earlier[]? | select(.status == "resolved") | select(.thread_id as $id | $t[0] | any(.id == $id))' "$out" \
  | while IFS= read -r e; do
      tid=$(jq -r .thread_id <<<"$e")
      act gh api graphql -f query='mutation($t: ID!, $b: String!) { addPullRequestReviewThreadReply(input: {pullRequestReviewThreadId: $t, body: $b}) { comment { id } } }' \
        -f t="$tid" -f b="Resolved: $(jq -r .reason <<<"$e")" >/dev/null </dev/null || echo "::warning::reply on $tid failed"
      # Best effort, for the UI only: GITHUB_TOKEN usually can't resolve threads. The "Resolved:"
      # reply above is what pr-threads.sh counts.
      act gh api graphql -f query='mutation($t: ID!) { resolveReviewThread(input: {threadId: $t}) { thread { isResolved } } }' \
        -f t="$tid" >/dev/null 2>&1 </dev/null || echo "Thread $tid closed by its Resolved: reply (the token can't resolve it in the UI)."
    done
  jq -c '.new_findings[]?' "$out" | while IFS= read -r f; do
    path=$(jq -r .path <<<"$f"); line=$(jq -r .line <<<"$f")
    text=$(printf '**%s** %s' "$(jq -r .severity <<<"$f")" "$(jq -r .body <<<"$f")")
    if [ "$line" -gt 0 ] && act gh api "repos/$REPO/pulls/$PR/comments" -f body="$text" -f commit_id="$HEAD_SHA" \
         -f path="$path" -F line="$line" -f side=RIGHT >/dev/null 2>&1 </dev/null; then continue; fi
    if act gh api "repos/$REPO/pulls/$PR/comments" -f body="$text" -f commit_id="$HEAD_SHA" \
         -f path="$path" -f subject_type=file >/dev/null 2>&1 </dev/null; then continue; fi
    echo "::warning::could not post a thread for $path:$line"
    echo "$f" >> "$REVIEW_DIR/unposted.jsonl"
  done
fi

unposted=$(jq -s . "$REVIEW_DIR/unposted.jsonl")
# Exit 3: more threads than one page. Use what was read, but never let the review look clean.
threads_rc=0
tracked_now=$("$SCRIPTS/pr-threads.sh" "$PR" --tracked) || threads_rc=$?
[ "$threads_rc" = 0 ] || [ "$threads_rc" = 3 ] || exit "$threads_rc"
open=$(( $(jq length <<<"$tracked_now") + $(jq length <<<"$unposted") ))
[ "$threads_rc" = 3 ] && open=$((open + 1))
[ -n "${GITHUB_ENV:-}" ] && echo "OPEN_FINDINGS=$open" >> "$GITHUB_ENV"
jq -n --argjson ok "$ok" --argjson pr "$PR" --arg head "$HEAD_SHA" \
  --argjson run "$RUN_ID" --argjson attempt "$RUN_ATTEMPT" \
  --argjson unposted "$unposted" --slurpfile out <(if [ "$ok" = true ]; then cat "$out"; else echo '{}'; fi) \
  '{ok: $ok, pr: $pr, head_sha: $head, run_id: $run, run_attempt: $attempt} + ($out[0] | {risk, risk_reason, new_findings, earlier}) + {unposted: $unposted}' \
  > "$REVIEW_DIR/review.json"
jq 'del(.new_findings, .earlier)' "$REVIEW_DIR/review.json"
echo "open blocking findings: $open"
