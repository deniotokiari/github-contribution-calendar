#!/usr/bin/env bash
# Tests for weekly-review-lib.sh: pure decision functions, fixtures built with jq. Nothing reaches GitHub.
#
#   .github/scripts/tests/test-weekly-review.sh        (needs bash and jq)
# shellcheck disable=SC2016 # Markdown backticks in single quotes
set -euo pipefail

TESTS=$(cd "$(dirname "$0")" && pwd)
# shellcheck source=../weekly-review-lib.sh
source "$TESTS/../weekly-review-lib.sh"
pass=0 fail=0
D=$(mktemp -d)
trap 'rm -rf "$D"' EXIT

# check <name> <expected> <actual>
check() {
  if [ "$2" = "$3" ]; then
    pass=$((pass + 1)); echo "ok   $1"
  else
    fail=$((fail + 1)); echo "FAIL $1: expected '$2', got '$3'"
  fi
}

check "free slots basic" 2 "$(wr_free_agent_slots 3 1 0)"
check "free slots subtract running dispatches" 1 "$(wr_free_agent_slots 3 1 1)"
check "free slots floor" 0 "$(wr_free_agent_slots 3 4 0)"

# issue <number> <created_at> <label>...: one issue object
issue() {
  local n=$1 at=$2; shift 2
  printf '%s\n' "$@" | jq -R . | jq -sc --argjson n "$n" --arg at "$at" \
    '{number: $n, created_at: $at, labels: map({name: .})}'
}

jq -s . <(issue 5 2026-12-02T00:00:00Z weekly-review queued) \
        <(issue 4 2026-12-01T00:00:00Z weekly-review queued) \
        <(issue 6 2026-12-01T00:00:00Z weekly-review) > "$D/a.json"
check "drip picks oldest queued" 4 "$(wr_drip_pick 1 "$D/a.json")"
check "drip picks in age order" "4 5" "$(wr_drip_pick 5 "$D/a.json" | tr '\n' ' ' | sed 's/ $//')"

jq -s . <(issue 4 2026-12-01T00:00:00Z weekly-review queued needs-human) \
        <(issue 5 2026-12-02T00:00:00Z weekly-review queued hold) \
        <(issue 7 2026-12-03T00:00:00Z weekly-review queued) > "$D/b.json"
check "drip skips needs-human and hold" 7 "$(wr_drip_pick 3 "$D/b.json")"
jq -s . <(issue 9 2026-12-01T00:00:00Z weekly-review queued) \
        <(issue 3 2026-12-01T00:00:00Z weekly-review queued) > "$D/c.json"
check "drip tie on created_at: lower number first" "3 9" "$(wr_drip_pick 5 "$D/c.json" | tr '\n' ' ' | sed 's/ $//')"
echo '[]' > "$D/e.json"
check "drip empty list" "" "$(wr_drip_pick 3 "$D/e.json")"
check "drip free 0" "" "$(wr_drip_pick 0 "$D/a.json")"

# overlap: a candidate is skipped when a file equals one in an open in-progress issue's files marker
# issuef <number> <created_at> <body> <label>...
issuef() {
  local n=$1 at=$2 b=$3; shift 3
  printf '%s\n' "$@" | jq -R . | jq -sc --argjson n "$n" --arg at "$at" --arg b "$b" \
    '{number: $n, created_at: $at, body: $b, labels: map({name: .})}'
}
jq -s . <(issuef 20 2026-12-01T00:00:00Z $'<!-- files: app/A.kt,app/B.kt -->' weekly-review in-progress) \
        <(issuef 21 2026-12-02T00:00:00Z $'<!-- files: app/B.kt,app/C.kt -->' weekly-review queued) \
        <(issuef 22 2026-12-03T00:00:00Z $'<!-- files: app/D.kt -->' weekly-review queued) \
        <(issuef 23 2026-12-04T00:00:00Z 'no marker here' weekly-review queued) > "$D/o1.json"
check "drip skips a bundle overlapping an in-progress one" "22 23" "$(wr_drip_pick 5 "$D/o1.json" | tr '\n' ' ' | sed 's/ $//')"
jq -s . <(issuef 20 2026-12-01T00:00:00Z 'no marker' weekly-review in-progress) \
        <(issuef 21 2026-12-02T00:00:00Z $'<!-- files: app/B.kt -->' weekly-review queued) > "$D/o2.json"
check "drip: an in-progress issue without a marker never blocks" "21" "$(wr_drip_pick 5 "$D/o2.json")"
jq -s . <(issuef 21 2026-12-02T00:00:00Z $'<!-- files: app/B.kt -->' weekly-review queued) \
        <(issuef 22 2026-12-03T00:00:00Z $'<!-- files: app/B.kt,app/E.kt -->' weekly-review queued) \
        <(issuef 23 2026-12-04T00:00:00Z $'<!-- files: app/E.kt -->' weekly-review queued) > "$D/o3.json"
check "drip: overlapping candidates in one batch: the older wins, a disjoint one still goes" "21 23" "$(wr_drip_pick 5 "$D/o3.json" | tr '\n' ' ' | sed 's/ $//')"

