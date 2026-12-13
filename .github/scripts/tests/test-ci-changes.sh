#!/usr/bin/env bash
# Tests for ci-changes.sh: a list of changed files in, the checks to run out.
#
#   .github/scripts/tests/test-ci-changes.sh        (run by lint.yml; needs bash)
set -euo pipefail

TESTS=$(cd "$(dirname "$0")" && pwd)
CLASSIFY="$TESTS/../ci-changes.sh"
SRC=app/src/main/java/pl/deniotokiari/githubcontributioncalendar
pass=0 fail=0

# expect <name> <files, one per line> <build unit android lint, as 1/0> [skipped]
expect() {
  local got want b u a l k
  got=$(printf '%s' "$2" | "$CLASSIFY")
  read -r b u a l <<<"$3"
  tf() { if [ "$1" = 1 ]; then echo true; else echo false; fi; }
  # ktlint covers Kotlin: on whenever build, unit or android is
  k=0; if [ "$b" = 1 ] || [ "$u" = 1 ] || [ "$a" = 1 ]; then k=1; fi
  want=$(printf 'build=%s\nunit=%s\nandroid=%s\nlint=%s\nktlint=%s\nskipped=%s' \
    "$(tf "$b")" "$(tf "$u")" "$(tf "$a")" "$(tf "$l")" "$(tf "$k")" "${4:-}")
  if [ "$got" = "$want" ]; then
    pass=$((pass + 1)); echo "ok   $1"
  else
    fail=$((fail + 1)); echo "FAIL $1"; diff <(echo "$want") <(echo "$got") | sed 's/^/     /' || true
  fi
}
ALL="1 1 1 1"
NONE="0 0 0 0"
NONE_SKIPPED="build, unit-tests, android-test, lint"

# Nothing to build
expect "markdown" "README.md" "$NONE" "$NONE_SKIPPED"
expect "nested markdown" "app/src/main/README.md" "$NONE" "$NONE_SKIPPED"
expect "design assets" "design/v17/screens/home.png" "$NONE" "$NONE_SKIPPED"
expect "excalidraw" "app-dd.excalidraw" "$NONE" "$NONE_SKIPPED"
expect "gitignore and license" $'.gitignore\nLICENSE' "$NONE" "$NONE_SKIPPED"
expect "repo automation" $'.github/scripts/lib.sh\n.github/workflows/lint.yml\n.github/README.md' "$NONE" "$NONE_SKIPPED"
expect "this script" ".github/scripts/ci-changes.sh" "$NONE" "$NONE_SKIPPED"

# One test suite
expect "test-only change sets ktlint=true" "app/src/test/java/x/FooTest.kt" "0 1 0 0" "build, android-test, lint"
expect "unit tests only" "app/src/test/java/x/FooTest.kt" "0 1 0 0" "build, android-test, lint"
expect "android tests only" "app/src/androidTest/java/x/FooTest.kt" "0 0 1 0" "build, unit-tests, lint"
expect "both test suites" $'app/src/test/A.kt\napp/src/androidTest/B.kt' "0 1 1 0" "build, lint"
expect "unit tests + docs" $'app/src/test/A.kt\nREADME.md' "0 1 0 0" "build, android-test, lint"

# Everything
for d in ui data domain network analytics core work; do
  expect "main source: $d/" "$SRC/$d/Foo.kt" "$ALL"
done
expect "app root file" "$SRC/AppModule.kt" "$ALL"
expect "resources" "app/src/main/res/values/strings.xml" "$ALL"
expect "manifest" "app/src/main/AndroidManifest.xml" "$ALL"
expect "graphql" "app/src/main/graphql/QueryUserContribution.graphql" "$ALL"
expect ":core:misc" "core/misc/src/main/java/Logger.kt" "$ALL"
expect "version catalog" "gradle/libs.versions.toml" "$ALL"
expect "app build script" "app/build.gradle.kts" "$ALL"
expect "build-logic" "build-logic/convention/build.gradle.kts" "$ALL"
expect "ci.yml" ".github/workflows/ci.yml" "$ALL"
expect "composite action" ".github/actions/setup-android-env/action.yml" "$ALL"
expect "unknown path" "something/new.txt" "$ALL"
expect "main source + docs" $'README.md\n'"$SRC/ui/Foo.kt" "$ALL"
expect "test + main source" $'app/src/test/A.kt\n'"$SRC/domain/Foo.kt" "$ALL"

# Fails open
expect "empty list" "" "$ALL"
expect "blank lines only" $'\n\n' "$ALL"

echo "$pass passed, $fail failed"
[ "$fail" -eq 0 ]
