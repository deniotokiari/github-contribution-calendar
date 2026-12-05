#!/usr/bin/env bash
# Redacts secrets from a file in place before it is uploaded as an artifact. Artifacts of a public
# repo can be downloaded by anyone signed in to GitHub, and log masking doesn't apply to them.
#
#   redact.sh <file>
#
# Env (each optional): CONFIG (local.properties content: every value of 8+ characters is redacted),
# GOOGLE_SERVICES (google-services.json: every string value of 20+ characters is redacted),
# REDACT_VALUES (extra values, one per line).
# Token-shaped strings (GitHub, Anthropic, Google API keys, private keys) are redacted always.
set -euo pipefail

file=${1:?usage: redact.sh <file>}
[ -f "$file" ] || exit 0

values=$(mktemp)
trap 'rm -f "$values"' EXIT
{
  printf '%s\n' "${CONFIG:-}" | sed -n 's/^[^#=]*=[[:space:]]*//p'
  printf '%s' "${GOOGLE_SERVICES:-}" | grep -oE '"[^"]{20,}"' | tr -d '"' || true
  printf '%s\n' "${REDACT_VALUES:-}"
} | awk 'length($0) >= 8' | sort -u > "$values"

# Literal (not regex) replacement of each value, longest first, then token patterns.
VALUES_FILE=$values perl -0pi -e '
  BEGIN {
    local $/ = "\n";
    open(my $fh, "<", $ENV{VALUES_FILE}) or die;
    @v = sort { length($b) <=> length($a) } grep { length } map { chomp; $_ } <$fh>;
  }
  for my $s (@v) {
    (my $j = $s) =~ s/(["\\\/])/\\$1/g;   # the same value JSON-escaped, as it appears in a transcript
    s/\Q$s\E/***REDACTED***/g;
    s/\Q$j\E/***REDACTED***/g;
  }
  s/\b(gh[pousr]_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,})\b/***REDACTED***/g;
  s/\bsk-ant-[A-Za-z0-9_-]{20,}/***REDACTED***/g;
  s/\bAIza[0-9A-Za-z_-]{30,}/***REDACTED***/g;
  s/-----BEGIN [A-Z ]*PRIVATE KEY-----.*?-----END [A-Z ]*PRIVATE KEY-----/***REDACTED***/gs;
' "$file"