# the drip marks a dispatched bundle in-progress in the same edit that removes queued, so the next drip
# (which sees only the labels the first one left) skips an overlapping bundle
check "drip edit: queued off and in-progress on at dispatch" 1 "$(grep -c 'issue edit "$n" -R "$REPO" --remove-label queued --add-label in-progress' "$TESTS/../agent-issue-drip.sh")"
check "drip edit: a failed dispatch puts queued back and in-progress off" 1 "$(grep -c -- '--add-label queued --remove-label in-progress' "$TESTS/../agent-issue-drip.sh")"
jq -s . <(issuef 30 2026-12-01T00:00:00Z $'<!-- files: app/B.kt -->' weekly-review in-progress) \
        <(issuef 31 2026-12-02T00:00:00Z $'<!-- files: app/B.kt -->' weekly-review queued) > "$D/o4.json"
check "drip: a just-dispatched bundle (labels the drip leaves) blocks an overlapping candidate" "" "$(wr_drip_pick 5 "$D/o4.json")"

check "rejected: unmerged" 12 "$(wr_rejected_issue claude/issue-12 false)"
check "rejected: suffix branch" 12 "$(wr_rejected_issue claude/issue-12-retry false)"
check "rejected: merged" "" "$(wr_rejected_issue claude/issue-12 true)"
check "rejected: other branch" "" "$(wr_rejected_issue ci/foo false)"
check "rejected: multi-digit" 123 "$(wr_rejected_issue claude/issue-123 false)"

# the drip script removes in-progress from the issue of an agent PR closed unmerged
drip() {   # <merged>
  local f; f=$(mktemp -d)
  PATH="$TESTS:$PATH" FIXTURES="$f" PRINT_ONLY=true REPO=o/r MODE=off EVENT_HEAD_REF=claude/issue-12 \
    EVENT_MERGED="$1" bash "$TESTS/../agent-issue-drip.sh" 2>&1 || true
  rm -rf "$f"
}
check "drip: unmerged PR clears in-progress" 1 "$(drip false | grep -c 'issues/12/labels/in-progress' || true)"
check "drip: merged PR leaves in-progress" 0 "$(drip true | grep -c 'labels/in-progress' || true)"

# over budget: the drip dispatches nothing (40 loop transcripts in the last 24 h)
f=$(mktemp -d)
jq -nc --arg c "$(date -u +%Y-%m-%dT%H:%M:%SZ)" '{artifacts: [range(40) | {id: ., name: "claude-transcript-issue-\(.)", created_at: $c, expired: false}]}' >"$f/repo-artifacts.json"
out=$(PATH="$TESTS:$PATH" FIXTURES="$f" PRINT_ONLY=true REPO=o/r MODE=fix bash "$TESTS/../agent-issue-drip.sh" 2>&1 || true)
check "drip: over budget dispatches nothing" 1 "$(grep -c 'budget reached: dispatching nothing' <<<"$out" || true)"
check "drip: over budget does not dispatch" 0 "$(grep -c 'dispatched #' <<<"$out" || true)"
echo '{"artifacts":[]}' >"$f/repo-artifacts.json"
out=$(PATH="$TESTS:$PATH" FIXTURES="$f" PRINT_ONLY=true REPO=o/r MODE=fix bash "$TESTS/../agent-issue-drip.sh" 2>&1 || true)
check "drip: under budget carries on" 0 "$(grep -c 'budget reached' <<<"$out" || true)"
rm -rf "$f"

# --- wr_known / wr_filter_triage ---
NOW=2026-12-06T04:00:00Z
BOT="github-actions[bot]"
# kissue <number> <state> <state_reason|null> <closed_at|null> <author> <labels,comma> <body>
kissue() {
  jq -nc --argjson n "$1" --arg st "$2" --arg sr "$3" --arg ca "$4" --arg au "$5" --arg lb "$6" --arg b "$7" \
    '{number: $n, title: "T\($n)", state: $st, state_reason: (if $sr == "null" then null else $sr end),
      closed_at: (if $ca == "null" then null else $ca end), author: $au,
      labels: ($lb | split(",") | map(select(. != "") | {name: .})), body: $b}'
}
BODY=$'<!-- weekly-review-id: b-one -->\n<!-- weekly-review-kind: bundle -->\n<!-- weekly-review-finding: f-a -->\n<!-- weekly-review-finding: f-b -->\ntext'
jq -s . <(kissue 10 open null null "$BOT" "weekly-review,queued" "$BODY") > "$D/k1.json"
check "known parses markers" '{"number":10,"id":"b-one","title":"T10","kind":"bundle","finding_ids":["f-a","f-b"],"open":true,"rejected":false,"closed_at":null,"needs_human":false}' "$(wr_known "$D/k1.json" | jq -c '.[0]')"
jq -s . <(kissue 10 open null null someone "weekly-review" "$BODY") > "$D/k2.json"
check "foreign-author markers ignored" '[]' "$(wr_known "$D/k2.json" | jq -c .)"
jq -s . <(kissue 11 open null null "$BOT" "" "no marker here") > "$D/k3.json"
check "no id marker skipped" '[]' "$(wr_known "$D/k3.json" | jq -c .)"
jq -s . <(kissue 12 open null null "$BOT" "" $'<!-- weekly-review-id: h-one -->') > "$D/k4.json"
check "missing kind defaults to bundle" bundle "$(wr_known "$D/k4.json" | jq -r '.[0].kind')"
jq -s . <(kissue 13 closed completed 2026-12-01T00:00:00Z "$BOT" "" $'<!-- weekly-review-id: x -->') \
        <(kissue 14 closed not_planned 2026-12-01T00:00:00Z "$BOT" "" $'<!-- weekly-review-id: y -->') \
        <(kissue 15 closed completed 2026-12-01T00:00:00Z "$BOT" "needs-human" $'<!-- weekly-review-id: z -->\n<!-- weekly-review-kind: held -->') > "$D/k5.json"
