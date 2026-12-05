# GitHub Actions

## Workflows

| Workflow | Trigger | What it does |
|---|---|---|
| `ci.yml` (**CI**) | PRs, push to `main`, called by `release.yml` | `build` (`assembleDebug`) and `unit-tests` (`testDebugUnitTest`) in parallel; on PRs from this repo, a `review` job runs Claude after them |
| `claude-fix-ci.yml` | CI finished on `main`, or manual | Failure: Claude fixes it in a PR or opens an issue. Success with warnings: fixes what it can, opens issues for the rest |
| `claude.yml` | `@claude` in issues, PR comments, reviews | Claude answers, investigates or opens a fix PR |
| `release.yml` | Manual | Runs CI on main HEAD, tags `versionName`, builds a signed bundle, uploads to Google Play, bumps the patch version |

Environment setup (config files from secrets, JDK 17, Android SDK, Gradle cache) lives in one composite
action, `.github/actions/setup-android-env`, used by every workflow that runs Gradle.

## Required checks

`main` has a ruleset ("main: CI must pass") that requires `build` and `unit-tests` to pass before a PR
can merge. Admins and deploy keys can bypass it. The release version bump pushes to `main` with the
write deploy key `release-version-bump` (private key in `RELEASE_BUMP_DEPLOY_KEY`); `GITHUB_TOKEN`
can't bypass rulesets on a personal repo.

## PR review

The `review` job posts one **Claude review** comment per PR and edits it on every push:
summary, risk level (Low/Medium/High) with reasons, CI result, and findings grouped by Kotlin,
Android/Compose/Glance, architecture and tests. Specific problems also get inline comments.

What it checks and how it rates risk is in [`review-guidelines.md`](review-guidelines.md). Edit that file
to change the review; the workflow doesn't need to change. It's skipped for draft PRs, fork PRs and bot
PRs, except Claude's own fix PRs (`claude[bot]`), which get checks and a review like any other PR.

## Fork PRs

Forks don't get secrets. `build` and `unit-tests` still run, using `ci/placeholder-google-services.json`
and an empty GitHub token, which is enough to compile and run unit tests. The review and the test report
check are skipped. `release.yml` sets `require-config`, so a release fails rather than use placeholders.

## Dependabot

[`dependabot.yml`](dependabot.yml) opens update PRs every Monday: one grouped PR for all Gradle minor and
patch updates (version catalog and Gradle wrapper), one PR per major update, and one grouped PR for
GitHub Actions (workflows and the composite action). Dependabot PRs get no Actions secrets, so they run
like fork PRs: `build` and `unit-tests` use the placeholder config, and the test report check and the
review are skipped.

Many libraries are built with recent Kotlin metadata, so an update can fail to compile until Kotlin is
bumped. A red CI on a Dependabot PR usually means that, not a broken library.

## Secrets

| Secret | Used by | Content |
|---|---|---|
| `GOOGLE_SERVICES` | all Gradle jobs | `app/google-services.json` |
| `CONFIG` | all Gradle jobs | `local.properties` (`github.token`, `github.url`) |
| `CLAUDE_CODE_OAUTH_TOKEN` | review, `claude.yml`, `claude-fix-ci.yml`, release notes | Claude Code OAuth token |
| `RELEASE_KEYSTORE_BASE64`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD` | `release.yml` | Upload keystore and its credentials |
| `PLAY_SERVICE_ACCOUNT_JSON` | `release.yml` | Google Play service account key |
| `RELEASE_BUMP_DEPLOY_KEY` | `release.yml` (bump-version) | Private key of the write deploy key `release-version-bump` |

## Debugging

`gh run list` and `gh run view <run-id> --log-failed`. Logs need auth.
