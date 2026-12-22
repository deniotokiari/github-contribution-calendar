# GitHub Actions

## Workflows

| Workflow | Trigger | What it does |
|---|---|---|
| `ci.yml` (**CI**) | PRs, push to `main`, called by `release.yml` | `build` (`assembleDebug`, plus an unsigned `assembleRelease` R8 smoke on pushes to `main` only), `unit-tests` (`testDebugUnitTest`), `android-test` (`ciGroupDebugAndroidTest` on a Gradle Managed Device, API 34 emulator with KVM; uploads `android-test-results`) and `lint` (`lintDebug`, uploads `lint-report`, plus `ktlintCheck`) in parallel, all four required; on PRs from this repo, a `review` job runs Claude after them |
| `agent-issue.yml` | Owner opens an issue, adds `auto-fix`, or comments on a `needs-info` issue; or dispatched (by the drip) | Agent loop: Claude turns the issue into a fix PR, asks a question (`needs-info`), or declines with `needs-human` (instructions: the `issue-fix` skill) |
| `agent-issue-drip.yml` | Daily 06:17 UTC (best-effort backstop; re-adding `queued` as the owner starts it at once), an agent PR closed, manual, or `workflow_call` | Agent loop: dispatches `agent-issue.yml` for queued weekly-review bundle issues while agent slots are free; closes a bundle as not planned when its agent PR was closed unmerged |
| `agent-judge.yml` | CI finished on a PR, manual, or every 2 h (job `sweep`) | Agent loop: merges the PR, starts a fix round, marks it `ready-to-merge`, or hands it to the owner (rules, no model). The sweep decides again on PRs waiting for the merge cap or for mergeability, and restarts runs Claude's usage limit stopped (below) |
| `agent-pr-fix.yml` | Dispatched by the judge, by `agent-events.yml`, or by hand | Agent loop: Claude fixes open review threads, failed CI and conflicts on the PR branch (instructions: the `pr-fix` skill) |
| `agent-events.yml` | Owner removes `hold`/`needs-human` from an in-scope PR (job `judge`), submits "Request changes" (job `fix`) or approves (job `approve`); any PR merged into the default branch (job `merged`) | Dispatches `agent-judge.yml` for the PR, or `agent-pr-fix.yml` with `reason=owner-review`, so the jobs with secrets run from main, not the PR's merge ref. `merged` cancels the PR's in-flight `agent-pr-fix.yml` runs (run-name `fix PR #<n>`) and removes labels: `needs-human`/`ready-to-merge` from the PR, `needs-human`/`in-progress` from its issues |
| `weekly-review.yml` | Saturdays 04:23 UTC, or manual | Weekly project review (instructions: the `weekly-review` skill): six read-only Claude angles and a triage file bundle issues for the agent loop (`weekly-review` + `queued`), held-back issues for the owner and a summary; then runs the drip |
| `agent-audit.yml` | Mondays 05:37 UTC, or manual | Weekly audit of the agent loop (instructions: the `agent-audit` skill): metrics, a re-review of every PR it merged by itself, anomalies; posts issues labeled `agent-audit` |
| `review-eval.yml` | Weekly (Sunday), or manual | Runs the review skill on seeded-bug patches and scores the results (no model in the scoring) |
| `branch-cleanup.yml` | Sundays 02:47 UTC, or manual (dry run by default) | Deletes old remote branches: those whose merged PR has their current head, those whose PR was closed unmerged more than 14 days ago, and those with no PR and no commit for 14 days. Never `main`, `archive/*` or a branch with an open PR or that is the base of one. Runs main's `branch-cleanup.sh` with `contents: write` and no checkout. To keep a branch for good, move it under `archive/` |
| `claude.yml` | `@claude` in an issue or PR comment, or a PR review, by someone with write access (an issue's own text never starts it) | Claude answers, investigates or opens a fix PR |
| `release.yml` | Manual | Runs CI on main HEAD (skipped when `build`, `unit-tests` and `android-test` already passed on that commit), writes release notes in a read-only job (Claude with the `release-notes` skill, or your input), builds a signed bundle, uploads to Google Play, then tags `versionName` and bumps the patch version on main |
| `lint.yml` (**Lint automation**) | PRs and pushes to `main` that change `.github/` | `actionlint` (with shellcheck on `run:` blocks), `zizmor` (Actions security audit, settings in `zizmor.yml`), shellcheck on `.github/scripts/` (tests included), every `tests/test-*.sh` (one loop, so a new test needs no workflow edit), the review-eval patch check (every patch must apply), Python syntax check. Not a required check |

Environment setup (`google-services.json` from its secret, JDK 17, Android SDK, Gradle cache) lives in one
composite action, `.github/actions/setup-android-env`, used by every workflow that runs Gradle. CI writes no
`local.properties`: the SDK comes from `ANDROID_HOME`, and the app reads the GitHub token from Remote Config
at runtime, so no build input is secret.

**Gradle cache.** Only a push to main saves the Actions cache (Gradle home, including the build cache),
and in CI `android-test` is the only writer; PR runs, forks and agent runs restore it read-only
and get `FROM-CACHE` task hits. The release job doesn't save it (`cache-read-only: "true"`), so the R8 mapping file never reaches a cache PRs can restore. The
configuration cache isn't saved: setup-gradle needs a `cache-encryption-key` secret for it, and the release
job's entries would hold the signing passwords, for a few seconds of configuration time.

**What runs from main, not from the PR.** The Claude App token can't push `.github/workflows/`, but it
can push `.github/scripts/` and `.github/actions/`. So jobs that hold a write token never run those from
the PR (or from the agent's edits mid-run):
- the review and the fix agent run their scripts (`pr-threads.sh`, `review-record.sh`,
  `review-summary.sh`, `pr-fix-finish.sh`, `post-suggestions.py`) from a copy of main's
  `.github/scripts/` made by the remote action `…/.github/actions/agent-prep@main` (step "Load main's
  scripts and schema"; path in `MAIN_SCRIPTS`). A change to them is used by the review of the PR that
  makes it only after it merges;
- the transcript action `.github/actions/claude-transcript` is used remotely,
  `deniotokiari/github-contribution-calendar/.github/actions/claude-transcript@main`, so the action and the
  `redact.sh` it runs are downloaded from main when the job starts. A change to either takes effect only
  once merged;
- `setup-android-env` is used remotely (`…/.github/actions/setup-android-env@main`) by the jobs that
  check out PR code with a write token: the fix agent (PR branch) and `claude.yml` (merge ref on review
  events). `ci.yml`'s `build`/`unit-tests`/`android-test`/`lint` use the local copy on purpose, so a PR that changes the action
  is tested with its change (they hold a read-only token);
- `agent-issue-drip.yml` runs `agent-issue-drip.sh` from main via `agent-prep` (`scripts: "true"`) with no
  checkout, so a PR's edits to the script never run with its write token;
- `weekly-review.yml`'s `publish` job (`issues: write`) runs `weekly-review-publish.sh` the same way (main's
  copy, no checkout, no model). Its `angle` and `triage` jobs run Claude with `contents: read` only and
  pass claude-code-action that read-only `GITHUB_TOKEN`, so no write token is ever minted for them;
- the job where Claude runs (`fix` in `agent-pr-fix.yml`, `issue` in `agent-issue.yml`) holds `contents: write`,
  `pull-requests: write` and `id-token: write`, never `issues: write` or `actions: write`, and sets no `GH_TOKEN`.
  Each workflow is three jobs: `prepare` (gate, labels, comments and the agent's inputs; no checkout;
  `issues: write`, `actions: read`) → the Claude job (reads the inputs as the artifact `fix-input` /
  `issue-input`) → `finish` (`needs:` both, `if: always()` unless the Claude job was skipped). `finish` runs on
  a fresh runner, so nothing the agent ran (`./gradlew`, git hooks and aliases) can have changed its env files,
  PATH or `$RUNNER_TEMP`: it loads main's scripts through `agent-prep`, downloads the artifacts, has no checkout
  (never the PR's code) and runs `pr-fix-finish.sh` / the issue hand-off with `issues: write` (and `actions: write`
  to re-run the review job, for the fix). The Claude job hands over data only: the artifact `fix-result` /
  `issue-result` (`structured.json`, recovered from the transcript when the action dropped it, plus `suggest.diff`
  in suggest mode, for `post-suggestions.py`, which has no workspace in `finish`; retention 1 day) and the short
  outputs `outcome`, `local_head` and `unpushed` (read from the workspace in a step after Claude, with no token). `findings.json`
  comes to `finish` from `prepare`'s artifact, not from the Claude job, whose agent can write in its folder.
  Neither is ever interpolated into a script with `${{ }}`;
- `GH_TOKEN` is set only on the steps that call `gh`, never on the Claude step: `./gradlew` and
  `git` (aliases) can run any command, so a `--allowedTools` list isn't a sandbox. Every Claude step
  passes `--allowedTools` plus `--permission-mode dontAsk` (last in `claude_args`, so it beats the
  action's own `auto`): anything not listed is denied, not sent to a classifier. claude-code-action
  brings its own token for pushing;
- those jobs check out with `persist-credentials: false`: `actions/checkout` otherwise keeps the job's
  `GITHUB_TOKEN` in a git credentials file that claude-code-action doesn't remove, so Claude's pushes go
  out as `github-actions[bot]` (their PR runs wait for approval) and the code Claude runs can read the token;
- workflows triggered by comments or labels must not share a concurrency group with runs their `if` skips:
  GitHub keeps one pending run per group, so a skipped run would cancel a queued one. `agent-pr-fix.yml` is
  started only by dispatch, so its group is on the workflow. `agent-issue.yml` has three jobs that must stay
  under one lock, so its group is on the workflow too, and the expression repeats `prepare`'s `if`: a run
  that job would skip gets a group of its own (`agent-issue-skip-<run id>`). `test-workflow-policy.sh`
  checks the two conditions share their terms;
- the judge runs from main via `workflow_run`, the fix agent only via `workflow_dispatch` (also for
  owner reviews), and the review reads main's `CLAUDE.md` and `review-guidelines.md`;
- agent skills live in `.claude/skills/` (local sessions find them there). A job that uses one gets
  main's copy through `agent-prep` (`with: skills: "true"`, path in `MAIN_SKILLS`) and its prompt names
  `$MAIN_SKILLS/<name>/SKILL.md`, never the checkout's copy. On `pull_request`, review and comment
  events claude-code-action itself restores `.claude/`, `.mcp.json` and `CLAUDE.md` from the base
  branch before Claude starts; `workflow_dispatch` runs get no such restore, so the fix agent, which
  checks out the PR branch, passes `--setting-sources user` and loads no project `.claude/` at all;
- the agents' structured-output schemas live in `.github/schemas/` and come from main through the same
  `agent-prep` action (`with: schema: <name>`, output `steps.prep.outputs.schema`). It fails on a
  missing or invalid schema, and `lint.yml` checks they are valid JSON without single quotes (they go
  inside `'…'` in `claude_args`).

A remote action is downloaded with its whole repo at main, which is why `agent-prep` and
`claude-transcript` read main's `.github/scripts/` and `.github/schemas/` from `$GITHUB_ACTION_PATH/../..`.
A PR that adds or renames such an action can't use it in its own run (it isn't on main yet).

## Threat model

Who can do what, and what stops it. The repo is public; the loop merges without the owner.

| Actor | Can | Stopped by |
|---|---|---|
| Outsider | Open issues/PRs, comment, reply on threads, fork PRs | Agents and the review read only text by the owner, `claude[bot]`, `github-actions[bot]`; fork PRs get no secrets, no review, no judge; marker comments are checked for author |
| Dependabot | Version bumps; its PR code runs in CI | Majors and `github-actions` updates go to the owner; no fix rounds on its PRs; 7-day cooldown |
| A misled agent (prompt injection via an issue, a dependency, code comments) | Push to `claude/*` and other unprotected branches with the Claude App token; write code that runs in CI | App token can't push `.github/workflows/` or bypass the ruleset; jobs with a write token run main's scripts; the judge reads CI from the run's jobs and trusts the review artifact only with its digest; path floor and quality gates send risky diffs to the owner; merge cap, round caps, daily Claude budget |
| PR code in `build`/`unit-tests`/`android-test`/`lint` | Run anything on the runner with a read-only token (and the job's runtime token, which a process can read from memory) | Can't write comments, so it can't fake the review digest; check runs by name aren't trusted; the cache is saved only by a push to main (`android-test` is the only CI writer) |

Workflows that run on `pull_request` from same-repo branches are safe only because agents cannot push `.github/workflows/`.

| Token | Where | Power |
|---|---|---|
| `GITHUB_TOKEN` | Every job, scoped per job (`permissions: {}` at the top) | Read code; labels, comments, dispatch where granted; never set on a Claude step. The agent-issue and agent-pr-fix jobs where Claude runs have no `issues: write` or `actions: write` (`test-workflow-policy.sh` checks); their `prepare` and `finish` jobs hold them, with no PR code |
| Claude App token | Minted by claude-code-action in the issue/fix/`@claude` jobs; not in the review, weekly-review or eval jobs (they pass `github_token`) | Push branches (not workflows), open PRs; can't bypass the ruleset |
| `MERGE_TOKEN` (owner PAT) | `agent-judge.yml`, which runs from main and no PR code; also read, for its expiry date only, by `agent-audit.yml`'s `collect` job, which runs no model | Merge and update branches; bypasses the ruleset, so the judge checks CI itself |
| `RELEASE_BUMP_DEPLOY_KEY` | `release.yml` prepare and bump jobs | Push the version bump to main |
| Keystore and Play key secrets (repo secrets) | `release.yml` `release` job, the only job with `environment: release` | Sign and upload; the owner approves each run. Repo secrets, so other workflows on main could read them too: the environment gates the release, not the secrets |
| `GITHUB_TOKEN` with `contents: write` | `release.yml` `tag` job only | Push the release tag; the `release` job has `contents: read` and no persisted credentials |

## Action pinning

Third-party actions that run with secrets or write tokens (`anthropics/claude-code-action`,
`r0adkll/upload-google-play`, `dorny/test-reporter`, `android-actions/setup-android`) are pinned to a
commit SHA with a `# vX.Y.Z` comment, so a moved or compromised tag can't change what runs. Dependabot
updates the SHA and the comment together (weekly, 7-day cooldown). GitHub's own `actions/*` and
`gradle/actions` stay on major tags. When adding a third-party action, pin it the same way:
`gh api repos/<owner>/<repo>/commits/<tag> --jq .sha`. `zizmor` in `lint.yml` enforces this policy
(`zizmor.yml`), along with persisted checkout credentials, template injection and dangerous triggers;
every exception there says why.

**`android-actions/setup-android`** must stay at v4 or later: v3 tries to install the `tools` SDK
package by default, Google no longer serves it, and the step fails.

## Releasing

`release.yml` (manual dispatch: track, status, optional notes, `dry_run`) pins main HEAD and builds a signed
`:app:bundleRelease` (`RELEASE_*` secrets → env vars read in `app/build.gradle.kts`) in the `release` job, which
waits for the owner to approve the `release` environment. A separate `tag` job pushes the tag, then the bump job
runs. The run fails early if the tag already exists on another commit; if it is already on the release commit
(`already_released`), a re-run skips build and upload. `dry_run` builds and signs only. Fallback notes are
`• Bug fixes and performance improvements`, and notes naming GitHub fail (owner) or are replaced (Claude). Use
status `draft` while the listing has never been published. Recovery steps: the `release` skill.
`gradle.properties` turns on Gradle's build cache, configuration cache and parallel builds.

## Required checks

`main` has a ruleset ("main: CI must pass") that requires `build`, `unit-tests`, `android-test` and `lint` to pass before a PR
can merge. The judge checks the same four itself, because `MERGE_TOKEN` bypasses the ruleset. Admins and deploy keys can bypass it. The release version bump pushes to `main` with the
write deploy key `release-version-bump` (private key in `RELEASE_BUMP_DEPLOY_KEY`); `GITHUB_TOKEN`
can't bypass rulesets on a personal repo.

**PRs run only the checks they need.** A `changes` job lists the PR's files, and each file turns on
the checks it can break:

| Changed files | build | unit-tests | android-test | lint |
|---|---|---|---|---|
| Markdown, `design/`, `.excalidraw`, `.gitignore`/`LICENSE`, `.github/` (except `workflows/ci.yml` and `actions/`) | | | | |
| `app/src/test/` | | ✓ | | |
| `app/src/androidTest/` | | | ✓ | |
| Anything else: all of `app/src/main/`, GraphQL, `:core:misc`, Gradle and build config, `ci.yml`, `.github/actions/`, unknown paths | ✓ | ✓ | ✓ | ✓ |

The instrumented tests import `ui/`, `data/`, `domain/`, `network/`, `analytics/` and `core/`, so any
main source change runs the emulator; lint skips test sources and a test-only change doesn't change
the APK. All four jobs still run and report
success (they are required checks), but skip their Gradle steps when not needed, and the review is
told which checks were skipped. The review still runs: the judge never merges without one. Pushes to
`main` and release runs always run everything. Any doubt (API error, empty list, `changes` failed)
means all four. Classification: `.github/scripts/ci-changes.sh`, tested by
`tests/test-ci-changes.sh` in `lint.yml`. The job runs main's copy (via `agent-prep`), never the PR's,
so a PR can't skip its own checks: a rule change applies once merged.

## PR review

The `review` job follows the `pr-review` skill (`.claude/skills/pr-review/SKILL.md`, main's copy via
`agent-prep`); its prompt in `ci.yml` only names the inputs. It posts one **Claude review** comment per PR and edits it on every push:
summary, risk level (Low/Medium/High) with reasons, CI result, and findings grouped by Kotlin,
Android/Compose/Glance, architecture and tests. Every blocker or should-fix finding is also posted
as a review thread (on the line, or on the file when no changed line fits). On the next push the
review re-checks the open threads: the ones that are fixed, or whose reply holds up, get a
"Resolved: …" reply; the rest stay open and aren't posted again. A thread counts as closed when it's
resolved on GitHub or its latest trusted reply starts with "Resolved:" (`GITHUB_TOKEN` can't resolve
threads in the UI, so the reply is the record). To reopen one, reply on it with why it isn't fixed. Only threads and
replies by the owner, `claude[bot]` and `github-actions[bot]` count. The review also uploads its
result as the `review-<attempt>` artifact for the agent judge, and writes the artifact's sha256 into a
hidden `review-digest` line of its summary comment. The judge uses the artifact only when the hash
matches and the `review` job succeeded: the build and test jobs run PR code and could upload an
artifact with the same name, but only the review job can write comments.

The review job passes its own `GITHUB_TOKEN` to claude-code-action (`github_token`), so no Claude App
token, which could push, exists in the job that reads the most untrusted text.

What it checks and how it rates risk is in [`review-guidelines.md`](review-guidelines.md). Edit that file
to change the review; the workflow doesn't need to change. It's skipped for draft PRs, fork PRs and bot
PRs, except Claude's PRs (`claude[bot]`) and Dependabot's, which get checks and a review like any other PR.

## Fork PRs

Forks don't get secrets. `build`, `unit-tests`, `android-test` and `lint` still run, using `ci/placeholder-google-services.json`
which is enough to compile and run unit and instrumented tests. The review and the test report
check are skipped. `release.yml` sets `require-config`, so a release fails rather than use placeholders.

## Dependabot

[`dependabot.yml`](dependabot.yml) opens update PRs every Monday: one grouped PR for all Gradle minor and
patch updates (version catalog and Gradle wrapper), one PR per major update, and one grouped PR for
GitHub Actions (workflows and the composite action). Runs started by Dependabot get the **Dependabot
secrets** (a separate store), not the Actions secrets: `GOOGLE_SERVICES` and
`CLAUDE_CODE_OAUTH_TOKEN` must be added there too, or the build uses the placeholder config and the
review can't run. The test report check is skipped for them.

In the agent loop: major updates go straight to the owner; `github-actions` updates change workflows,
so they're High risk and go to the owner too; minor/patch Gradle groups are merged when clean. There
are no fix rounds on Dependabot PRs (a round would run the new dependency's code next to a push
token): a red one goes to the owner, who can submit "Request changes" to start the fix agent anyway.

Many libraries are built with recent Kotlin metadata, so an update can fail to compile until Kotlin is
bumped. A red CI on a Dependabot PR usually means that, not a broken library.

## Secrets

| Secret | Used by | Content |
|---|---|---|
| `GOOGLE_SERVICES` | all Gradle jobs | `app/google-services.json` |
| `CLAUDE_CODE_OAUTH_TOKEN` | review, `claude.yml`, agent loop, release notes, review eval | Claude Code OAuth token |
| `MERGE_TOKEN` | `agent-judge.yml` (merge, update branch); `agent-audit.yml`'s `collect` job reads its expiry date only (no model in that job) | Owner's fine-grained PAT: this repo only, Contents and Pull requests read/write. Events from it start workflows, so CI runs on main after an auto-merge. The judge opens an issue 14 days before it expires |
| `RELEASE_KEYSTORE_BASE64`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD` | `release.yml` | Upload keystore and its credentials. Repo secrets; the `release` environment only adds the owner's approval |
| `PLAY_SERVICE_ACCOUNT_JSON` | `release.yml` | Google Play service account key; a repo secret like the keystore |
| `RELEASE_BUMP_DEPLOY_KEY` | `release.yml` (prepare, bump-version) | Private key of the write deploy key `release-version-bump` |

## Agent loop

Takes work from "issue opened" to "merged on main" without the owner, only for work the owner
started or approved. Two labels mean "the owner's turn", and they are different:

- `ready-to-merge`: the PR is clean but High risk (agent config, release lines, quality gates, or the
  review's call). It's the intended human gate, not a failure. On a bot's PR, **Approve** it and the
  judge merges that head; your own PR you merge yourself.
- `needs-human`: the loop is stuck (round cap, a fix agent that can't go on, a failed merge, a
  declined issue). Only the PR gets it, never its "Fixes #n" issue.

```
issue (owner's, or labeled auto-fix) ─▶ agent-issue ─▶ PR (claude/issue-<n>, label agent)
PR (owner's, claude[bot]'s, Dependabot's) ─▶ CI: build, unit-tests, android-test, lint, review ─▶ agent-judge
agent-judge ─▶ merge │ update branch (re-runs CI) │ agent-pr-fix (push re-runs CI) │ ready-to-merge │ needs-human
```

**Mode.** Repo variable `AGENT_LOOP_MODE` (Settings → Secrets and variables → Actions → Variables):

| Mode | Issue agent | Judge | Fix agent |
|---|---|---|---|
| `off` or unset | off | off | off |
| `comment` | on | posts its decision only | off |
| `fix` | on | starts fix rounds and hand-offs; "would merge" instead of merging | on |
| `merge` | on | full: merges | on |

Optional repo variable `AGENT_DAILY_CLAUDE_RUNS` (default 40): the daily Claude budget (below).

**Judge rules** (`.github/scripts/agent-judge.sh`, in order). It keeps one "Agent judge" comment per PR
with its decision and the facts behind it.

1. Skip: closed, draft, fork, author not the owner/`claude[bot]`/`dependabot[bot]`, labeled `hold` or
   `needs-human`, CI not finished, or the owner's "Request changes" is on the current head. (The
   owner's Approve on the current head is noted for step 8.) CI status
   comes from the jobs of the head's CI run (`ci_jobs` in `lib.sh`), not from check runs by name, which
   any token with `checks: write` could create.
2. No valid review result for the current head → wait. Nothing is merged or fixed without one. Valid
   means: the `review` job succeeded, the artifact is for this head and PR, and its sha256 matches the
   `review-digest` in the review's summary comment.
   If the review job failed on Claude's usage limit (its log has the transcript action's
   `claude-usage-limit` line), the judge waits ("waiting: Claude usage limit") and re-runs only the
   review job once the limit has reset, for up to 3 re-runs (CI run attempt 4); no hand-off, even for
   a workflow PR. See "Claude usage limit" below.
   A PR that changes `.github/workflows/` gets a review too: the review job passes `github_token`, and
   claude-code-action's "workflow must match main" refusal only applies when it mints a Claude App
   token. If such a PR still has no review result, it's handed off instead of waiting. (Its risk is
   High by path anyway.)
3. Risk = the review's risk, raised to High without a model by:
   - paths: `.github/**`, `CLAUDE.md`, `.claude/**` (skills, settings), `.mcp.json`, version/signing
     lines in `app/build.gradle.kts`, a Dependabot major update;
   - quality gates: fewer `@Test` methods than before, a deleted test file, a new `@Ignore`/`@Disabled`.

   Build, dependency, manifest, R8, GraphQL and golden-screenshot changes and large diffs have no
   floor: the review's risk decides.
4. Open findings = unresolved blocking threads (bot findings, and owner threads from "Request changes")
   plus findings the review couldn't post as a thread.
5. Dependabot major and not clean → hand off (a clean one goes to step 8). Not clean and changes `.github/workflows/` → hand off, and start
   the fix agent in **suggest mode**: the Claude App token can't push workflow files, so the agent
   edits without committing and `.github/scripts/post-suggestions.py` posts its edits as one-click
   suggested changes on the PR. Edits outside the PR's diff go in one comment to apply by hand.
   Commit them with "Commit suggestion" (or batch them into one commit).
6. CI failed on the first attempt with an infrastructure-looking log (`looks_flaky` in `lib.sh`), or
   only android-test failed and on a UI test timeout or a dead instrumentation run (`looks_ui_flaky`)
   → re-run the failed jobs once.
7. Clean (CI green, no open findings, mergeable) and not High: behind main → update the branch with
   `MERGE_TOKEN` (CI runs again); else merge (merge commit, `--match-head-commit`, deletes `claude/*`
   branches), unless 20 PRs were auto-merged in the last 24 h (`MERGE_CAP`) → "waiting: merge cap";
   the scheduled sweep (`agent-judge-sweep.sh`, every 2 h) decides again later.
8. Clean but High → merge if the owner approved the current head (no branch update and no merge cap:
   a human decided; not for workflow changes, which `MERGE_TOKEN` can't merge). Otherwise
   `ready-to-merge`: the owner is assigned on a bot's PR, and the label goes away on the next decision
   that isn't "ready to merge".
9. Not clean → next fix round (`fix-round-N` label, cap 3), or hand off at the cap. Dependabot PRs get
   no rounds: hand off.

A hand-off adds `needs-human` to the PR only, assigns the owner and says why. It also removes `in-progress` from the PR's issue. Any merge, by the loop or by hand, clears the loop's labels (`agent-events.yml`, job `merged`). Known gap: restarting a handed-off PR doesn't add `in-progress` back.

The fix agent hands off only when it pushed nothing. After a push, a `needs_human` from the agent is
posted as a note and the judge decides on the new head (`pr-fix-finish.sh`). When the agent committed
on the runner but nothing reached the branch, the hand-off says so.

**Main is not fixed automatically.** Every PR needs `build`, `unit-tests`, `android-test` and `lint`
green before it merges, so main should stay green. If CI on main fails anyway, nothing reacts by
itself: the weekly audit reports it, and the owner fixes or reverts.

**Daily Claude budget.** The loop counts its own runs of the last 24 h: the unexpired transcript artifacts
named `claude-transcript-issue-<n>`, `claude-transcript-fix-<n>` and `claude-transcript-claude-<n>`
(`claude_runs_24h` in `lib.sh`, paginated). CI review, review eval, weekly-review and audit transcripts
are not counted. At `AGENT_DAILY_CLAUDE_RUNS` (repo
variable, default 40) the automated starts stop: judge fix rounds and suggest runs hand the PR off,
drip dispatches nothing (the bundles stay queued). The
owner's own requests (opening an issue, `auto-fix`, "Request changes", manual dispatch, `@claude`) always run.

**Claude usage limit.** The Claude jobs run on the owner's subscription (`CLAUDE_CODE_OAUTH_TOKEN`).
When its usage limit is used up, a Claude step fails within a second, with no model call and only
"--json-schema was provided but Claude did not return structured_output" in the log. The transcript
action (`.github/actions/claude-transcript`, after every Claude step) spots it with
`.github/scripts/claude-limit.py`: it writes an error annotation and a job summary ("Claude usage limit:
… retry after <time>"), a `claude-usage-limit {"message", "reset"}` line in the log, and the output
`usage-limit`. The loop then waits instead of handing off:

- review: the summary comment says so, and the judge re-runs the review job after the reset (rule 2);
- issue agent and fix agent: `finish` parks the issue or PR (`park_on_limit` in `lib.sh`): one marker
  comment `<!-- claude-usage-limit {reset, job, reason, head, tries} -->` and the label `claude-limit`.
  No `needs-human`, no fix round or bundle retry used up, `in-progress` removed. The judge's sweep
  (every 2 h) then dispatches `agent-issue.yml` or `agent-pr-fix.yml` again (same reason, and the head
  the fix agent started from, so a PR that moved on isn't fixed blind) and removes the label;
- the third limit in a row on one item (within 24 h) is handed off like any other failure.

Remove `claude-limit` to stop a retry. `reset` is the time in the CLI's message ("resets 5:50pm (UTC)",
"resets Dec 24, 5pm (Europe/Warsaw)") plus 5 minutes, or 5 hours later when it has none. `@claude`
(`claude.yml`), the weekly review, the audit, release notes and the review eval get the annotation and
summary but no automatic retry: run them again after the reset.

**Weekly-review bundles and the drip.** `agent-issue.yml` also runs on dispatch
(`gh workflow run agent-issue.yml -f issue=<n>`). The gate accepts a dispatched issue only if it is a
`weekly-review` issue filed by `github-actions[bot]`, the owner's, or labeled `auto-fix`; otherwise
it stops. The weekly review files bundles labeled `weekly-review` and `queued` instead of
starting the agent on all of them. `agent-issue-drip.yml` (daily best-effort backstop; re-adding `queued` starts it at once; also when an agent PR closes, or
manual) dispatches the oldest queued bundles into the free slots: 3 minus open `agent` PRs minus
active (queued or in progress) `agent-issue.yml` runs. It removes `queued` first, then waits (up to
60 s, then a warning) until its dispatched runs show in the run list, so the next drip counts them.
If the agent loop is full when a dispatched bundle's run starts, the gate puts `queued` back (no
comment); the cap backstop only applies once the PRs exist, which is why the drip counts runs. Other
dispatch stops (issue closed, `needs-human`, `needs-info`, a PR already open, not eligible) don't re-add
`queued`. A bundle whose agent run fails (not a decline or a question) goes back in the queue once,
marked in its comment; a second failure hands it off. Dispatch needs `AGENT_LOOP_MODE` `comment`/`fix`/`merge`; rejection runs in every mode. If
the loop was turned off while a bundle was dispatched, re-add `queued` after turning it back on.
When a bundle's agent PR is closed without merging, the drip closes the issue as not planned; a PR
closed by `GITHUB_TOKEN` fires no event, so that case isn't auto-rejected. Re-queue a bundle: reopen
a rejected one first, then add `queued`.

**Labels** (create them once with `.github/scripts/create-labels.sh`):

| Label | Meaning |
|---|---|
| `auto-fix` | Owner approves an issue for the agent (needed for issues not opened by the owner) |
| `agent` | PR opened by the issue agent (at most 3 open; further issues get a "queued" comment) |
| `weekly-review` | Issue filed by the weekly project review (a bundle for the agent) |
| `weekly-review-summary` | The weekly review's summary issue |
| `queued` | Weekly-review bundle waiting for a free agent slot; the drip removes it on dispatch |
| `fix-round-1` … `fix-round-3` | Fix rounds done on the PR |
| `needs-human` | The loop is stuck; the owner must act. PRs and declined issues only, never a PR's linked issue |
| `ready-to-merge` | Clean but High risk: the owner approves (bot PRs: the judge then merges) or merges |
| `needs-info` | The issue agent asked a question; the owner's next comment starts it again |
| `in-progress` | Issue the agent loop is working on: added when the issue agent starts, removed on merge, hand-off or an agent PR closed unmerged. List them with `is:open label:in-progress` |
| `hold` | Owner's stop switch for one PR |
| `claude-limit` | Claude's usage limit stopped the issue or fix agent here; the judge's sweep starts it again after the reset (remove it to stop that) |

**Owner controls**

- Stop everything: set `AGENT_LOOP_MODE` to `off`. Stop one PR: add `hold`.
- Ask for changes on a Claude or Dependabot PR: submit "Request changes". `agent-events.yml` (job `fix`)
  starts the fix agent at once (no round, ignores the cap, clears `needs-human`). On your own PRs, comment `@claude …` instead.
- Re-run the judge on a PR: remove `needs-human` or `hold` (`agent-events.yml`, job `judge`, runs the
  judge for you; a High-risk PR is handed off again, so merge it yourself), or
  `gh workflow run agent-judge.yml -f pr=<n>` (add `-f force=true` to decide again on the same
  review result; remove `fix-round-*` labels to give more rounds).
- Ask for suggestions on a workflow PR again (for example after your own push):
  `gh workflow run agent-pr-fix.yml -f pr=<n> -f reason=suggest`.
- Merge a `ready-to-merge` bot PR: **Approve** it (`agent-events.yml`, job `approve`, runs the judge,
  which merges a clean PR approved on its current head). An Approve whose text mentions `@claude` goes
  only to `claude.yml`, so the PR merges on a later Approve or the 2-hourly sweep.
- Answer a `needs-info` issue: comment on it; the issue agent starts again with your comment.
- Retry a declined issue: remove `needs-human` and `auto-fix`, then add `auto-fix` again.

**Weekly audit** (`agent-audit.yml`), in three jobs: `collect` (read-only, no model), `analyze` (Claude with
`contents: read` only: no write token, no `GH_TOKEN`, no `MERGE_TOKEN`, no `id-token`) and `publish`
(`issues: write`, no model). `.github/scripts/agent-audit-collect.sh` pages every list to the end and gathers the week:
runs of the agent workflows and CI (with Claude cost), in-scope PRs with the judge's
decision and the review's risk, the diff and threads of every PR the loop merged by itself, open
hand-offs, stuck PRs, CI on main, reverts and `MERGE_TOKEN` expiry. The metrics come from this
script, not from the model. Claude then re-reviews each loop-merged PR and looks for anomalies
(failed or long runs, round caps, avoidable hand-offs, CI failures on main, cost outliers, loop bugs).
`.github/scripts/agent-audit-publish.sh` posts:

- one summary issue, "Agent loop audit: <from> – <to>" (metrics table and analysis); the previous
  summary is closed. The table starts with the **outcome** rows, the ones that say whether the loop is
  worth it: bot PRs merged (one population: by the loop alone, owner-approved High-risk PRs, merged by
  the owner; the parts add up to the total), and Claude cost per loop merge. Merged PRs the analysis
  didn't list in `reviewed_prs` are flagged in the summary;
- one `[audit] …` issue per finding (high/medium/low), assigned to the owner. A finding that matches
  an open audit issue (same id) gets a "seen again" comment instead of a duplicate; one the owner
  closed as not planned (same id or title) isn't filed again.

The issues are created with `GITHUB_TOKEN`, so they never start the issue agent; add `auto-fix` to
one to hand it to the loop. A week with no loop activity posts nothing. The collected data is kept as
the `agent-audit-data` artifact for 30 days. Run it now: `gh workflow run agent-audit.yml`
(add `-f days=14` for a longer window).

**Weekly review** (`weekly-review.yml`, Saturdays 04:23 UTC). Runs only while `AGENT_LOOP_MODE` is
`comment`/`fix`/`merge`. `prepare` (`weekly-review-collect.sh`, no model) collects the known
weekly-review issues and writes `suggestions.json`: the `consider` lines (non-blocking suggestions) from the automatic "Claude
review" comments of PRs merged strictly after the last weekly review's commit (the last 7 days when
there is no earlier review or its commit is unknown to git) and up to this run's HEAD, so consecutive
windows don't overlap; at most 40 items (`{pr, merged_at, path, line, text}`; `[]` when none).
Six read-only Claude runs then review the app (`app/`, `core/`, `build-logic/`, Gradle files) from one
angle each: `correctness`, `performance`, `architecture`, `android`, `tests`, `suggestions`. The
`suggestions` angle doesn't review the whole project: it checks each item of `suggestions.json`
against the current code, drops what is fixed, gone or not worth a PR, and reports the rest as
findings that cite the source PR. With no items it skips its Claude run and counts as an angle with
zero findings. A triage run merges duplicates, verifies the findings, drops style nits and low
confidence, and returns every remaining finding as a bundle (one agent PR each) or a held-back item
(work the agent can't do: workflows, brand rule, product decisions, console settings, secrets, device
checks). There is no cap on issues: the drip limits how many bundles the agent works on at once. A
failed angle doesn't stop the run.
`weekly-review-publish.sh` then files:

- one `[review] …` issue per bundle, labeled `weekly-review` + `queued`; the drip starts the agent on it
  (the workflow runs it once right away, unless publishing failed: then the daily drip does);
- one `[review] …` issue per held-back item, labeled `weekly-review` + `needs-human`, assigned to the owner.
  To hand one to the loop after deciding, remove `needs-human` and add `queued`;
- a summary issue "Weekly review: <date>" (label `weekly-review-summary`, assigned to the owner) with
  links, dropped items and missing angles; it closes the previous one. Its hidden commit marker tells
  the next review what changed since (context only: every review covers the whole project). A week that
  files nothing posts nothing. An invalid or failed triage posts a summary saying there was no result
  (listing the missing angles), without the commit marker.

Dedupe: issue bodies carry hidden bundle and finding ids. The triage reuses the ids of known issues,
and the publisher drops anything whose id or finding ids match an open issue or one rejected (closed as
not planned, or a held-back item closed while still labeled `needs-human`) in the last 90 days, and duplicates within one
triage. Re-running publish is safe (it re-checks existing issues). Owner controls:

- Reject a bundle or held-back item: close it as not planned (closing its agent PR unmerged does the same).
- Pause: add `hold` to a queued issue, or set the loop mode to `off` (the review then doesn't run).
- Re-queue: reopen it if closed, then add `queued`.
- Run now: `gh workflow run weekly-review.yml -f dry_run=true` prints what it would file (no issues, no
  drip); then `gh workflow run weekly-review.yml`.

Artifacts (30 days): `weekly-review-input` (collected state, incl. `suggestions.json`),
`weekly-review-angle-<angle>` (also `weekly-review-angle-suggestions`), `weekly-review-triage`;
transcripts `claude-transcript-weekly-review-<angle>-<attempt>` (also
`claude-transcript-weekly-review-suggestions-<attempt>`) and
`claude-transcript-weekly-review-triage-<attempt>`.

**Safety.** The repo is public, so only text by the owner, `claude[bot]` and `github-actions[bot]`
reaches an agent or the review; Dependabot release notes are marked untrusted. The judge runs from
main (`workflow_run`), never runs PR code, and is the only place `MERGE_TOKEN` is used to act (the audit's `collect` job only reads its expiry). The owner's PAT
bypasses the ruleset, so the judge checks `build`, `unit-tests`, `android-test` and `lint` itself.

## Review eval

`review-eval.yml` checks the review against known answers. Each case in `.github/evals/review/` is a
patch on the pinned commit in `cases.json` with a seeded problem (a DataStore key change without a
migration, a renamed unique work, the brand rule, `runCatching` in the data layer, a hard-coded
dispatcher, a weakened test) or, for the control case, none. Each case runs the review skill
(`.claude/skills/pr-review/`, the one `ci.yml`'s review follows) with `CLAUDE.md` and the guidelines from
the branch it runs on, and `review-eval-score.sh` checks the risk and that a blocker or
should-fix finding lands on the right file (and none on the control). Results are in the run summary
and the `review-eval-<case>` artifacts.

It runs every Sunday (7 Claude runs). Run it by hand after changing `CLAUDE.md`,
`review-guidelines.md`, the cases or the review skill, or when the default model changes:
`gh workflow run review-eval.yml`. To score such a change before merging, run it on the PR's branch
(`--ref <branch>`): the job is read-only, so the branch's files are safe to use there. It has no push
trigger because claude-code-action refuses push events. Add a case for every review miss the audit
finds: `git diff > .github/evals/review/<id>.patch` on the base commit, then an entry in `cases.json`.

## Debugging

`gh run list` and `gh run view <run-id> --log-failed`. Logs need auth.

The logs of a Claude step show only its final stats. To see what the agent actually did (files read,
commands run, their output), download the `claude-transcript-<job>-<attempt>` artifact of the run
(`gh run download <run-id> -n claude-transcript-review-1`). It's uploaded by every Claude run (the
review, the issue agent, the fix agent, `@claude`, the weekly review, the audit and the
review eval; the daily budget counts them) (action `.github/actions/claude-transcript`), kept for 7 days, and
run through main's `.github/scripts/redact.sh` first, because
anyone signed in to GitHub can download the artifacts of a public repo.

**Scripts.** The logic of the review's last steps, the fix agent's last step and the judge lives in
`.github/scripts/` (`review-record.sh`, `review-summary.sh`, `pr-fix-finish.sh`, `agent-judge.sh`),
not inline in the workflows, so it is shellchecked and can run locally. Shared lookups (latest CI run
for a commit, latest `review-N` artifact, marker comment, `looks_flaky`) and `act` are in `lib.sh`. With
`PRINT_ONLY=true` (`JUDGE_PRINT_ONLY=true` for the judge) a script reads from GitHub but prints the
commands that would change something instead of running them, e.g.

```bash
REPO=deniotokiari/github-contribution-calendar OWNER=deniotokiari MODE=merge JUDGE_PRINT_ONLY=true \
  .github/scripts/agent-judge.sh <pr>
```

**Judge tests.** `.github/scripts/tests/test-agent-judge.sh` runs the judge against fixtures, with
`tests/gh` (a fake `gh` that answers from JSON files) first on `PATH` and `JUDGE_PRINT_ONLY=true`,
and checks each case's decision (clean merge, update branch, path risk floor, supply chain, quality
gates, review digest, flaky re-run, fix rounds and cap, Dependabot, suggest mode, missing review, merge
cap, …). `lint.yml` runs it;
run it locally before changing the judge, and add a case for every new rule.

**Fix-agent hand-off tests.** `.github/scripts/tests/test-pr-fix-finish.sh` runs `pr-fix-finish.sh`
with the same fake `gh` and `PRINT_ONLY=true`, and checks the hand-off's label calls (`needs-human`,
`in-progress` removal, linked and branch issues, suggest mode and a pushed fix leave labels alone).
`lint.yml` doesn't run it yet (agents can't edit workflows): run it locally.