check "rejected: not_planned or needs-human when closed" "false true true" "$(wr_known "$D/k5.json" | jq -r '[.[].rejected] | map(tostring) | join(" ")')"
check "needs_human flag and held kind" "true held" "$(wr_known "$D/k5.json" | jq -r '.[2] | "\(.needs_human) \(.kind)"')"
jq -s . <(kissue 16 closed completed 2026-12-01T00:00:00Z "$BOT" "weekly-review,needs-human" $'<!-- weekly-review-id: w -->\n<!-- weekly-review-kind: bundle -->') > "$D/k5b.json"
check "bundle closed as completed with needs-human: not rejected" false "$(wr_known "$D/k5b.json" | jq -r '.[0].rejected')"

# known item <id> <open> <rejected> <closed_at> [finding_id...]
kitem() {
  local id=$1 op=$2 rj=$3 ca=$4; shift 4
  printf '%s\n' "$@" | jq -R . | jq -sc --arg id "$id" --argjson op "$op" --argjson rj "$rj" --arg ca "$ca" \
    '{number: 1, id: $id, kind: "bundle", finding_ids: map(select(. != "")), open: $op, rejected: $rj,
      closed_at: (if $ca == "null" then null else $ca end), needs_human: false}'
}
# triage <bundle-id>... : triage with those bundles (finding id f-<id>) and no held items
mktriage() {
  printf '%s\n' "$@" | jq -R . | jq -sc '{summary_markdown: "s",
    bundles: map({id: ., title: ("T " + .), finding_ids: ["f-" + .]}), held_back: []}'
}
ids() { jq -r "[.$1[].id] | join(\" \")"; }

mktriage a b > "$D/t1.json"
jq -s . <(kitem a true false null) > "$D/n1.json"
out=$(wr_filter_triage "$D/t1.json" "$D/n1.json" "$NOW")
check "open id drops bundle" "b" "$(echo "$out" | ids bundles)"
check "dropped entry has id, title, reason" '{"id":"a","title":"T a","reason":"already known (open or recently rejected)"}' "$(echo "$out" | jq -c '.dropped[0]')"
check "other triage fields kept" s "$(echo "$out" | jq -r .summary_markdown)"

jq -s . <(kitem old true false null f-b) > "$D/n2.json"
check "finding-id overlap drops bundle" "a" "$(wr_filter_triage "$D/t1.json" "$D/n2.json" "$NOW" | ids bundles)"
jq -s . <(kitem a false true 2026-11-06T04:00:00Z) > "$D/n3.json"
check "rejected 30 days ago drops" "b" "$(wr_filter_triage "$D/t1.json" "$D/n3.json" "$NOW" | ids bundles)"
jq -s . <(kitem a false true 2026-08-28T04:00:00Z) > "$D/n4.json"
check "rejected 100 days ago kept" "a b" "$(wr_filter_triage "$D/t1.json" "$D/n4.json" "$NOW" | ids bundles)"
jq -s . <(kitem a false false 2026-12-01T00:00:00Z) > "$D/n5.json"
check "completed (closed, not rejected) kept" "a b" "$(wr_filter_triage "$D/t1.json" "$D/n5.json" "$NOW" | ids bundles)"

mktriage a b c d > "$D/t2.json"
out=$(wr_filter_triage "$D/t2.json" "$D/e.json" "$NOW")
check "no cap: every new bundle kept, in order" "a b c d" "$(echo "$out" | ids bundles)"
check "no cap: nothing dropped" 0 "$(echo "$out" | jq '.dropped | length')"

jq -nc '{summary_markdown: "s", bundles: [],
  held_back: [{id: "h1", title: "H1"}, {id: "h2", title: "H2", finding_ids: ["f-x"]}, {id: "h3", title: "H3"},
              {id: "h4", title: "H4"}, {id: "h5", title: "H5"}, {id: "h6", title: "H6"}]}' > "$D/t3.json"
