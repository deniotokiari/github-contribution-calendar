#!/usr/bin/env bash
# Prints a PR's review threads as a JSON array, for the review, the judge and the fix agent.
#
#   pr-threads.sh <pr> [--tracked]
#
# Env: REPO (owner/name), OWNER (repo owner login), GH_TOKEN.
#
# Each thread: {id, resolved, resolved_on_github, outdated, path, line, author, severity,
# owner_request, body, replies}.
# - author / replies[].author use REST-style logins ("claude[bot]").
# - replies only keep trusted authors (the owner, claude[bot], github-actions[bot]): on a public
#   repo anyone can reply on a thread, and an outsider's reply must never reach an agent.
# - severity is "blocker" or "should-fix" when the first comment starts with it in bold.
# - owner_request: the owner started the thread in a "Request changes" review.
# - resolved: resolved on GitHub, or the latest trusted reply starts with "Resolved:". The review
#   posts that reply when it judges a finding fixed. GITHUB_TOKEN can't call resolveReviewThread
#   ("Resource not accessible by integration"), so the reply is the record. Any later trusted
#   reply (the owner disagreeing, the fix agent answering) makes the thread open again.
# --tracked keeps only the unresolved threads that block a merge: bot findings with a severity,
# and owner threads from a "Request changes" review.
#
# resolved_on_github is true only when the thread is resolved on GitHub by the owner or by
# github-actions[bot] (the review job). On agent PRs the PR author is claude[bot], whose token can
# resolve threads, so its resolution must not hide a blocking finding from the merge judge.
#
# Limits: first 100 threads and 50 comments per thread. When either has another page, the script
# still prints what it read, warns on stderr and exits 3: fewer threads would mean fewer blocking
# findings, so callers must treat 3 as "can't judge reliably" (judge: hand off; review: not clean).
set -euo pipefail

pr=${1:?usage: pr-threads.sh <pr> [--tracked]}
mode=${2:-}
: "${REPO:?}" "${OWNER:?}"

# shellcheck disable=SC2016 # GraphQL variables, not shell
query='query($owner: String!, $name: String!, $pr: Int!) {
  repository(owner: $owner, name: $name) {
    pullRequest(number: $pr) {
      reviewThreads(first: 100) {
        pageInfo { hasNextPage }
        nodes {
          id isResolved isOutdated path line
          resolvedBy { login __typename }
          comments(first: 50) {
            pageInfo { hasNextPage }
            nodes {
              author { login __typename }
              body
              pullRequestReview { state author { login } }
            }
          }
        }
      }
    }
  }
}'

resp=$(gh api graphql -f query="$query" -F owner="${REPO%%/*}" -F name="${REPO#*/}" -F pr="$pr")
jq --arg owner "$OWNER" --arg mode "$mode" '
    def login: if . == null then "ghost"
               elif .__typename == "Bot" then "\(.login)[bot]" else .login end;
    def resolver: [$owner, "github-actions[bot]"];
    def trusted: . == $owner or . == "claude[bot]" or . == "github-actions[bot]";
    [ .data.repository.pullRequest.reviewThreads.nodes[]
      | .comments.nodes as $c
      | ($c[0].author | login) as $author
      | {
          id,
          resolved_on_github: (.isResolved and ((.resolvedBy | login) as $r | resolver | index($r) != null)),
          outdated: .isOutdated,
          path,
          line,
          author: $author,
          severity: ($c[0].body | ascii_downcase
                     | ((capture("^\\s*\\*\\*(?<s>blocker|should-fix)\\*\\*") | .s)? // null)),
          owner_request: ($author == $owner and $c[0].pullRequestReview.state == "CHANGES_REQUESTED"),
          body: $c[0].body,
          replies: [ $c[1:][] | {author: (.author | login), body}
                     | select(.author | trusted) ]
        }
      | .resolved = (.resolved_on_github or
                     ((.replies | last | .body // "") | test("^\\s*Resolved:")))
      | select($author | trusted)
    ]
    | if $mode == "--tracked" then
        map(select((.resolved | not) and
                   ((.author != $owner and .severity != null) or .owner_request)))
      else . end
  ' <<<"$resp"

if jq -e '.data.repository.pullRequest.reviewThreads
          | .pageInfo.hasNextPage or any(.nodes[]; .comments.pageInfo.hasNextPage)' <<<"$resp" >/dev/null; then
  echo "::warning::pr-threads: PR #$pr has more threads/comments than one page; not all were read" >&2
  exit 3
fi
