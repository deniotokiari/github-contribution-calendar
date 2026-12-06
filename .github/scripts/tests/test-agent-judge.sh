#!/usr/bin/env bash
# Decision tests for agent-judge.sh: each case builds fixtures for a fake `gh` (tests/gh), runs the
# judge with JUDGE_PRINT_ONLY=true and checks the decision it logs. Nothing reaches GitHub.
#
#   .github/scripts/tests/test-agent-judge.sh        (run by lint.yml; needs bash and jq)
# shellcheck disable=SC2016 # backticks in single quotes are Markdown, not command substitution
set -euo pipefail

TESTS=$(cd "$(dirname "$0")" && pwd)
JUDGE="$TESTS/../agent-judge.sh"
HEAD=1111111111111111111111111111111111111111
PR=7
pass=0 fail=0

# ---------------------------------------------------------------- base fixtures: a clean, Low-risk PR
base() {
  F=$(mktemp -d)
  jq -n --arg h "$HEAD" '{state: "open", user: {login: "claude[bot]"}, head: {sha: $h, ref: "claude/issue-3",
    repo: {full_name: "o/r"}}, base: {ref: "main"}, draft: false, title: "Fix a bug",
    body: "Fixes #3", labels: [], mergeable: true}' > "$F/pr.json"
  echo '[{"filename": "app/src/main/java/A.kt", "patch": "+x"}]' > "$F/files.json"
  echo '{"check_runs": [{"name": "build", "status": "completed", "conclusion": "success"},
    {"name": "unit-tests", "status": "completed", "conclusion": "success"},
    {"name": "android-test", "status": "completed", "conclusion": "success"}]}' > "$F/checks.json"
  echo '{"workflow_runs": [{"id": 100, "run_attempt": 1, "status": "completed", "html_url": "u"}]}' > "$F/runs.json"
  echo '{"artifacts": [{"name": "review-1"}]}' > "$F/artifacts.json"
  jq -n --arg h "$HEAD" --argjson p "$PR" \
    '{ok: true, pr: $p, head_sha: $h, risk: "Low", risk_reason: "small", unposted: []}' > "$F/review.json"
}
# set <file> <jq filter>: edit a fixture in place
set_fx() { local t; t=$(mktemp); jq "$2" "$F/$1" > "$t" && mv "$t" "$F/$1"; }
thread() {   # an unresolved blocking finding by claude[bot]
  echo '{"data":{"repository":{"pullRequest":{"reviewThreads":{"nodes":[{"id":"T1","isResolved":false,
    "isOutdated":false,"path":"A.kt","line":3,"comments":{"nodes":[{"author":{"login":"claude",
    "__typename":"Bot"},"body":"**blocker** null deref","pullRequestReview":{"state":"COMMENTED",
    "author":{"login":"claude"}}}]}}]}}}}}' > "$F/threads.json"
}

# expect <name> <mode> <regex>: run the judge, match its log against regex
expect() {
  local name=$1 mode=$2 want=$3 log
  log=$(PATH="$TESTS:$PATH" FIXTURES="$F" REPO=o/r OWNER=owner MODE="$mode" MERGE_TOKEN=t \
        JUDGE_PRINT_ONLY=true bash "$JUDGE" "$PR" 2>&1) || { log="$log"$'\n'"(exit $?)"; }
  if grep -qE "$want" <<<"$log"; then
    pass=$((pass + 1)); echo "ok   $name"
  else
    fail=$((fail + 1)); echo "FAIL $name: expected /$want/"; awk '{print "     | " $0}' <<<"$log"
  fi
  rm -rf "$F"
}

base; expect "clean, Low risk: merge" merge 'decision: merged$'
base; expect "clean in comment mode: would merge" comment 'decision: would merge$'
base; expect "clean in fix mode: would merge" fix 'decision: would merge$'
base; echo '{"behind_by": 2}' > "$F/compare.json"
      expect "clean but behind: update branch" merge 'decision: updating branch$'
base; set_fx review.json '.risk = "High"'
      expect "review says High: hand off" merge 'decision: handed off$'
base; echo '[{"filename": "app/src/main/AndroidManifest.xml", "patch": "+x"}]' > "$F/files.json"
      expect "manifest touched (path floor): hand off" merge 'decision: handed off$'
base; set_fx checks.json '.check_runs[0].conclusion = "failure"'
      expect "red CI: fix round 1" merge 'decision: fix round started$'
base; set_fx checks.json '.check_runs[0].conclusion = "failure"'
      echo "Could not resolve com.android.tools.build:gradle:9.0.0" > "$F/failed.log"
      expect "flaky CI on attempt 1: re-run" merge 'decision: re-running flaky CI$'
base; set_fx checks.json '.check_runs[0].conclusion = "failure"'
      set_fx runs.json '.workflow_runs[0].run_attempt = 2'
      echo "Could not resolve com.android.tools.build:gradle:9.0.0" > "$F/failed.log"
      expect "flaky CI on attempt 2: fix round" merge 'decision: fix round started$'