jq -s . <(kitem h1 true false null) <(kitem q true false null f-x) > "$D/n6.json"
out=$(wr_filter_triage "$D/t3.json" "$D/n6.json" "$NOW")
check "held_back deduped, not capped" "h3 h4 h5 h6" "$(echo "$out" | ids held_back)"
check "held_back known by id or finding id dropped" "h1,h2" "$(echo "$out" | jq -r '[.dropped[].id] | join(",")')"

jq -nc '{summary_markdown: "s",
  bundles: [{id: "a", title: "A", finding_ids: ["f1"]}, {id: "a", title: "A again", finding_ids: ["f9"]},
            {id: "b", title: "B", finding_ids: ["f1", "f2"]}, {id: "c", title: "C", finding_ids: ["f3"]}],
  held_back: [{id: "h1", title: "H1", finding_ids: ["f3"]}, {id: "c", title: "Hc", finding_ids: []},
              {id: "h2", title: "H2", finding_ids: ["f4"]}]}' > "$D/t4.json"
out=$(wr_filter_triage "$D/t4.json" "$D/e.json" "$NOW")
check "dedupe in triage: bundles keep first by id or finding id" "a c" "$(echo "$out" | ids bundles)"
check "dedupe in triage: held overlapping a kept bundle dropped" "h2" "$(echo "$out" | ids held_back)"
check "dedupe in triage: reason" "A again,B,H1,Hc" "$(echo "$out" | jq -r '[.dropped[] | select(.reason == "duplicate in this triage") | .title] | join(",")')"
jq -nc '{summary_markdown: "s", bundles: [],
  held_back: [{id: "new-id", title: "N", finding_ids: ["old-f"]}, {id: "other", title: "O", finding_ids: ["z"]}]}' > "$D/t5.json"
jq -s . <(kitem old-held false true 2026-11-20T00:00:00Z old-f) > "$D/n7.json"
check "held: new id with finding id of a rejected item dropped" "other" "$(wr_filter_triage "$D/t5.json" "$D/n7.json" "$NOW" | ids held_back)"

# --- hardening: null labels ---
jq -s . <(kissue 16 open null null "$BOT" "" $'<!-- weekly-review-id: nl -->' | jq -c '.labels = null')> "$D/k6.json"
check "known tolerates null labels" "nl" "$(wr_known "$D/k6.json" | jq -r '.[0].id')"

# --- wr_normalize_gh_issues / wr_last_summary_sha ---
# ghissue <number> <state> <stateReason> <login> <is_bot> <createdAt> <body>
ghissue() {
  jq -nc --argjson n "$1" --arg st "$2" --arg sr "$3" --arg lg "$4" --argjson bot "$5" --arg ca "$6" --arg b "$7" \
    '{number: $n, title: "G\($n)", state: $st, stateReason: $sr, closedAt: null, createdAt: $ca,
      author: {is_bot: $bot, login: $lg}, labels: [], body: $b}'
}
jq -s . <(ghissue 1 CLOSED NOT_PLANNED app/github-actions true 2026-01-01T00:00:00Z x) \
        <(ghissue 2 OPEN "" app/claude true 2026-01-02T00:00:00Z x) \
        <(ghissue 3 OPEN "" someone false 2026-01-03T00:00:00Z x) > "$D/g1.json"
wr_normalize_gh_issues "$D/g1.json" > "$D/g1n.json"
check "normalize maps app/github-actions to github-actions[bot]" "github-actions[bot]" "$(jq -r '.[0].author' "$D/g1n.json")"
check "normalize carries title" "G1" "$(jq -r '.[0].title' "$D/g1n.json")"
check "normalize keeps foreign bot app/claude as claude[bot]" "claude[bot] someone" "$(jq -r '[.[1].author, .[2].author] | join(" ")' "$D/g1n.json")"
check "normalize state/stateReason lowercase, empty stateReason null" "closed not_planned open null" \
  "$(jq -r '"\(.[0].state) \(.[0].state_reason) \(.[1].state) \(.[1].state_reason)"' "$D/g1n.json")"
jq -s . <(ghissue 1 OPEN "" app/claude true 2026-01-01T00:00:00Z $'<!-- weekly-review-id: q -->') > "$D/g2.json"
check "wr_known ignores normalized foreign bot" '[]' "$(wr_normalize_gh_issues "$D/g2.json" | jq -s '.[0]' | wr_known /dev/stdin | jq -c .)"
check "wr_known accepts normalized actions bot" q "$(jq -s . <(ghissue 1 OPEN "" app/github-actions true 2026-01-01T00:00:00Z $'<!-- weekly-review-id: q -->') | wr_normalize_gh_issues /dev/stdin > "$D/g3.json"; wr_known "$D/g3.json" | jq -r '.[0].id')"

jq -s . <(ghissue 1 CLOSED "" app/github-actions true 2026-01-01T00:00:00Z '<!-- weekly-review-summary sha: abc1234 -->') \
        <(ghissue 2 OPEN "" someone false 2026-03-01T00:00:00Z '<!-- weekly-review-summary sha: deadbee -->') \
        <(ghissue 3 OPEN "" app/github-actions true 2026-02-01T00:00:00Z '<!-- weekly-review-summary sha: 0123abc -->') \
        <(ghissue 4 OPEN "" app/github-actions true 2026-04-01T00:00:00Z 'no marker') > "$D/g4.json"
