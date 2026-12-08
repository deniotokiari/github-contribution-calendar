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

# known item <id> <open> <rejected> <closed_at> [finding_id...]
kitem() {
  local id=$1 op=$2 rj=$3 ca=$4; shift 4
  printf '%s\n' "$@" | jq -R . | jq -sc --arg id "$id" --argjson op "$op" --argjson rj "$rj" --arg ca "$ca" \
    '{number: 1, id: $id, kind: "bundle", finding_ids: map(select(. != "")), open: $op, rejected: $rj,
      closed_at: (if $ca == "null" then null else $ca end), needs_human: false}'
}
# triage <bundle-id>... : triage with those bundles (finding id f-<id>) and no held items
mktriage() {
  printf '%s\n' "$@" | jq -R . | jq -sc '{summary_markdown: "s", next_candidates: [],
    bundles: map({id: ., title: ("T " + .), finding_ids: ["f-" + .]}), held_back: []}'
}
ids() { jq -r "[.$1[].id] | join(\" \")"; }

mktriage a b > "$D/t1.json"
jq -s . <(kitem a true false null) > "$D/n1.json"
out=$(wr_filter_triage "$D/t1.json" "$D/n1.json" 3 "$NOW")
check "open id drops bundle" "b" "$(echo "$out" | ids bundles)"
check "dropped entry has id, title, reason" '{"id":"a","title":"T a","reason":"already known (open or recently rejected)"}' "$(echo "$out" | jq -c '.dropped[0]')"
check "other triage fields kept" s "$(echo "$out" | jq -r .summary_markdown)"

jq -s . <(kitem old true false null f-b) > "$D/n2.json"
check "finding-id overlap drops bundle" "a" "$(wr_filter_triage "$D/t1.json" "$D/n2.json" 3 "$NOW" | ids bundles)"
jq -s . <(kitem a false true 2026-11-06T04:00:00Z) > "$D/n3.json"
check "rejected 30 days ago drops" "b" "$(wr_filter_triage "$D/t1.json" "$D/n3.json" 3 "$NOW" | ids bundles)"
jq -s . <(kitem a false true 2026-08-28T04:00:00Z) > "$D/n4.json"
check "rejected 100 days ago kept" "a b" "$(wr_filter_triage "$D/t1.json" "$D/n4.json" 3 "$NOW" | ids bundles)"
jq -s . <(kitem a false false 2026-12-01T00:00:00Z) > "$D/n5.json"
check "completed (closed, not rejected) kept" "a b" "$(wr_filter_triage "$D/t1.json" "$D/n5.json" 3 "$NOW" | ids bundles)"

mktriage a b c d > "$D/t2.json"
out=$(wr_filter_triage "$D/t2.json" "$D/e.json" 3 "$NOW")
check "cap 3 keeps first 3" "a b c" "$(echo "$out" | ids bundles)"
check "cap overflow dropped as over cap" "d over cap" "$(echo "$out" | jq -r '.dropped[0] | "\(.id) \(.reason)"')"
check "slots below 3 respected" "a" "$(wr_filter_triage "$D/t2.json" "$D/e.json" 1 "$NOW" | ids bundles)"
check "slots 0 keeps none" "" "$(wr_filter_triage "$D/t2.json" "$D/e.json" 0 "$NOW" | ids bundles)"

jq -nc '{summary_markdown: "s", next_candidates: [], bundles: [],
  held_back: [{id: "h1", title: "H1"}, {id: "h2", title: "H2", finding_ids: ["f-x"]}, {id: "h3", title: "H3"},
              {id: "h4", title: "H4"}, {id: "h5", title: "H5"}]}' > "$D/t3.json"
jq -s . <(kitem h1 true false null) <(kitem q true false null f-x) > "$D/n6.json"
out=$(wr_filter_triage "$D/t3.json" "$D/n6.json" 3 "$NOW")
check "held_back deduped and capped at 3" "h3 h4 h5" "$(echo "$out" | ids held_back)"
check "held_back works without finding_ids" "h3 h4 h5" "$(wr_filter_triage "$D/t3.json" "$D/n6.json" 0 "$NOW" | ids held_back)"

