#!/usr/bin/env bash
# The UI-test gap rule, shared by agent-judge.sh and agent-pr-fix.yml so the two can't drift: a PR
# that changes UI code (a path under app/src/main/java/ containing /ui/, except /ui/viewmodel/ and
# /ui/theme/) without changing any file under app/src/androidTest/ gets one blocking finding. Golden
# screenshots (app/src/androidTest/assets/goldens/) don't count: a re-recorded PNG isn't a test.
#
#   gh api --paginate "repos/$REPO/pulls/$PR/files" --jq '.[] | {filename}' | jq -s . | ui-test-gap.sh
#
# stdin: JSON array of PR files (objects with `filename` and optionally `status`; "removed" files don't count). stdout: JSON array of findings in
# review.json's `unposted` shape ({severity, path, line, body}): one finding, or []. Exit 0 either way.
# shellcheck disable=SC2016 # backticks in single quotes are Markdown, not command substitution
set -euo pipefail

BODY='`ui/` changed without an instrumented test: add or update one in app/src/androidTest (see CLAUDE.md, UI tests)'

jq -c --arg body "$BODY" '
  map(select((.status // "modified") != "removed")) as $live
  | if any($live[]; .filename | startswith("app/src/main/java/") and test("/ui/") and (test("/ui/(viewmodel|theme)/") | not))
     and (any($live[]; .filename | startswith("app/src/androidTest/")
                         and (startswith("app/src/androidTest/assets/goldens/") | not)) | not)
  then [{severity: "blocker", path: "app/src/androidTest", line: null, body: $body}]
  else [] end'