check "last sha: newest bot summary wins, foreign author ignored" 0123abc "$(wr_last_summary_sha "$D/g4.json")"
check "last sha: none gives empty" "" "$(wr_last_summary_sha "$D/e.json")"

# --- bodies ---
bundle=$(jq -nc '{id: "x", title: "T", angles: ["a1", "a2"], expected_risk: "Low", why: "W", finding_ids: ["f1", "f2"],
  findings: [{files: ["a.kt:3", "b.kt:9"], problem: "P", suggested_fix: "S"}, {files: ["c.kt:1"], problem: "P2", suggested_fix: "S2"}],
  acceptance: "- [ ] done", out_of_scope: "nothing"}')
bb=$(wr_bundle_body "$bundle" "https://run/1")
check "bundle body has id marker" 1 "$(grep -cxF '<!-- weekly-review-id: x -->' <<<"$bb")"
check "bundle body has kind marker" 1 "$(grep -cxF '<!-- weekly-review-kind: bundle -->' <<<"$bb")"
check "bundle body has one finding marker per finding" 2 "$(grep -c '^<!-- weekly-review-finding: ' <<<"$bb")"
check "bundle body lists files as path:line" 1 "$(grep -cF '`a.kt:3`, `b.kt:9`' <<<"$bb")"
check "bundle body has files marker, paths without lines" 1 "$(grep -cxF '<!-- files: a.kt,b.kt,c.kt -->' <<<"$bb")"
check "bundle body has footer" 1 "$(grep -cF 'Filed by the weekly project review; the agent loop picks it up when a slot is free. Close as not planned to reject.' <<<"$bb")"
held=$(jq -nc '{id: "h1", title: "H", reason: "R", files: ["x.kt"], what_the_owner_must_decide: "D", finding_ids: ["hf1", "hf2"]}')
hb=$(wr_held_body "$held" "")
check "held body has one finding marker per finding" 2 "$(grep -c '^<!-- weekly-review-finding: hf[12] -->$' <<<"$hb")"
check "held body markers read back by wr_known" "h1 held hf1,hf2" \
  "$(jq -s . <(kissue 30 open null null "$BOT" "weekly-review,needs-human" "$hb") > "$D/k7.json"; wr_known "$D/k7.json" | jq -r '.[0] | "\(.id) \(.kind) \(.finding_ids | join(","))"')"
check "held body has kind held" 1 "$(grep -cxF '<!-- weekly-review-kind: held -->' <<<"$hb")"
check "held body has footer" 1 "$(grep -cF 'remove `needs-human` and add `queued`. Close as not planned to reject.' <<<"$hb")"
jq -nc '{summary_markdown: "SUM", dropped: [{id: "d", title: "DT", reason: "already known"}], missing_angles: ["perf"]}' > "$D/s.json"
echo '[{"number": 7, "title": "T", "kind": "bundle"}]' > "$D/f.json"
sb=$(wr_summary_body "$D/s.json" "$D/f.json" abc1234 "https://run/1")
check "summary has sha marker" 1 "$(grep -cxF '<!-- weekly-review-summary sha: abc1234 -->' <<<"$sb")"
check "summary lists filed, dropped, missing angles" "3" "$(grep -cE '#7 T|already known|- perf' <<<"$sb")"
check "summary without sha has no marker" 0 "$(wr_summary_body "$D/s.json" "$D/f.json" "" "" | grep -c 'weekly-review-summary')"