jq -nc '{summary_markdown: "s", next_candidates: [],
  bundles: [{id: "a", title: "A", finding_ids: ["f1"]}, {id: "a", title: "A again", finding_ids: ["f9"]},
            {id: "b", title: "B", finding_ids: ["f1", "f2"]}, {id: "c", title: "C", finding_ids: ["f3"]}],
  held_back: [{id: "h1", title: "H1", finding_ids: ["f3"]}, {id: "c", title: "Hc", finding_ids: []},
              {id: "h2", title: "H2", finding_ids: ["f4"]}]}' > "$D/t4.json"
out=$(wr_filter_triage "$D/t4.json" "$D/e.json" 3 "$NOW")
check "dedupe in triage: bundles keep first by id or finding id" "a c" "$(echo "$out" | ids bundles)"
check "dedupe in triage: held overlapping a kept bundle dropped" "h2" "$(echo "$out" | ids held_back)"
check "dedupe in triage: reason" "A again,B,H1,Hc" "$(echo "$out" | jq -r '[.dropped[] | select(.reason == "duplicate in this triage") | .title] | join(",")')"
jq -nc '{summary_markdown: "s", next_candidates: [], bundles: [],
  held_back: [{id: "new-id", title: "N", finding_ids: ["old-f"]}, {id: "other", title: "O", finding_ids: ["z"]}]}' > "$D/t5.json"
jq -s . <(kitem old-held false true 2026-11-20T00:00:00Z old-f) > "$D/n7.json"
check "held: new id with finding id of a rejected item dropped" "other" "$(wr_filter_triage "$D/t5.json" "$D/n7.json" 3 "$NOW" | ids held_back)"

# --- hardening: null labels, negative slots ---
jq -s . <(kissue 16 open null null "$BOT" "" $'<!-- weekly-review-id: nl -->' | jq -c '.labels = null')> "$D/k6.json"
check "known tolerates null labels" "nl" "$(wr_known "$D/k6.json" | jq -r '.[0].id')"
check "negative slots keep no bundles" "" "$(wr_filter_triage "$D/t2.json" "$D/e.json" -1 "$NOW" | ids bundles)"

# --- wr_review_slots ---
kb() { kitem "$1" "$2" false null | jq -c --argjson nh "$3" --arg k "$4" '.needs_human = $nh | .kind = $k'; }
jq -s . <(kb a true false bundle) <(kb b true true bundle) <(kb c true false held) <(kb d false false bundle) <(kb e true true held) > "$D/s1.json"
check "slots subtract open items without needs-human, any kind" 1 "$(wr_review_slots 3 "$D/s1.json")"
jq -s . <(kb a true false bundle) <(kb b true false bundle) <(kb c true false bundle) <(kb d true false bundle) > "$D/s2.json"
check "slots floor 0" 0 "$(wr_review_slots 3 "$D/s2.json")"
check "slots empty known" 3 "$(wr_review_slots 3 "$D/e.json")"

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
check "bundle body has footer" 1 "$(grep -cF 'Filed by the weekly project review; the agent loop picks it up when a slot is free. Close as not planned to reject.' <<<"$bb")"
held=$(jq -nc '{id: "h1", title: "H", reason: "R", files: ["x.kt"], what_the_owner_must_decide: "D", finding_ids: ["hf1", "hf2"]}')
hb=$(wr_held_body "$held" "")
check "held body has one finding marker per finding" 2 "$(grep -c '^<!-- weekly-review-finding: hf[12] -->$' <<<"$hb")"
check "held body markers read back by wr_known" "h1 held hf1,hf2" \
  "$(jq -s . <(kissue 30 open null null "$BOT" "weekly-review,needs-human" "$hb") > "$D/k7.json"; wr_known "$D/k7.json" | jq -r '.[0] | "\(.id) \(.kind) \(.finding_ids | join(","))"')"
check "held body has kind held" 1 "$(grep -cxF '<!-- weekly-review-kind: held -->' <<<"$hb")"
check "held body has footer" 1 "$(grep -cF 'remove `needs-human` and add `queued`. Close as not planned to reject.' <<<"$hb")"
jq -nc '{summary_markdown: "SUM", next_candidates: [{title: "N", why: "y"}], dropped: [{id: "d", title: "DT", reason: "over cap"}], missing_angles: ["perf"]}' > "$D/s.json"
echo '[{"number": 7, "title": "T", "kind": "bundle"}]' > "$D/f.json"
sb=$(wr_summary_body "$D/s.json" "$D/f.json" abc1234 "https://run/1")
check "summary has sha marker" 1 "$(grep -cxF '<!-- weekly-review-summary sha: abc1234 -->' <<<"$sb")"
check "summary lists filed, dropped, missing angles" "3" "$(grep -cE '#7 T|over cap|- perf' <<<"$sb")"
check "summary without sha has no marker" 0 "$(wr_summary_body "$D/s.json" "$D/f.json" "" "" | grep -c 'weekly-review-summary')"

