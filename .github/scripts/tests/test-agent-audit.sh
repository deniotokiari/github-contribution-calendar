#!/usr/bin/env bash
# Tests for agent-audit-collect.sh and agent-audit-publish.sh: synthetic fixtures under
# fixtures/audit/ and the fake `gh` (tests/gh). Nothing reaches GitHub.
#
#   .github/scripts/tests/test-agent-audit.sh        (needs bash and jq)
set -euo pipefail

TESTS=$(cd "$(dirname "$0")" && pwd)
FX="$TESTS/fixtures/audit"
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

# publish: runs the publisher in print-only mode on the data fixtures; prints its stderr (the would-be
# summary and commands). $1 = analysis file (default: the fixture's).
publish() {
  # shellcheck disable=SC2069 # stderr is what we want: stdout (the fake issue URL) is dropped
  AUDIT_PRINT_ONLY=true REPO=o/r OWNER=owner RUN_LINK='' PATH="$TESTS:$PATH" FIXTURES="$FX/data" \
    bash "$TESTS/../agent-audit-publish.sh" "$FX/data" "${1:-$FX/data/analysis.json}" 2>&1 >/dev/null
}
summary=$(publish)

# 1. The outcome row: merged = by the loop + owner-approved + by the owner.
row=$(grep -F 'Outcome:** bot PRs merged' <<<"$summary" | head -n1)
nums=$(grep -oE '[0-9]+' <<<"${row#*|*|}" | tr '\n' ' ')
read -r total rest <<<"$nums"
sum=0; for n in $rest; do sum=$((sum + n)); done
check "outcome row adds up (total $total, parts sum $sum)" "$total" "$sum"
check "outcome row total counts the merged population (3 bot PRs)" 3 "$total"

# 2. A merged PR the model didn't list in reviewed_prs is flagged (102 is missing, 101 is listed).
flag=$(grep -F 'not reported as reviewed' <<<"$summary" || true)
check "merged PR missing from reviewed_prs is flagged" true "$([[ $flag == *'#102'* && $flag != *'#101'* ]] && echo true || echo false)"
check "owner-merged PR (no re-review expected) is not flagged" false "$([[ $flag == *'#103'* ]] && echo true || echo false)"

# 3. A finding whose issue was closed as not planned is not filed again; others still are.
check "closed-as-not-planned finding is not re-filed" 0 "$(grep -c 'Lint gap.*(new)' <<<"$summary" || true)"
check "closed-as-not-planned finding is listed as skipped" true "$(grep -qF '#50' <<<"$summary" && grep -qi 'not planned' <<<"$summary" && echo true || echo false)"
check "new finding listed as new" true "$(grep -qF 'New problem (new)' <<<"$summary" && echo true || echo false)"

# 4. Collect: a ready-to-merge PR is in its own list; the merge classes are recorded.
mkdir -p "$D/fx"
recent=$(date -u +%Y-%m-%dT%H:%M:%SZ)
for f in "$FX"/collect/*.json; do sed "s/@RECENT@/$recent/g" "$f" > "$D/fx/$(basename "$f")"; done
out="$D/out"
PATH="$TESTS:$PATH" FIXTURES="$D/fx" REPO=o/r OWNER=owner DAYS=7 \
  bash "$TESTS/../agent-audit-collect.sh" "$out" >/dev/null 2>"$D/collect.err" || { cat "$D/collect.err"; echo "collect failed"; }
check "ready-to-merge PR appears in its own list" "[3]" "$(jq -c '[.[].number]' "$out/ready_to_merge.json" 2>/dev/null || echo missing)"
check "ready-to-merge count is a metric" 1 "$(jq '.ready_to_merge' "$out/metrics.json" 2>/dev/null || echo missing)"
check "merge classes: loop, High-risk judge merge, owner Approve on the head at Medium risk" '{"1":"loop","2":"owner_approved","4":"owner_approved"}' \
  "$(jq -c '[.[] | select(.merge_class != null) | {key: (.number | tostring), value: .merge_class}] | from_entries' "$out/prs.json" 2>/dev/null || echo missing)"
check "metrics: outcome parts add up" "3 3" \
  "$(jq -r '"\(.outcome.bot_prs_merged) \(.merged_by_loop + .merged_owner_approved + .merged_by_owner)"' "$out/metrics.json" 2>/dev/null || echo missing)"
check "closed-as-not-planned audit issues are collected" "[50]" "$(jq -c '[.[].number]' "$out/audit_closed.json" 2>/dev/null || echo missing)"

# 5. Not-planned suppression skips lower severities only; a non-array reviewed_prs counts as none reviewed.
jq '.findings[0].severity = "high"' "$FX/data/analysis.json" > "$D/high.json"
check "a high finding is filed even if an earlier one was closed as not planned" 1 "$(publish "$D/high.json" | grep -c 'Lint gap.*(new)' || true)"
jq '.reviewed_prs = "oops"' "$FX/data/analysis.json" > "$D/bad.json"
flag=$(publish "$D/bad.json" | grep -F 'not reported as reviewed' || true)
check "non-array reviewed_prs: all judge merges flagged" true "$([[ $flag == *'#101'* && $flag == *'#102'* ]] && echo true || echo false)"

# 6. A failed search aborts collect instead of reporting zero merges.
mkdir -p "$D/failbin"
cat > "$D/failbin/gh" <<'F'
#!/usr/bin/env bash
case "$*" in *search/issues*) echo "HTTP 502" >&2; exit 1 ;; esac
exec "$TESTS_GH" "$@"
F
chmod +x "$D/failbin/gh"
rc=0
PATH="$D/failbin:$PATH" TESTS_GH="$TESTS/gh" FIXTURES="$D/fx" REPO=o/r OWNER=owner DAYS=7 \
  bash "$TESTS/../agent-audit-collect.sh" "$D/out-fail" >/dev/null 2>&1 || rc=$?
check "collect exits non-zero when the PR search fails" true "$([ "$rc" -ne 0 ] && echo true || echo false)"

echo "$pass passed, $fail failed"
[ "$fail" -eq 0 ]
