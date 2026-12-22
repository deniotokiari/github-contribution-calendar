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
  echo '{"jobs": [{"name": "build", "status": "completed", "conclusion": "success"},
    {"name": "unit-tests", "status": "completed", "conclusion": "success"},
    {"name": "android-test", "status": "completed", "conclusion": "success"},
    {"name": "review", "status": "completed", "conclusion": "success"},
    {"name": "lint", "status": "completed", "conclusion": "success"}]}' > "$F/jobs.json"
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

# The review job's summary comment with the digest of review.json as it is now (review-summary.sh
# writes it), unless the case creates $F/no-digest or a digest.txt to use instead.
add_digest() {
  local d c
  [ -f "$F/review.json" ] && [ ! -f "$F/no-digest" ] || return 0
  if [ -f "$F/digest.txt" ]; then d=$(cat "$F/digest.txt"); else
    d="$HEAD $(if command -v sha256sum >/dev/null; then sha256sum "$F/review.json"; else shasum -a 256 "$F/review.json"; fi | cut -d' ' -f1)"
  fi
  c=$(jq -n --arg d "$d" '{id: 2, user: {login: "github-actions[bot]"}, body: "<!-- claude-pr-review -->\n<!-- review-digest \($d) -->\n# Claude review"}')
  if [ -f "$F/comments.json" ]; then set_fx comments.json ". + [$c]"; else echo "[$c]" > "$F/comments.json"; fi
}

# expect <name> <mode> <regex>: run the judge, match its log against regex
expect() {
  local name=$1 mode=$2 want=$3 log
  add_digest
  log=$(PATH="$TESTS:$PATH" FIXTURES="$F" REPO=o/r OWNER=owner MODE="$mode" MERGE_TOKEN=t \
        JUDGE_PRINT_ONLY=true bash "$JUDGE" "$PR" 2>&1) || { log="$log"$'\n'"(exit $?)"; }
  if grep -qE "$want" <<<"$log"; then
    pass=$((pass + 1)); echo "ok   $name"
  else
    fail=$((fail + 1)); echo "FAIL $name: expected /$want/"; awk '{print "     | " $0}' <<<"$log"
  fi
  rm -rf "$F"
}

# expect_not <name> <mode> <regex>: like expect, passes when the log does not match
expect_not() {
  local name=$1 mode=$2 bad=$3 log
  add_digest
  log=$(PATH="$TESTS:$PATH" FIXTURES="$F" REPO=o/r OWNER=owner MODE="$mode" MERGE_TOKEN=t \
        JUDGE_PRINT_ONLY=true bash "$JUDGE" "$PR" 2>&1) || { log="$log"$'\n'"(exit $?)"; }
  if grep -qE "$bad" <<<"$log"; then
    fail=$((fail + 1)); echo "FAIL $name: did not expect /$bad/"; awk '{print "     | " $0}' <<<"$log"
  else
    pass=$((pass + 1)); echo "ok   $name"
  fi
  rm -rf "$F"
}

# expect_count <name> <mode> <fixed string> <n>: passes when the log has exactly n lines containing it
expect_count() {
  local name=$1 mode=$2 str=$3 n=$4 log got
  add_digest
  log=$(PATH="$TESTS:$PATH" FIXTURES="$F" REPO=o/r OWNER=owner MODE="$mode" MERGE_TOKEN=t \
        JUDGE_PRINT_ONLY=true bash "$JUDGE" "$PR" 2>&1) || { log="$log"$'\n'"(exit $?)"; }
  got=$(grep -cF -- "$str" <<<"$log" || true)
  if [ "$got" = "$n" ]; then
    pass=$((pass + 1)); echo "ok   $name"
  else
    fail=$((fail + 1)); echo "FAIL $name: expected $n x '$str', got $got"; awk '{print "     | " $0}' <<<"$log"
  fi
  rm -rf "$F"
}

base; expect "clean, Low risk: merge" merge 'decision: merged$'
base; expect "clean in comment mode: would merge" comment 'decision: would merge$'
base; expect "clean in fix mode: would merge" fix 'decision: would merge$'
base; echo '{"behind_by": 2}' > "$F/compare.json"
      expect "clean but behind: update branch" merge 'decision: updating branch$'
base; set_fx review.json '.risk = "High"'
      expect "review says High: ready to merge" merge 'decision: ready to merge$'