base; thread; expect "open blocking thread: fix round" merge 'decision: fix round started$'
base; thread; set_fx pr.json '.labels = [{"name": "fix-round-3"}]'
      expect "round cap reached: hand off" merge 'decision: handed off$'
base; set_fx review.json '.unposted = [{"severity": "blocker", "path": "A.kt", "line": 1, "body": "x"}]'
      expect "unposted finding counts as open" merge 'decision: fix round started$'
base; set_fx pr.json '.user.login = "dependabot[bot]" | .title = "Bump koin from 3.5.6 to 4.0.0"'
      expect "Dependabot major: hand off" merge 'decision: handed off$'
base; set_fx pr.json '.user.login = "dependabot[bot]" | .title = "Bump okio from 0.3.1 to 0.4.0"'
      expect "Dependabot 0.x minor counts as major" merge 'decision: handed off$'
base; set_fx pr.json '.user.login = "dependabot[bot]" | .title = "Bump okio from 3.9.0 to 3.9.1"'
      expect "Dependabot patch, clean: merge" merge 'decision: merged$'
base; thread; echo '[{"filename": ".github/workflows/ci.yml", "patch": "+x"}]' > "$F/files.json"
      expect "workflows touched, not clean: suggest + hand off" merge 'workflow run agent-pr-fix.yml .*reason=suggest'
base; rm "$F/review.json"
      expect "no review artifact: wait" merge 'decision: waiting: review unavailable$'
base; set_fx review.json '.head_sha = "2222222222222222222222222222222222222222"'
      expect "review for another head: wait" merge 'decision: waiting: review unavailable$'
base; rm "$F/review.json"; echo '[{"filename": ".github/workflows/ci.yml", "patch": "+x"}]' > "$F/files.json"
      expect "no review, workflows touched: hand off" merge 'decision: handed off$'
base; jq -n --arg h "$HEAD" '[{user: {login: "owner"}, state: "CHANGES_REQUESTED", commit_id: $h}]' > "$F/reviews.json"
      expect "owner requested changes on head: leave to fix agent" merge 'owner requested changes on this commit'
base; set_fx pr.json '.labels = [{"name": "hold"}]'
      expect "hold label: do nothing" merge 'labeled hold/needs-human'
base; set_fx pr.json '.user.login = "someone"'
      expect "outsider's PR: out of scope" merge 'out of scope'
base; set_fx checks.json '.check_runs[1].status = "in_progress" | .check_runs[1].conclusion = null'
      expect "CI still running: wait" merge 'CI not finished'
base; seq 1 10 | jq -s 'map({number: .})' > "$F/merged.json"
      printf '%s\n' '[{"id": 1, "user": {"login": "github-actions[bot]"}, "body": "<!-- claude-judge -->\n<!-- judge-state {\"key\":\"x\",\"action\":\"merged\"} -->"}]' > "$F/comments.json"
      expect "24 h merge cap reached: hand off" merge 'decision: handed off$'
base; set_fx checks.json '.check_runs[2].conclusion = "failure"'
      expect "android-test failed: fix round" merge 'decision: fix round started$'
base; set_fx checks.json '.check_runs[2].status = "in_progress" | .check_runs[2].conclusion = null'
      expect "android-test still running: wait" merge 'CI not finished'
base; set_fx checks.json '.check_runs |= map(select(.name != "android-test"))'
      expect "android-test missing: wait" merge 'CI not finished'

# UI-test gap (ui-test-gap.sh): a ui/ change without an instrumented test is an open finding.
GAP_TEXT='`ui/` changed without an instrumented test: add or update one in app/src/androidTest (see CLAUDE.md, UI tests)'
base; echo '[{"filename": "app/src/main/java/p/ui/compose/HomeScreen.kt", "patch": "+x"}]' > "$F/files.json"
      expect "ui change without androidTest: fix round" merge 'decision: fix round started$'
base; echo '[{"filename": "app/src/main/java/p/ui/compose/HomeScreen.kt", "patch": "+x"}]' > "$F/files.json"
      expect "ui gap listed in the facts" merge 'blocker `app/src/androidTest:file` `ui/` changed without an instrumented test'
base; echo '[{"filename": "app/src/main/java/p/ui/compose/HomeScreen.kt", "patch": "+x"},
             {"filename": "app/src/androidTest/java/p/ui/screen/HomeScreenTest.kt", "patch": "+x"}]' > "$F/files.json"
      expect "ui change with androidTest: merge" merge 'decision: merged$'
base; echo '[{"filename": "app/src/main/java/p/ui/viewmodel/HomeViewModel.kt", "patch": "+x"}]' > "$F/files.json"
      expect "viewmodel-only change: merge" merge 'decision: merged$'