# --- publish script (PRINT_ONLY, fake gh) ---
mkdir "$D/fx" "$D/pub"
echo '[]' > "$D/pub/known.json"; echo 3 > "$D/pub/slots"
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
jq -nc --argjson b "$bundle" --argjson h "$held" '{summary_markdown: "S", bundles: [$b, ($b | .id = "y" | .finding_ids = ["f3"])], held_back: [$h], next_candidates: []}' > "$D/ok.json"
out=$(pub "$D/ok.json")
check "valid triage: 2 bundle creates" 2 "$(grep 'would run: gh issue create' <<<"$out" | grep -c -- '--label queued')"
check "valid triage: 1 held create" 1 "$(grep 'would run: gh issue create' <<<"$out" | grep -c -- '--label needs-human --assignee me')"
check "valid triage: 1 summary create" 1 "$(grep 'would run: gh issue create' <<<"$out" | grep -c -- '--label weekly-review-summary')"
check "valid triage: 4 creates in all" 4 "$(grep -c 'would run: gh issue create' <<<"$out")"
echo '{"summary_markdown": "S", "bundles": [], "held_back": [], "next_candidates": []}' > "$D/none.json"
# publish re-checks existing issues: an open bundle "x" that prepare's known.json doesn't have
jq -s . <(ghissue 40 OPEN "" app/github-actions true 2026-12-06T05:00:00Z $'<!-- weekly-review-id: x -->\n<!-- weekly-review-kind: bundle -->') > "$D/fx/issue-list.json"
out=$(pub "$D/ok.json")
rm "$D/fx/issue-list.json"
check "re-run: bundle open since prepare not filed again" 1 "$(grep 'would run: gh issue create' <<<"$out" | grep -c -- '--label queued')"
check "re-run: it is listed as dropped" 1 "$(grep 'would run: gh issue create' <<<"$out" | grep -c '`x`): already known')"
mkdir "$D/fx2" "$D/pub2"
echo 'not json' > "$D/fx2/issue-list.json"; echo 3 > "$D/pub2/slots"
jq -s . <(kitem y true false null) > "$D/pub2/known.json"
rc=0
out=$(PRINT_ONLY=true REPO=o/r OWNER=me FIXTURES="$D/fx2" PATH="$TESTS:$PATH" "$TESTS/../weekly-review-publish.sh" "$D/pub2" "$D/ok.json" 2>&1 >/dev/null) || rc=$?
check "re-check fails: falls back to prepare's known.json" 1 "$(grep 'would run: gh issue create' <<<"$out" | grep -c -- '--label queued')"
check "re-check fails: warns" 1 "$(grep -c '::warning::.*known.json' <<<"$out")"
jq -nc --arg big "$(head -c 70000 /dev/zero | tr '\0' x)" --argjson b "$bundle" '{summary_markdown: $big, bundles: [$b], held_back: [], next_candidates: []}' > "$D/bigsum.json"
check "summary body capped" 1 "$(pub "$D/bigsum.json" | grep -- '--label weekly-review-summary' | grep -c '_(truncated)_')"
echo '{"missing_angles": ["performance", "tests"]}' > "$D/miss.json"
out=$(pub "$D/miss.json")
check "invalid triage: lists missing angles" 1 "$(grep 'would run: gh issue create' <<<"$out" | grep -c 'Angles that produced nothing.*- performance.*- tests')"
check "nothing to file: posts nothing" 0 "$(pub "$D/none.json" | grep -c 'would run')"

# --- sanitize / cap / failure tolerance ---
jq -nc '{summary_markdown: "S", next_candidates: [], held_back: [{id: "!!!", title: "gone", reason: "r", files: [], what_the_owner_must_decide: "d"}, "junk"],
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
jq -nc --argjson b "$bundle" '{summary_markdown: "S", bundles: [{id: "bad", title: "Bad"}, $b], held_back: [], next_candidates: []}' > "$D/part.json"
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
