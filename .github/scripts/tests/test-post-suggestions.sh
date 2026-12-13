#!/usr/bin/env bash
# post-suggestions.py with SUGGEST_DIFF (the finish job has no checkout): the diff comes from a file and
# the base file's lines from the contents API (tests/gh, contents.txt). A wrapper gh records the POSTs
# (not print-only mode, so the contents lookup really happens).
#
#   .github/scripts/tests/test-post-suggestions.sh        (needs bash, python3 and jq)
set -euo pipefail

TESTS=$(cd "$(dirname "$0")" && pwd)
PY="$TESTS/../post-suggestions.py"
pass=0 fail=0
F=$(mktemp -d); trap 'rm -rf "$F"' EXIT

printf 'line1\nline2\nline3\n' > "$F/contents.txt"
cat > "$F/d.diff" <<'D'
diff --git a/f.txt b/f.txt
--- a/f.txt
+++ b/f.txt
@@ -2,1 +2,1 @@
-line2
+LINE2
@@ -3,0 +4,1 @@
+line4
diff --git a/../evil b/../evil
--- a/../evil
+++ b/../evil
@@ -1,0 +2,1 @@
+x
D

mkdir -p "$F/bin"
cat > "$F/bin/gh" <<'G'
#!/usr/bin/env bash
if [ "$1" = api ] && [ "$2" = -X ] && [ "$3" = POST ]; then
  { echo "POST $4"; cat; echo; } >> "$FIXTURES/posted.log"; echo '{"html_url":"u"}'; exit 0
fi
case "$*" in *contents/../evil*|*contents/*..*) echo "CONTENTS-TRAVERSAL $*" >> "$FIXTURES/posted.log" ;; esac
exec "$TESTS/gh" "$@"
G
chmod +x "$F/bin/gh"
out=$(PATH="$F/bin:$PATH" TESTS="$TESTS" FIXTURES="$F" REPO=o/r PR=7 SUGGEST_DIFF="$F/d.diff" python3 "$PY" abc123)
log=$(cat "$F/posted.log")

check() { # <name> <condition result>
  if "${@:2}"; then pass=$((pass + 1)); echo "ok   $1"; else fail=$((fail + 1)); echo "FAIL $1"; awk '{print "     | " $0}' <<<"$log"; fi
}
has() { grep -qF -- "$1" <<<"$log"; }
check "summary: two suggestions, one fallback" test "$(jq -c . <<<"$out")" = '{"posted":["u","u"],"fallback":1}'
check "replacement: line 2 suggestion" has '"line": 2'
check "replacement: suggests LINE2" has 'suggestion\nLINE2\n'
check "insertion: anchored on the base line 3 (from the contents API) and keeps it" has 'suggestion\nline3\nline4\n'
check "insertion: commit_id is the base sha" has '"commit_id": "abc123"'
# shellcheck disable=SC2016 # $1 expands inside bash -c, not here
check "path with ..: no contents call" bash -c '! grep -q CONTENTS-TRAVERSAL <<<"$1"' _ "$log"
check "path with ..: goes to the fallback comment" has 'Make these edits by hand'

echo "$pass passed, $fail failed"
[ "$fail" -eq 0 ]
