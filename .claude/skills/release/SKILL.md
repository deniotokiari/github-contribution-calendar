---
name: release
description: Use when shipping a new version of Commit Grid Widget to Google Play, bumping versionCode or versionName, dispatching release.yml, or when a release run fails because the tag already exists.
---

# Releasing to Google Play

## Steps

1. **Check Remote Config** in the Firebase console: `github_token` and `github_url` are set. They have no
   in-app default: the token must never be in the APK. Also check `years`, `repeat_interval` (hours) and
   `support_email`.
2. **Bump the version on main first**, through a PR: `versionCode` (+1) and `versionName` in
   `app/build.gradle.kts`. The judge treats version lines as High risk, so the owner merges. The run fails
   early when the `versionName` tag already exists on another commit.
3. **Dispatch** `release.yml`:
   ```bash
   gh workflow run release.yml -f track=internal -f status=completed   # optional: -f release_notes="…"
   ```
   - `track`: `internal`, `alpha`, `beta` or `production`
   - `status`: `draft` while the listing has never been published, otherwise `completed`
   - `release_notes`: Play "What's new", 500 characters at most. Empty: Claude writes them from the
     commits since the last tag. To write them by hand, follow the `release-notes` skill.
4. **Watch it**: `gh run list --workflow release.yml`, then `gh run view <id> --log-failed`.

## What the run does

It pins main HEAD, runs CI on it (skipped if `build`, `unit-tests` and `android-test` already passed on
that commit), builds a signed `:app:bundleRelease`, uploads it to Play, tags `versionName`, then bumps
the patch version on main with the `release-version-bump` deploy key. Pull main afterwards.

## Store assets

For a release with new screenshots or texts, see the `store-assets` skill.