base; echo '[{"filename": "app/src/main/AndroidManifest.xml", "patch": "+x"}]' > "$F/files.json"
      expect "manifest touched (no path floor): merge" merge 'decision: merged$'
base; echo '[{"filename": "app/src/androidTest/assets/goldens/widget_data_light.png", "status": "modified"}]' > "$F/files.json"
      expect "golden screenshot changed (no path floor): merge" merge 'decision: merged$'
base; set_fx jobs.json '.jobs[0].conclusion = "failure"'
      expect "red CI: fix round 1" merge 'decision: fix round started$'
base; set_fx jobs.json '.jobs[0].conclusion = "failure"'
      echo "Could not resolve com.android.tools.build:gradle:9.0.0" > "$F/failed.log"
      expect "flaky CI on attempt 1: re-run" merge 'decision: re-running flaky CI$'
base; set_fx jobs.json '.jobs[0].conclusion = "failure"'
      set_fx runs.json '.workflow_runs[0].run_attempt = 2'
      echo "Could not resolve com.android.tools.build:gradle:9.0.0" > "$F/failed.log"
      expect "flaky CI on attempt 2: fix round" merge 'decision: fix round started$'
base; thread; expect "open blocking thread: fix round" merge 'decision: fix round started$'
base; thread; set_fx pr.json '.labels = [{"name": "fix-round-3"}]'
      expect "round cap reached: hand off" merge 'decision: handed off$'
base; set_fx review.json '.unposted = [{"severity": "blocker", "path": "A.kt", "line": 1, "body": "x"}]'
      expect "unposted finding counts as open" merge 'decision: fix round started$'
base; set_fx pr.json '.user.login = "dependabot[bot]" | .title = "Bump koin from 3.5.6 to 4.0.0"'
      expect "Dependabot major, clean: ready to merge" merge 'decision: ready to merge$'
base; set_fx pr.json '.user.login = "dependabot[bot]" | .title = "Bump okio from 0.3.1 to 0.4.0"'
      expect "Dependabot 0.x minor counts as major" merge 'decision: ready to merge$'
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
base; set_fx jobs.json '.jobs[1].status = "in_progress" | .jobs[1].conclusion = null'
      expect "CI still running: wait" merge 'CI not finished'
base; seq 1 20 | jq -s 'map({number: .})' > "$F/merged.json"
      printf '%s\n' '[{"id": 1, "user": {"login": "github-actions[bot]"}, "body": "<!-- claude-judge -->\n<!-- judge-state {\"key\":\"x\",\"action\":\"merged\"} -->"}]' > "$F/comments.json"
      expect "24 h merge cap reached: wait" merge 'decision: waiting: merge cap$'
base; set_fx jobs.json '.jobs[2].conclusion = "failure"'
      expect "android-test failed: fix round" merge 'decision: fix round started$'
base; set_fx jobs.json '.jobs[2].status = "in_progress" | .jobs[2].conclusion = null'
      expect "android-test still running: wait" merge 'CI not finished'
base; set_fx jobs.json '.jobs |= map(select(.name != "android-test"))'
      expect "android-test missing: wait" merge 'CI not finished'
base; set_fx jobs.json '.jobs[4].conclusion = "failure"'
      expect "lint failed: fix round" merge 'decision: fix round started$'
base; set_fx jobs.json '.jobs[4].status = "in_progress" | .jobs[4].conclusion = null'
      expect "lint still running: wait" merge 'CI not finished'
base; set_fx jobs.json '.jobs |= map(select(.name != "lint"))'
      expect "lint missing: wait" merge 'CI not finished'

# The review result must come from the review job: job succeeded and digest in its comment matches.
base; set_fx jobs.json '.jobs[3].conclusion = "failure"'
      expect "review job failed: wait" merge 'decision: waiting: review unavailable$'
base; touch "$F/no-digest"
      expect "no digest in the review comment: wait" merge 'decision: waiting: review unavailable$'
base; echo "$HEAD 0000000000000000000000000000000000000000000000000000000000000000" > "$F/digest.txt"
      expect "artifact doesn't match the digest (forged): wait" merge "doesn't match the digest"
base; echo "2222222222222222222222222222222222222222 $( (sha256sum "$F/review.json" 2>/dev/null || shasum -a 256 "$F/review.json") | cut -d' ' -f1)" > "$F/digest.txt"
      expect "digest for another head: wait" merge "doesn't match the digest"
