---
name: release
description: Use when shipping a new version of Commit Grid Widget to Google Play, bumping versionCode or versionName, dispatching release.yml, or when a release run fails because the tag already exists.
---

# Releasing to Google Play

## Steps

1. **Check Remote Config** in the Firebase console: `github_token` and `github_url` are set. They have no
   in-app default: the token must never be in the APK. Also check `years`, `repeat_interval` (hours) and
   `support_email`.
2. **Check the version on main.** Main already holds the next patch (the bump job moves it after each
   release); open a version PR only for a minor or major bump (`versionCode` +1 and `versionName` in
   `app/build.gradle.kts`). The judge treats version lines as High risk, so the owner merges. The run fails
   early when the `versionName` tag already exists on another commit.
3. **Dispatch** `release.yml`:
   ```bash
   gh workflow run release.yml -f track=internal -f status=completed   # optional: -f release_notes="…"
   ```
   - `track`: `internal`, `alpha`, `beta` or `production`
   - `status`: `draft` while the listing has never been published, otherwise `completed`
   - `dry_run`: `-f dry_run=true` builds and signs, then stops: no Play upload, no tag, no bump. Use it to
     check a release before the real one. It still waits for the `release` environment approval.
   - `release_notes`: Play "What's new", 500 characters at most. Empty: Claude writes them from the
     commits since the last tag. To write them by hand, follow the `release-notes` skill.
4. **Approve the deployment**: the `release` job waits for the owner's approval of the `release`
   environment (main only; one click per release). The keystore secrets and `PLAY_SERVICE_ACCOUNT_JSON`
   live in that environment.
5. **Watch it**: `gh run list --workflow release.yml`, then `gh run view <id> --log-failed`.

## What the run does

It pins main HEAD, runs CI on it (skipped if `build`, `unit-tests` and `android-test` already passed on
that commit; `lint` counts too), builds a signed `:app:bundleRelease`, uploads it to Play (job `release`),
then the `tag` job pushes the bare `versionName` tag (for example `1.1.0`) and the `bump-version` job bumps
the patch version on main with the `release-version-bump` deploy key. Pull main afterwards.

Without release notes, Claude writes them from the commits. If they (or notes you typed) name GitHub or
Octocat, Claude's are replaced with `• Bug fixes and performance improvements`; yours fail the run, so
reword and re-run.

## Recovery

- **The upload succeeded but the tag or bump failed**: re-run the workflow. `prepare` sees the tag on the
  release commit (`already_released`) or, if the tag never got pushed, the build runs again and Play
  rejects the duplicate versionCode. In that second case, create the tag by hand on the released commit
  (creating tags is allowed), then re-run: the build and upload are skipped, and the tag and bump
  jobs run.
- **A failure before the upload**: nothing was released and no tag exists. Fix the cause and re-run.
- **A tag on the wrong commit**: only the owner can fix it. A tag ruleset blocks deleting, moving and
  force-pushing tags, so the owner lifts it briefly or bumps `versionName` on main instead.

## Store assets

For a release with new screenshots or texts, see the `store-assets` skill.