# --- publish script (PRINT_ONLY, fake gh) ---
mkdir "$D/fx" "$D/pub"
echo '[]' > "$D/pub/known.json"
pub() {   # <triage.json>: planned commands on stderr
  local rc=0
  PRINT_ONLY=true REPO=o/r OWNER=me HEAD_SHA=abc1234 RUN_LINK=https://run/1 FIXTURES="$D/fx" PATH="$TESTS:$PATH" \
    "$TESTS/../weekly-review-publish.sh" "$D/pub" "$1" 2>"$D/err" >/dev/null || rc=$?
  cat "$D/err"; return "$rc"
}
echo '{"summary_markdown": 1}' > "$D/bad.json"
out=$(pub "$D/bad.json")
check "invalid triage: exactly one create" 1 "$(grep -c 'would run: gh issue create' <<<"$out")"
check "invalid triage: it is the summary" 1 "$(grep 'would run: gh issue create' <<<"$out" | grep -c -- '--label weekly-review-summary')"
check "invalid triage: no sha marker" 0 "$(grep -c 'weekly-review-summary sha:' <<<"$out")"
check "invalid triage: says nothing was filed" 1 "$(grep -c 'The triage produced no result; nothing was filed.' <<<"$out")"
jq -nc --argjson b "$bundle" --argjson h "$held" '{summary_markdown: "S", bundles: [$b, ($b | .id = "y" | .finding_ids = ["f3"])], held_back: [$h]}' > "$D/ok.json"
out=$(pub "$D/ok.json")
check "valid triage: 2 bundle creates" 2 "$(grep 'would run: gh issue create' <<<"$out" | grep -c -- '--label queued')"
check "valid triage: 1 held create" 1 "$(grep 'would run: gh issue create' <<<"$out" | grep -c -- '--label needs-human --assignee me')"
check "valid triage: 1 summary create" 1 "$(grep 'would run: gh issue create' <<<"$out" | grep -c -- '--label weekly-review-summary')"
check "valid triage: 4 creates in all" 4 "$(grep -c 'would run: gh issue create' <<<"$out")"
echo '{"summary_markdown": "S", "bundles": [], "held_back": []}' > "$D/none.json"
# publish re-checks existing issues: an open bundle "x" that prepare's known.json doesn't have
jq -s . <(ghissue 40 OPEN "" app/github-actions true 2026-12-06T05:00:00Z $'<!-- weekly-review-id: x -->\n<!-- weekly-review-kind: bundle -->') > "$D/fx/issue-list.json"
out=$(pub "$D/ok.json")
rm "$D/fx/issue-list.json"
check "re-run: bundle open since prepare not filed again" 1 "$(grep 'would run: gh issue create' <<<"$out" | grep -c -- '--label queued')"
check "re-run: it is listed as dropped" 1 "$(grep 'would run: gh issue create' <<<"$out" | grep -c '`x`): already known')"
mkdir "$D/fx2" "$D/pub2"
echo 'not json' > "$D/fx2/issue-list.json"
jq -s . <(kitem y true false null) > "$D/pub2/known.json"
rc=0
out=$(PRINT_ONLY=true REPO=o/r OWNER=me FIXTURES="$D/fx2" PATH="$TESTS:$PATH" "$TESTS/../weekly-review-publish.sh" "$D/pub2" "$D/ok.json" 2>&1 >/dev/null) || rc=$?
check "re-check fails: falls back to prepare's known.json" 1 "$(grep 'would run: gh issue create' <<<"$out" | grep -c -- '--label queued')"
check "re-check fails: warns" 1 "$(grep -c '::warning::.*known.json' <<<"$out")"
jq -nc --arg big "$(head -c 70000 /dev/zero | tr '\0' x)" --argjson b "$bundle" '{summary_markdown: $big, bundles: [$b], held_back: []}' > "$D/bigsum.json"
check "summary body capped" 1 "$(pub "$D/bigsum.json" | grep -- '--label weekly-review-summary' | grep -c '_(truncated)_')"
echo '{"missing_angles": ["performance", "tests"]}' > "$D/miss.json"
out=$(pub "$D/miss.json")
check "invalid triage: lists missing angles" 1 "$(grep 'would run: gh issue create' <<<"$out" | grep -c 'Angles that produced nothing.*- performance.*- tests')"
check "nothing to file: posts nothing" 0 "$(pub "$D/none.json" | grep -c 'would run')"

# all-known run still posts a summary, with counts
jq -s . <(ghissue 41 OPEN "" app/github-actions true 2026-12-06T05:00:00Z $'<!-- weekly-review-id: x -->') \
        <(ghissue 42 OPEN "" app/github-actions true 2026-12-06T05:00:00Z $'<!-- weekly-review-id: y -->') \
        <(ghissue 43 OPEN "" app/github-actions true 2026-12-06T05:00:00Z $'<!-- weekly-review-id: h1 -->') > "$D/fx/issue-list.json"
out=$(pub "$D/ok.json")
rm "$D/fx/issue-list.json"
check "all-known run still posts a summary" 1 "$(grep 'would run: gh issue create' <<<"$out" | grep -c -- '--label weekly-review-summary')"
check "all-known run: no bundle or held created" 1 "$(grep -c 'would run: gh issue create' <<<"$out")"
check "all-known run: summary says 3 known" 1 "$(grep 'would run: gh issue create' <<<"$out" | grep -c 'Already known: 3')"
out=$(pub "$D/ok.json")
check "summary counts equal filed bundles" 1 "$(grep -- '--label weekly-review-summary' <<<"$out" | grep -c 'Filed: 2 bundles, 1 held back. Already known: 0. For the owner: 0.')"
check "bundle issue carries the files marker" 2 "$(grep -- '--label queued' <<<"$out" | grep -c '<!-- files: a.kt,b.kt,c.kt -->')"
# .github suggestions go to the owner section, not into a bundle
jq -nc --argjson b "$bundle" '{summary_markdown: "S", held_back: [], bundles: [
  ($b | .id = "gh" | .title = "Pin action" | .finding_ids = ["g1"] | .findings = [{files: [".github/workflows/ci.yml:3", "CLAUDE.md"], problem: "PINPROB", suggested_fix: "PINFIX"}]),
  ($b | .id = "mixed" | .title = "Mixed" | .finding_ids = ["g2"] | .findings = [{files: [".github/a.yml", "app/X.kt:1"], problem: "P", suggested_fix: "S"}])]}' > "$D/own.json"