base; jq -n '[{id: 9, user: {login: "someone"}, body: "<!-- claude-pr-review -->\n<!-- review-digest x y -->"}]' > "$F/comments.json"
      touch "$F/no-digest"
      expect "digest posted by an outsider: wait" merge 'decision: waiting: review unavailable$'

# Merge cap (default 20 per 24 h): at the cap the PR waits for the sweep.
merged_by_loop() {   # <n>: n PRs merged in the last 24 h, each with a "merged" judge state
  seq 1 "$1" | jq -s 'map({number: .})' > "$F/merged.json"
  printf '%s\n' '[{"id": 1, "user": {"login": "github-actions[bot]"}, "body": "<!-- claude-judge -->\n<!-- judge-state {\"key\":\"x\",\"action\":\"merged\"} -->"}]' > "$F/comments.json"
}
base; merged_by_loop 20; expect "20 loop merges in 24 h: wait" merge 'decision: waiting: merge cap$'
base; merged_by_loop 19; expect "19 loop merges in 24 h: merge" merge 'decision: merged$'

# Build and dependency changes have no path floor: the review rates them.
files() { printf '%s' "$1" > "$F/files.json"; }
base; files '[{"filename": "gradle/libs.versions.toml", "patch": "+okio = \"3.9.1\""}]'
      expect "version catalog changed by an agent: merge" merge 'decision: merged$'
base; files '[{"filename": "gradle/libs.versions.toml", "patch": "+okio = \"3.9.1\""}]'
      set_fx pr.json '.user.login = "dependabot[bot]" | .title = "Bump okio from 3.9.0 to 3.9.1"'
      expect "version catalog changed by Dependabot (patch): merge" merge 'decision: merged$'
base; files '[{"filename": "app/build.gradle.kts", "patch": "+    implementation(libs.okio)"}]'
      expect "build script adds a dependency: merge" merge 'decision: merged$'
base; files '[{"filename": "core/misc/build.gradle.kts", "patch": "+    testImplementation(libs.junit)"}]'
      expect "build script adds a test dependency: merge" merge 'decision: merged$'
base; files '[{"filename": "build.gradle.kts", "patch": "+repositories { maven(\"https://x\") }"}]'
      expect "build script adds a repository: merge" merge 'decision: merged$'
base; files '[{"filename": "app/build.gradle.kts", "patch": "+        minSdk = 26"}]'
      expect "build script change without a dependency: merge" merge 'decision: merged$'
base; files '[{"filename": "app/build.gradle.kts", "patch": "+        versionCode = 18"}]'
      expect "versionCode changed: ready to merge" merge 'decision: ready to merge$'
base; files '[{"filename": "gradle.properties", "patch": "+org.gradle.jvmargs=-Xmx6g"}]'
      expect "gradle.properties: merge" merge 'decision: merged$'

# Agent config: instructions, skills, settings and MCP servers are High risk.
base; files '[{"filename": "CLAUDE.md", "patch": "+x"}]'
      expect "CLAUDE.md: ready to merge" merge 'decision: ready to merge$'
base; files '[{"filename": ".claude/skills/pr-review/SKILL.md", "patch": "+x"}]'
      expect "a skill: ready to merge" merge 'decision: ready to merge$'
base; files '[{"filename": ".claude/settings.json", "patch": "+x"}]'
      expect ".claude/settings.json: ready to merge" merge 'decision: ready to merge$'
base; files '[{"filename": ".mcp.json", "patch": "+x"}]'
      expect ".mcp.json: ready to merge" merge 'decision: ready to merge$'
base; files '[{"filename": "app/src/main/java/claude/A.kt", "patch": "+x"}]'
      expect "a path that only mentions claude: merge" merge 'decision: merged$'

# Quality gates: fewer tests, deleted test files, @Ignore. No size limit.
base; files '[{"filename": "app/src/test/java/p/ATest.kt", "patch": "-    @Test\n-    fun a() {}"}]'
      expect "a @Test removed: ready to merge" merge 'decision: ready to merge$'
base; files '[{"filename": "app/src/test/java/p/ATest.kt", "patch": "-    @Test\n-    fun a() {}\n+    @Test\n+    fun b() {}"}]'
      expect "a @Test renamed (one out, one in): merge" merge 'decision: merged$'
