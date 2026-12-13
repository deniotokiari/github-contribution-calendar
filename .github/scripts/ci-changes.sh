#!/usr/bin/env bash
# Decides which CI checks a PR needs from its changed files (ci.yml's `changes` job). Reads one path
# per line on stdin and prints GITHUB_OUTPUT lines: build, unit, android, lint, ktlint (true/false) and
# skipped (the skipped check names, comma-separated, empty when none).
#
#   gh api --paginate repos/OWNER/REPO/pulls/N/files --jq '.[].filename' | ci-changes.sh
#
# Each file turns on the checks it can break:
#   - docs, design assets, repo automation (except ci.yml and the composite actions): none;
#   - app/src/test/: unit-tests; app/src/androidTest/: android-test (lint skips test sources and
#     the APK doesn't change);
#   - anything else (all of app/src/main, GraphQL, :core:misc, Gradle and build config, ci.yml, the
#     composite actions, unknown paths): all four. The instrumented tests import ui/, data/,
#     domain/, network/, analytics/ and core/, so any main source change runs them.
# ktlint is true whenever build, unit or android is (it checks Kotlin sources, tests included).
# Fails open: an empty list means all four. Tests: tests/test-ci-changes.sh.
set -euo pipefail

build=false unit=false android=false lint=false
seen=false
while IFS= read -r f || [ -n "$f" ]; do
  [ -n "$f" ] || continue
  seen=true
  case "$f" in
    .github/workflows/ci.yml|.github/actions/*) build=true unit=true android=true lint=true ;;
    *.md|design/*|*.excalidraw|.github/*|.gitignore|LICENSE*) ;;
    app/src/test/*) unit=true ;;
    app/src/androidTest/*) android=true ;;
    *) build=true unit=true android=true lint=true ;;
  esac
done
if [ "$seen" = false ]; then build=true unit=true android=true lint=true; fi

ktlint=false
if [ "$build" = true ] || [ "$unit" = true ] || [ "$android" = true ]; then ktlint=true; fi

skipped=""
[ "$build" = true ] || skipped="$skipped, build"
[ "$unit" = true ] || skipped="$skipped, unit-tests"
[ "$android" = true ] || skipped="$skipped, android-test"
[ "$lint" = true ] || skipped="$skipped, lint"

echo "build=$build"
echo "unit=$unit"
echo "android=$android"
echo "lint=$lint"
echo "ktlint=$ktlint"
echo "skipped=${skipped#, }"
