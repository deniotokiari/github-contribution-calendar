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
   environment (main only; one click per release). The environment holds no secrets: the keystore
   secrets and `PLAY_SERVICE_ACCOUNT_JSON` are repo secrets.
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

`prepare` pins the current main HEAD on every dispatch and on "Re-run all jobs", so a full re-run is only
safe while main still is the release commit.

- **A failure after the `release` job succeeded (the tag or the bump failed)**: use GitHub's "Re-run
  failed jobs" on the same run. It reuses `prepare`'s outputs and the release job's success: no rebuild
  and no new approval. This also closes the case "upload ok, tag push failed".
- **A failure before or during the upload**: nothing was released and no tag exists. Fix the cause, then
  "Re-run all jobs" or dispatch again. This works only while main HEAD is still the release commit. If main
  has moved, bump `versionName`/`versionCode` on main first and release that.
- **A tag on the wrong commit**: only the owner can fix it. A tag ruleset blocks deleting, moving and
  force-pushing tags, so the owner lifts it briefly or bumps `versionName` on main instead.

An `already_released` re-run and a dry run both still wait for the `release` environment approval.

## Store assets

For a release with new screenshots or texts, see the `store-assets` skill.
