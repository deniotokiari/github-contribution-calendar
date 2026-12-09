---
name: release-notes
description: Use when writing the Google Play "What's new" text for a Commit Grid Widget release (release.yml's notes job, or by hand for the release_notes input).
disable-model-invocation: true
---

# Play "What's new" text

## Inputs

The version name and code, and a commit range. Read the changes with
`git log --no-merges --stat <range>`, and `git diff <range>` where the subjects are unclear.

## Output

Plain text, at most 450 characters. One short line per change, each starting with "• ".

## Rules

- Write for app users: what they notice (features, fixes, speed, look). Leave out refactors, CI, build,
  version bumps, lint and dependency updates unless users would feel them.
- If nothing is user-visible, write "• Bug fixes and performance improvements".
- Never mention GitHub, Octocat or GitHub's logo; say "contributions" or "contribution calendar"
  instead.
- Don't invent changes that aren't in the commits.
