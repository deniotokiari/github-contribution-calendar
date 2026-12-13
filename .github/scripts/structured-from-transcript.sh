#!/usr/bin/env bash
# Recover the agent's structured answer from claude-code-action's execution file.
#
#   structured-from-transcript.sh <execution_file>
#
# The action drops structured_output when it fails after the agent already answered (e.g. "exceeding
# the configured maximum" turns). The answer is still in the transcript: the input of the last
# StructuredOutput tool call. Prints it as compact JSON, or nothing. Always exits 0.
set -euo pipefail

file=${1:-}
[ -n "$file" ] && [ -f "$file" ] || exit 0

jq -c '[.[]? | select(.type == "assistant") | .message.content[]?
        | select(.type == "tool_use" and .name == "StructuredOutput") | .input] | last // empty' \
  "$file" 2>/dev/null || true
exit 0