echo '[{"pr": 9, "merged_at": "2026-12-08T10:00:00Z", "path": ".claude/skills/x.md", "line": 4, "text": "tighten the wording"}]' > "$D/pub/owner-suggestions.json"
out=$(pub "$D/own.json")
rm "$D/pub/owner-suggestions.json"
check ".github suggestion goes to the owner section" 1 "$(grep -- '--label weekly-review-summary' <<<"$out" | grep -c 'For the owner.*PINPROB.*PINFIX')"
check "owner section keeps a collected suggestion verbatim" 1 "$(grep -- '--label weekly-review-summary' <<<"$out" | grep -c 'tighten the wording')"
check ".github-only bundle is not filed, the mixed one is" 1 "$(grep -- '--label queued' <<<"$out" | grep -c -- 'weekly-review-id: mixed')"
check "owner count in the summary" 1 "$(grep -- '--label weekly-review-summary' <<<"$out" | grep -c 'For the owner: 2.')"
echo '[{"pr": 9, "merged_at": "2026-12-08T10:00:00Z", "path": "CLAUDE.md", "line": null, "text": "hide <!-- the rest of the summary @claude"}]' > "$D/pub/owner-suggestions.json"
out=$(pub "$D/ok.json")
rm "$D/pub/owner-suggestions.json"
check "owner suggestion: no raw comment opener, no raw mention" 0 "$(grep -- '--label weekly-review-summary' <<<"$out" | grep -c 'hide <!--\|@claude')"
check "owner suggestion: the rest of the text is kept" 1 "$(grep -- '--label weekly-review-summary' <<<"$out" | grep -c 'hide &lt;!-- the rest of the summary')"
# collect splits owner-path suggestions out
echo '[{"pr":1,"path":".github/x.yml","line":1,"text":"a"},{"pr":2,"path":"app/A.kt","line":null,"text":"b"},{"pr":3,"path":"CLAUDE.md","line":null,"text":"c"},{"pr":4,"path":"design/v17/a.md","line":2,"text":"d"},{"pr":5,"path":"app/.github-x.kt","line":2,"text":"e"}]' > "$D/sp.json"
check "split: owner paths" "1 3 4" "$(wr_split_owner_suggestions "$D/sp.json" | jq -r '[.owner[].pr] | join(" ")')"
check "split: the rest" "2 5" "$(wr_split_owner_suggestions "$D/sp.json" | jq -r '[.rest[].pr] | join(" ")')"

# --- sanitize / cap / failure tolerance ---
jq -nc '{summary_markdown: "S", held_back: [{id: "!!!", title: "gone", reason: "r", files: [], what_the_owner_must_decide: "d"}, "junk"],
  bundles: [{id: "Fix_Logger.leak-->\n<!-- weekly-review-finding: victim", title: "multi\nline  ", angles: [], expected_risk: "Low", why: "w",
             finding_ids: ["Logger.Leak", "__", "a b"], findings: [], acceptance: "a", out_of_scope: "o"}]}' > "$D/dirty.json"
wr_sanitize_triage "$D/dirty.json" > "$D/clean.json"
check "sanitize: id slug" "fix-logger-leak-weekly-review-finding-victim" "$(jq -r '.bundles[0].id' "$D/clean.json")"
check "sanitize: finding ids slugged, empty dropped" "logger-leak a-b" "$(jq -r '.bundles[0].finding_ids | join(" ")' "$D/clean.json")"
check "sanitize: title flattened" "multi line" "$(jq -r '.bundles[0].title' "$D/clean.json")"
check "sanitize: empty-id item and junk dropped" 0 "$(jq '.held_back | length' "$D/clean.json")"
check "sanitize: rendered body has no forged marker" 0 "$(wr_bundle_body "$(jq -c '.bundles[0]' "$D/clean.json")" "" | grep -c 'finding: victim')"
check "sanitize: missing finding_ids default" '[]' "$(jq -nc '{bundles: [{id: "a", title: "t"}], held_back: []}' > "$D/nf.json"; wr_sanitize_triage "$D/nf.json" | jq -c '.bundles[0].finding_ids')"
jq -nc '{summary_markdown: "ping @claude", next_candidates: [{title: "@Composable n", why: "w"}],
  bundles: [{id: "m", title: "Fix @Composable and @claude", angles: [], expected_risk: "Low",
             why: "see @Composable\n<!-- weekly-review-finding: forged -->", finding_ids: ["m1"],
             findings: [{files: ["a.kt:1"], problem: "@Inject <!-- x -->", suggested_fix: "s"}], acceptance: "a", out_of_scope: "o"}],
  held_back: [{id: "hm", title: "H @claude", reason: "@claude look", files: [], what_the_owner_must_decide: "d"}]}' > "$D/at.json"