base; echo '[{"filename": "app/src/main/java/p/ui/theme/Color.kt", "patch": "+x"}]' > "$F/files.json"
      expect "theme-only change: merge" merge 'decision: merged$'
base; echo '[{"filename": "app/src/main/java/p/ui/widget/AppWidget.kt", "patch": "+x"}]' > "$F/files.json"
      set_fx pr.json '.labels = [{"name": "fix-round-3"}]'
      expect "ui gap after 3 rounds: hand off" merge 'decision: handed off$'

# Emulator infrastructure failures (Gradle Managed Devices) are flaky: one free re-run.
emulator_flaky() {   # <name> <log line>
  base; set_fx checks.json '.check_runs[2].conclusion = "failure"'
  printf '%s\n' "$2" > "$F/failed.log"
  expect "$1" merge 'decision: re-running flaky CI$'
}
emulator_flaky "emulator boot failure on attempt 1: re-run" \
  "> Unable to start Android emulator for dev34_aosp_atd_x86_64_Pixel_6. Error message from emulator process = [ERROR | Unknown AVD name]"
emulator_flaky "emulator process exited: re-run" \
  "com.android.build.gradle.internal.AvdSnapshotHandler\$EmulatorStartFailedException: Emulator process exited unexpectedly with the return code 1."
emulator_flaky "no emulator serial: re-run" \
  "> Unable to find device serial for dev34_aosp_atd_x86_64_Pixel_6."
emulator_flaky "device setup timed out: re-run" \
  "Gradle was not able to complete device setup for: dev34_aosp_atd_x86_64_Pixel_6"
emulator_flaky "adb device offline: re-run" \
  "adb: error: device offline"
base; set_fx checks.json '.check_runs[2].conclusion = "failure"'
      set_fx runs.json '.workflow_runs[0].run_attempt = 2'
      echo "> Unable to start Android emulator for dev34_aosp_atd_x86_64_Pixel_6." > "$F/failed.log"
      expect "emulator failure on attempt 2: fix round" merge 'decision: fix round started$'
base; set_fx checks.json '.check_runs[2].conclusion = "failure"'
      printf '%s\n' "HomeScreenTest > showsContributionGrid[pixel6Api34] FAILED" \
        "    java.lang.AssertionError: Failed to assert the following: (Text + EditableText contains 'octocat' (ignoreCase: false))" \
        "There were failing tests. See the report at: file:///app/build/reports/androidTests/managedDevice/debug/pixel6Api34/index.html" > "$F/failed.log"
      expect "UI test assertion failure is not flaky: fix round" merge 'decision: fix round started$'

# ui-test-gap.sh directly: stdin (PR files) -> JSON findings.
GAP="$TESTS/../ui-test-gap.sh"
gap_case() {   # <name> <files json> <expected compact output>
  local got
  got=$(printf '%s' "$2" | "$GAP" | jq -c .) || got="(exit $?)"
  if [ "$got" = "$3" ]; then pass=$((pass + 1)); echo "ok   $1"
  else fail=$((fail + 1)); echo "FAIL $1: expected $3, got $got"; fi
}
GAP_FINDING=$(jq -cn --arg b "$GAP_TEXT" '[{severity: "blocker", path: "app/src/androidTest", line: null, body: $b}]')
gap_case "gap script: ui change alone" '[{"filename": "app/src/main/java/p/ui/compose/A.kt"}]' "$GAP_FINDING"
gap_case "gap script: ui change + androidTest" \
  '[{"filename": "app/src/main/java/p/ui/compose/A.kt"}, {"filename": "app/src/androidTest/java/p/ATest.kt"}]' '[]'
gap_case "gap script: viewmodel and theme only" \
  '[{"filename": "app/src/main/java/p/ui/viewmodel/V.kt"}, {"filename": "app/src/main/java/p/ui/theme/T.kt"}]' '[]'
gap_case "gap script: non-ui main code" '[{"filename": "app/src/main/java/p/data/D.kt"}]' '[]'
gap_case "gap script: ui path outside main/java" '[{"filename": "app/src/test/java/p/ui/compose/ATest.kt"}]' '[]'
gap_case "gap script: no files" '[]' '[]'
gap_case "gap script: removed ui file only" '[{"filename": "app/src/main/java/p/ui/compose/A.kt", "status": "removed"}]' '[]'
gap_case "gap script: ui change + removed androidTest" \
  '[{"filename": "app/src/main/java/p/ui/compose/A.kt", "status": "modified"}, {"filename": "app/src/androidTest/java/p/ATest.kt", "status": "removed"}]' "$GAP_FINDING"
gap_case "gap script: ui change + added androidTest" \
  '[{"filename": "app/src/main/java/p/ui/compose/A.kt", "status": "modified"}, {"filename": "app/src/androidTest/java/p/ATest.kt", "status": "added"}]' '[]'
base; expect "mode off: nothing" off "mode 'off': nothing to do"

echo "$pass passed, $fail failed"
[ "$fail" -eq 0 ]