base; files '[{"filename": "app/src/test/java/p/ATest.kt", "status": "removed"}]'
      expect "test file deleted: ready to merge" merge 'decision: ready to merge$'
base; files '[{"filename": "app/src/test/java/p/ATest.kt", "patch": "+    @Ignore(\"flaky\")"}]'
      expect "@Ignore added: ready to merge" merge 'decision: ready to merge$'
base; files '[{"filename": "app/src/main/java/p/A.kt", "additions": 300, "deletions": 150, "patch": "+x"}]'
      expect "450 changed lines: merge" merge 'decision: merged$'

# Dependabot: no fix rounds.
base; set_fx pr.json '.user.login = "dependabot[bot]" | .title = "Bump okio from 3.9.0 to 3.9.1"'
      set_fx jobs.json '.jobs[0].conclusion = "failure"'
      expect "Dependabot patch, red CI: hand off without a round" merge 'decision: handed off$'

# No UI-test gate: a ui/ change without an instrumented test merges like any other.
base; echo '[{"filename": "app/src/main/java/p/ui/compose/HomeScreen.kt", "patch": "+x"}]' > "$F/files.json"
      expect "ui change without androidTest: merge" merge 'decision: merged$'

# Emulator infrastructure failures (Gradle Managed Devices) are flaky: one free re-run.
emulator_flaky() {   # <name> <log line>
  base; set_fx jobs.json '.jobs[2].conclusion = "failure"'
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
base; set_fx jobs.json '.jobs[2].conclusion = "failure"'
      set_fx runs.json '.workflow_runs[0].run_attempt = 2'
      echo "> Unable to start Android emulator for dev34_aosp_atd_x86_64_Pixel_6." > "$F/failed.log"
      expect "emulator failure on attempt 2: fix round" merge 'decision: fix round started$'
base; set_fx jobs.json '.jobs[2].conclusion = "failure"'
      printf '%s\n' "HomeScreenTest > showsContributionGrid[pixel6Api34] FAILED" \
        "    java.lang.AssertionError: Failed to assert the following: (Text + EditableText contains 'octocat' (ignoreCase: false))" \
        "There were failing tests. See the report at: file:///app/build/reports/androidTests/managedDevice/debug/pixel6Api34/index.html" > "$F/failed.log"
      expect "UI test assertion failure is not flaky: fix round" merge 'decision: fix round started$'

base; set_fx review.json '.risk = "High"'
      expect "hand-off removes in-progress from the issue" merge 'would run: gh api -X DELETE repos/o/r/issues/3/labels/in-progress'
base; expect "merge removes in-progress from the issue" merge 'would run: gh api -X DELETE repos/o/r/issues/3/labels/in-progress'
base; set_fx pr.json '.body = "Fixes #3, fixes #4"'; set_fx review.json '.risk = "High"'
      expect "hand-off removes in-progress from every linked issue" merge 'issues/4/labels/in-progress'
base; set_fx review.json '.risk = "High"'
      expect_not "comment mode leaves in-progress" comment 'labels/in-progress'
base; set_fx pr.json '.body = ""'; set_fx review.json '.risk = "High"'
      expect "ready with no linked issue" merge 'decision: ready to merge$'
base; set_fx pr.json '.body = "" | .head.ref = "feature/x"'; set_fx review.json '.risk = "High"'
      expect_not "hand-off with no linked issue touches no issue label" merge 'labels/in-progress'
base; set_fx pr.json '.body = ""'; set_fx review.json '.risk = "High"'
      expect "hand-off clears in-progress on the branch issue" merge 'issues/3/labels/in-progress'
base; set_fx pr.json '.body = ""'; set_fx review.json '.risk = "High"'
      expect_not "branch-only issue does not get needs-human" merge 'issues/3/labels .*labels\[\]=needs-human'
base; set_fx review.json '.risk = "High"'
      expect_count "body and branch issue: one in-progress removal" merge 'issues/3/labels/in-progress' 1
# Hand-offs label only the PR, never its issues.
stuck() { thread; set_fx pr.json '.labels = [{"name": "fix-round-3"}]'; }   # round cap: a real hand-off
base; stuck; expect "hand-off labels the PR" merge 'issues/7/labels -f labels\[\]=needs-human'
base; stuck; expect_not "hand-off doesn't label the linked issue" merge 'issues/3/labels -f labels\[\]=needs-human'
base; stuck; expect "hand-off still clears in-progress on the issue" merge 'DELETE repos/o/r/issues/3/labels/in-progress'

# Clean but High risk: ready-to-merge, not needs-human.
base; set_fx review.json '.risk = "High"'
      expect "ready: adds ready-to-merge" merge 'issues/7/labels -f labels\[\]=ready-to-merge'
base; set_fx review.json '.risk = "High"'
      expect_not "ready: no needs-human" merge 'labels\[\]=needs-human'
base; set_fx review.json '.risk = "High"'
      expect "ready, bot PR: assigns the owner" merge 'issues/7/assignees -f assignees\[\]=owner'
base; set_fx review.json '.risk = "High"'; set_fx pr.json '.user.login = "owner"'
      expect_not "ready, owner's PR: no assignment" merge 'assignees'
base; set_fx review.json '.risk = "High"'
      expect "ready in comment mode: would mark" comment 'decision: would mark ready to merge$'
base; set_fx review.json '.risk = "High"'
      expect_not "ready in comment mode: no label" comment 'labels\[\]=ready-to-merge'
base; thread; set_fx pr.json '.labels = [{"name": "ready-to-merge"}]'
      expect "a new finding takes ready-to-merge away" merge 'DELETE repos/o/r/issues/7/labels/ready-to-merge'
base; set_fx review.json '.risk = "High"'; set_fx pr.json '.labels = [{"name": "ready-to-merge"}]'
      expect_not "still ready: label stays" merge 'DELETE repos/o/r/issues/7/labels/ready-to-merge'

# The owner's Approve on the current head merges a clean High-risk PR.
approved() { jq -n --arg h "${1:-$HEAD}" '[{user: {login: "owner"}, state: "APPROVED", commit_id: $h}]' > "$F/reviews.json"; }
base; set_fx review.json '.risk = "High"'; approved
      expect "owner approved this head, High: merge" merge 'decision: merged$'
base; set_fx review.json '.risk = "High"'; approved
      expect "approved merge says so on the issue" merge 'approved by @owner'
base; set_fx review.json '.risk = "High"'; approved 2222222222222222222222222222222222222222
      expect "owner approved an older head: ready" merge 'decision: ready to merge$'
base; set_fx review.json '.risk = "High"'; approved; echo '{"behind_by": 3}' > "$F/compare.json"
      expect "approved but behind: update, not merge (approval was for the old head)" merge 'decision: updating branch$'
base; set_fx review.json '.risk = "High"'; approved; merged_by_loop 20
      expect "approved at the merge cap: merge" merge 'decision: merged$'
base; set_fx review.json '.risk = "High"'; approved; set_fx jobs.json '.jobs[0].conclusion = "failure"'
      expect "approved but red CI: fix round" merge 'decision: fix round started$'
base; approved; files '[{"filename": ".github/workflows/ci.yml", "patch": "+x"}]'
      expect "approved workflow PR: ready, not merged" merge 'decision: ready to merge$'
base; set_fx review.json '.risk = "High"'; approved
      expect "approved in fix mode: would merge" fix 'decision: would merge$'
base; set_fx pr.json '.user.login = "dependabot[bot]" | .title = "Bump koin from 3.5.6 to 4.0.0"'; approved
      expect "Dependabot major approved: merge" merge 'decision: merged$'
base; set_fx pr.json '.user.login = "dependabot[bot]" | .title = "Bump koin from 3.5.6 to 4.0.0"'
      set_fx jobs.json '.jobs[0].conclusion = "failure"'
      expect "Dependabot major, red CI: hand off" merge 'decision: handed off$'

# A UI test timeout, when android-test is the only failed job: one free re-run.
base; set_fx jobs.json '.jobs[2].conclusion = "failure"'
      printf '%s\n' "AppWidgetConfigurationScreenTest > typedUsernameSurvivesRecreation[pixel6Api34] FAILED" \
        "    androidx.compose.ui.test.ComposeTimeoutException: Condition still not satisfied after 15000 ms" > "$F/failed.log"
      expect "UI test timeout, only android-test red: re-run" merge 'decision: re-running flaky CI$'
base; set_fx jobs.json '.jobs[2].conclusion = "failure" | .jobs[1].conclusion = "failure"'
      echo "androidx.compose.ui.test.ComposeTimeoutException: Condition still not satisfied" > "$F/failed.log"
      expect "UI test timeout plus red unit tests: fix round" merge 'decision: fix round started$'
base; set_fx jobs.json '.jobs[2].conclusion = "failure"'; set_fx runs.json '.workflow_runs[0].run_attempt = 2'
      echo "androidx.compose.ui.test.ComposeTimeoutException: Condition still not satisfied" > "$F/failed.log"
      expect "UI test timeout on attempt 2: fix round" merge 'decision: fix round started$'

# Merge preconditions the judge enforces itself (MERGE_TOKEN bypasses the ruleset): main is green,
# the branch is still up to date, and a `.github/` change passed Lint automation. (In PRINT_ONLY the
# merge and update-branch calls land in a captured $out, so the decision line is what shows them.)
main_red() { echo '{"workflow_runs": [{"status": "completed", "conclusion": "failure"}]}' > "$F/main-runs.json"; }
base; main_red; expect "main red: clean PR waits" merge 'decision: waiting: main is red$'
base; main_red; expect_not "main red: clean PR, no merge" merge 'decision: merged$'
base; main_red; echo '{"behind_by": 2}' > "$F/compare.json"
      expect_not "main red: clean behind PR waits, no update" merge 'decision: (would )?updat'
base; main_red; echo '{"behind_by": 2}' > "$F/compare.json"
      expect "main red: clean behind PR says why" merge 'decision: waiting: main is red$'
base; touch "$F/main-runs.fail"
      expect "main CI lookup errors: waits" merge "decision: waiting: can't read main CI$"
base; touch "$F/main-runs.fail"
      expect_not "main CI lookup errors: no merge" merge 'decision: merged$'
base; echo '{"workflow_runs": []}' > "$F/main-runs.json"
      expect "no main run yet: merges as before" merge 'decision: merged$'
base; echo '{"workflow_runs": [{"status": "completed", "conclusion": "success"}]}' > "$F/main-runs.json"
      expect "main green: merges" merge 'decision: merged$'
base; echo '{"workflow_runs": [{"status": "completed", "conclusion": "cancelled"}]}' > "$F/main-runs.json"
      expect "main's last run cancelled: not red, merges" merge 'decision: merged$'
base; set_fx review.json '.risk = "High"'; approved; main_red
      expect "approved High PR on red main: waits" merge 'decision: waiting: main is red$'
base; set_fx review.json '.risk = "High"'; approved; echo '{"behind_by": 1}' > "$F/compare.json"
      expect "approved High PR behind: updates instead of merging" merge 'decision: updating branch$'
base; set_fx review.json '.risk = "High"'; approved; echo '{"behind_by": 1}' > "$F/compare.json"
      expect_not "approved High PR behind: no merge" merge 'decision: merged$'
base; set_fx review.json '.risk = "High"'; approved; echo '{"behind_by": 1}' > "$F/compare.json"
      expect "approved High PR behind: asks for a new Approve" merge 'Approve the updated head'
base; set_fx review.json '.risk = "High"'; approved; echo '{"behind_by": 1}' > "$F/compare.json"
      expect "approved High PR behind, comment mode: would update" comment 'decision: would update the branch$'
dotgithub() { files '[{"filename": ".github/scripts/x.sh", "patch": "+x"}]'; }
base; approved; dotgithub
      expect "approved High PR touching .github/scripts without green Lint automation: waits" merge 'decision: waiting: Lint automation$'
base; approved; dotgithub
      expect_not "approved .github PR without green Lint automation: no merge" merge 'decision: merged$'
base; approved; dotgithub
      echo '{"workflow_runs": [{"status": "completed", "conclusion": "failure"}]}' > "$F/lint-runs.json"
      expect "approved .github PR with red Lint automation: waits" merge 'decision: waiting: Lint automation$'
base; approved; dotgithub
      echo '{"workflow_runs": [{"status": "completed", "conclusion": "success"}]}' > "$F/lint-runs.json"
      expect "approved .github PR with green Lint automation: merges" merge 'decision: merged$'

# An owner Approve on a needs-human PR's head merges it; hold always wins.
base; set_fx pr.json '.labels = [{"name": "needs-human"}]'; approved
      expect "approve on needs-human PR merges" merge 'decision: merged$'
base; set_fx pr.json '.labels = [{"name": "needs-human"}]'; approved
      expect "approve on needs-human PR removes the label" merge 'DELETE repos/o/r/issues/7/labels/needs-human'
base; set_fx pr.json '.labels = [{"name": "needs-human"}]'; approved; echo '{"behind_by": 1}' > "$F/compare.json"
      expect "approve on behind needs-human PR (Low): update, asks for a new Approve" merge 'Approve the updated head'
base; set_fx pr.json '.labels = [{"name": "needs-human"}]'; approved 2222222222222222222222222222222222222222
      expect "needs-human, approval on an older head: do nothing" merge 'labeled hold/needs-human'
base; set_fx pr.json '.labels = [{"name": "needs-human"}]'
      expect "needs-human, no approval: do nothing" merge 'labeled hold/needs-human'
base; set_fx pr.json '.labels = [{"name": "hold"}, {"name": "needs-human"}]'; approved
      expect "hold still wins over approve" merge 'labeled hold'
base; set_fx pr.json '.labels = [{"name": "hold"}]'; approved
      expect_not "hold with approve: no merge" merge 'decision: merged$'
needs_human_red() { set_fx pr.json '.labels = [{"name": "needs-human"}]'; approved; set_fx jobs.json '.jobs[0].conclusion = "failure"'; }
base; needs_human_red; expect "approved needs-human PR, red CI: stops" merge 'decision: approved, but not clean$'
base; needs_human_red; expect_not "approved needs-human PR, red CI: no fix round" merge 'fix round'
base; needs_human_red; echo "Could not resolve com.android.tools.build:gradle:9.0.0" > "$F/failed.log"
      expect_not "approved needs-human PR, flaky-looking red CI: no re-run" merge 're-running'
base; needs_human_red; thread; set_fx pr.json '.labels = [{"name": "needs-human"}, {"name": "fix-round-3"}]'
      expect_not "approved needs-human PR at the round cap: no new hand-off" merge 'handed off|labels\[\]=needs-human'
# Update-branch thrash: skip the update when main gained only docs/design commits, and stop at 3.
prev_updates() {   # <n>: the last state comment says the judge already updated this PR n times
  jq -n --argjson n "$1" '[{id: 1, user: {login: "github-actions[bot]"}, body: "<!-- claude-judge -->\n<!-- judge-state {\"key\":\"x\",\"action\":\"updating branch\",\"updates\":\($n)} -->"}]' > "$F/comments.json"
}
base; echo '{"behind_by": 3, "files": [{"filename": "README.md"}, {"filename": "design/x.png"}]}' > "$F/compare.json"
      expect "behind only by docs/design commits: merges without update" merge 'decision: merged$'
base; echo '{"behind_by": 3, "files": [{"filename": "README.md"}, {"filename": "design/x.png"}]}' > "$F/compare.json"
      expect_not "behind only by docs/design commits: no update" merge 'decision: updating branch$'
base; echo '{"behind_by": 3, "files": [{"filename": "README.md"}, {"filename": "app/src/main/java/B.kt"}]}' > "$F/compare.json"
      expect "behind by a code commit too: updates" merge 'decision: updating branch$'
base; echo '{"behind_by": 3, "files": [{"filename": ".github/workflows/ci.yml"}]}' > "$F/compare.json"
      expect "behind by a ci.yml change: updates" merge 'decision: updating branch$'
base; echo '{"behind_by": 3, "files": []}' > "$F/compare.json"
      expect "behind with an empty file list: updates (fail closed)" merge 'decision: updating branch$'
base; echo '{"behind_by": 1}' > "$F/compare.json"; prev_updates 3
      expect "third update reached: ready to merge instead of a 4th update" merge 'decision: ready to merge$'
base; echo '{"behind_by": 1}' > "$F/compare.json"; prev_updates 3
      expect_not "third update reached: no 4th update" merge 'decision: updating branch$'
base; echo '{"behind_by": 1}' > "$F/compare.json"; prev_updates 3
      expect "third update reached: tells the owner" merge 'already updated the branch 3 times and stops there. Merge it yourself'
base; echo '{"behind_by": 1, "files": [{"filename": "docs/X.md", "previous_filename": "app/src/main/X.kt", "status": "renamed"}]}' > "$F/compare.json"
      expect "main renamed a source file into docs: updates" merge 'decision: updating branch$'
base; prev_updates 2
      expect "counter survives a non-update decision" merge '"action":"merged","updates":2'
base; echo '{"behind_by": 1}' > "$F/compare.json"; prev_updates 2
      expect "second update still happens" merge 'decision: updating branch$'
base; echo '{"behind_by": 1}' > "$F/compare.json"; prev_updates 1
      expect "update increments the counter" merge '"updates":2'
base; echo '{"behind_by": 1}' > "$F/compare.json"
      expect "first update starts the counter" merge '"updates":1'
base; expect_not "no update: no counter in the state" merge '"updates"'

base; echo '{"behind_by": null}' > "$F/compare.json"
      expect "behind unreadable: waits" merge "decision: waiting: can't read behind$"
base; echo '{"behind_by": null}' > "$F/compare.json"
      expect_not "behind unreadable: no merge" merge 'decision: merged$'
base; expect_not "merge without needs-human: no label removal" merge 'labels/needs-human'

base; thread; set_fx threads.json '.data.repository.pullRequest.reviewThreads.pageInfo = {hasNextPage: true}'
      expect "more threads than one page: hands off" merge "decision: handed off$"
base; thread; set_fx threads.json '.data.repository.pullRequest.reviewThreads.pageInfo = {hasNextPage: true}'
      expect "more threads than one page: says why" merge 'too many review threads to judge reliably'
base; thread; set_fx threads.json '.data.repository.pullRequest.reviewThreads.pageInfo = {hasNextPage: true}'
      expect_not "more threads than one page: no merge" merge 'decision: merged$'

# ---------------------------------------------------------------- Claude usage limit on the review
# The review job failed and its log carries the transcript action's `claude-usage-limit <json>` line.
limit_review() {   # <reset epoch> [run attempt]
  rm -f "$F/review.json"
  set_fx jobs.json '(.jobs[] | select(.name == "review")) |= (.conclusion = "failure" | .id = 55)'
  set_fx runs.json ".workflow_runs[0].run_attempt = ${2:-1}"
  printf 'review\tCheck\t2026-12-21T14:23:51Z claude-usage-limit {"message":"You have hit your 5-hour limit · resets 5:50pm (UTC)","reset":%s}\n' "$1" > "$F/failed.log"
}
FUTURE=$(( $(date -u +%s) + 3600 )) PAST=$(( $(date -u +%s) - 60 ))
base; limit_review "$FUTURE"
      expect "review hit the usage limit: wait" merge 'decision: waiting: Claude usage limit$'
base; limit_review "$FUTURE"
      expect "usage-limit wait: reset in the state" merge "judge-state \\{.*\"reset\":$FUTURE\\}"
base; limit_review "$FUTURE"
      expect_not "usage-limit wait: no re-run before the reset" merge 'gh run rerun'
base; limit_review "$PAST"
      expect "usage limit has reset: re-run only the review job" merge 'would run: gh run rerun 100 -R o/r --job 55'
base; limit_review "$PAST"
      expect "usage limit has reset: says so" merge 'decision: review re-run: Claude usage limit$'
base; limit_review "$FUTURE"; echo '[{"filename": ".github/workflows/ci.yml", "patch": "+x"}]' > "$F/files.json"
      expect "workflow PR at the usage limit: waits, no hand-off" merge 'decision: waiting: Claude usage limit$'
base; limit_review "$PAST" 4; echo '[{"filename": ".github/workflows/ci.yml", "patch": "+x"}]' > "$F/files.json"
      expect "usage limit on the 4th attempt: workflow PR handed off as before" merge 'decision: handed off$'
base; limit_review "$PAST" 4
      expect "usage limit on the 4th attempt: plain wait as before" merge 'decision: waiting: review unavailable$'
base; limit_review "99999999999"
      expect "implausible reset: not a usage limit" merge 'decision: waiting: review unavailable$'
base; limit_review "$FUTURE"; set_fx jobs.json '(.jobs[] | select(.name == "review")) |= (.conclusion = "success")'
      echo '{"ok": false}' > "$F/review.json"
      expect "review job succeeded: the log isn't read" merge 'decision: waiting: review unavailable$'

base; expect "mode off: nothing" off "mode 'off': nothing to do"

echo "$pass passed, $fail failed"
[ "$fail" -eq 0 ]