wr_sanitize_triage "$D/at.json" > "$D/atc.json"
check "sanitize: no raw @word left anywhere" 0 "$(jq -r '.. | strings' "$D/atc.json" | grep -cE '@[A-Za-z0-9_-]' || true)"
check "sanitize: @ kept, zero-width space after it" 1 "$(jq -r '.bundles[0].title' "$D/atc.json" | grep -c $'@\xe2\x80\x8bComposable')"
check "sanitize: no comment opener left" 0 "$(jq -r '.. | strings' "$D/atc.json" | grep -c '<!--' || true)"
check "sanitize: forged finding marker not in rendered body" 0 "$(wr_bundle_body "$(jq -c '.bundles[0]' "$D/atc.json")" "" | grep -c '^<!-- weekly-review-finding: forged')"
check "sanitize: rendered body keeps real markers" 1 "$(wr_bundle_body "$(jq -c '.bundles[0]' "$D/atc.json")" "" | grep -cxF '<!-- weekly-review-finding: m1 -->')"
check "sanitize: held missing finding_ids default" '[]' "$(jq -c '.held_back[0].finding_ids' "$D/atc.json")"
big=$(head -c 70000 /dev/zero | tr '\0' x)
capped=$(wr_cap_body "$big")
check "cap: truncated with note" "_(truncated)_" "$(tail -n 1 <<<"$capped")"
check "cap: short body untouched" "hi" "$(wr_cap_body hi)"
check "cap: length bounded" 1 "$([ "${#capped}" -le 60020 ] && echo 1 || echo 0)"

# one malformed bundle must not stop the summary; the run still ends red
jq -nc --argjson b "$bundle" '{summary_markdown: "S", bundles: [{id: "bad", title: "Bad"}, $b], held_back: []}' > "$D/part.json"
rc=0; out=$(pub "$D/part.json") || rc=$?
check "partial: good bundle and summary still created" 2 "$(grep -c 'would run: gh issue create' <<<"$out")"
check "partial: summary lists the failure" 1 "$(grep -c 'Failed to file' <<<"$out")"
check "partial: exit non-zero" 1 "$rc"

# consider items from the Claude review summary comments of merged PRs
bot='{"login":"app/github-actions","is_bot":true}'
body=$'<!-- claude-pr-review -->\n## Findings\n### Kotlin\n**consider** `app/A.kt:43` — same size set twice → drop one.\n- **consider** `app/B.kt` — unused tokens → remove.\n**should-fix** `app/C.kt:9` — x → y\nWe could consider **consider** `app/D.kt:1` — mid-line'
jq -n --argjson bot "$bot" --arg b "$body" --arg crlf "$(printf '<!-- claude-pr-review -->\r\n**consider** `app/E.kt:7` — crlf case → fix.\r\n')" '[
  {pr: 124, merged_at: "2026-12-08T10:00:00Z", comments: [
    {author: {login: "mallory", is_bot: false}, body: "<!-- claude-pr-review -->\n**consider** `app/X.kt:1` — fake"},
    {author: $bot, body: $b}]},
  {pr: 119, merged_at: "2026-12-07T10:00:00Z", comments: [{author: $bot, body: $crlf}]},
  {pr: 118, merged_at: "2026-12-07T09:00:00Z", comments: [{author: $bot, body: "<!-- claude-pr-review -->\nNo findings."}]},
  {pr: 116, merged_at: "2026-12-07T07:00:00Z", comments: [{author: {login: "github-actions[bot]", is_bot: true}, body: "<!-- claude-pr-review -->\n**consider** `app/F.kt:2` — rest shape → ok."}]},
  {pr: 115, merged_at: "2026-12-07T06:00:00Z", comments: [{author: $bot, body: "Quoting the marker <!-- claude-pr-review -->\n**consider** `app/G.kt:3` — quoted → ignore."}]},
  {pr: 117, merged_at: "2026-12-07T08:00:00Z", comments: []}
]' > "$D/sugg.json"
check "consider: only bot marker comment, only consider lines" "124 app/A.kt 43|124 app/B.kt null|119 app/E.kt 7|116 app/F.kt 2" \
  "$(wr_consider_items "$D/sugg.json" 40 | jq -r 'map("\(.pr) \(.path) \(.line)") | join("|")')"
check "consider: text without severity or CR" "crlf case → fix." \
  "$(wr_consider_items "$D/sugg.json" 40 | jq -r '.[2].text')"
check "consider: cap keeps newest" "124 124" \
  "$(wr_consider_items "$D/sugg.json" 2 2>/dev/null | jq -r 'map(.pr) | join(" ")')"
check "consider: cap warns" "warning: 2 consider items dropped (cap 2)" \
  "$(wr_consider_items "$D/sugg.json" 2 2>&1 >/dev/null)"
echo '[]' > "$D/sugg0.json"
check "consider: no PRs" "[]" "$(wr_consider_items "$D/sugg0.json" 40 | jq -c .)"
check "since: commit time" "2026-12-05T04:00:00Z" "$(wr_suggestions_since 2026-12-05T04:00:00Z 2026-12-12T04:00:00Z)"
check "since: fallback 7 days" "2026-12-05T04:00:00Z" "$(wr_suggestions_since '' 2026-12-12T04:00:00Z)"

echo "$pass passed, $fail failed"
[ "$fail" -eq 0 ]
