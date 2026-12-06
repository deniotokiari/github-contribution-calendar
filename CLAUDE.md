# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project

Android app (Kotlin, Jetpack Compose) that shows GitHub contribution calendars as home-screen widgets (Glance). Modules: `:app` and `:core:misc` (just the `Logger` interface).

Published on Google Play as **Commit Grid Widget**, applicationId `pl.deniotokiari.commitgrid` (`APPLICATION_ID` in build-logic `Libs.kt`). The namespace and Kotlin packages stay `pl.deniotokiari.githubcontributioncalendar` (`BASE_PACKAGE_NAME`). The old listing under that id was removed after a GitHub trademark claim.

**Brand rule:** nothing users see may use GitHub's name, logo, Octocat, github.com screenshots or Primer UI styling. That covers the app name, icon, strings, store title, descriptions, graphics and screenshots. The only exception is the disclaimer line in the long store description. Widget blocks keep the contribution colors the API returns; that's user data, not branding.

## Build setup

The build requires two untracked files:
- `local.properties` — only needs `sdk.dir` unless `ANDROID_HOME` is set, or Gradle fails with "SDK location not found". The GitHub token and URL are not build inputs: the app reads Remote Config keys `github_token` and `github_url` at runtime (set both in the Firebase console before a release).
- `app/google-services.json` — Firebase config (Analytics, Crashlytics, Remote Config). Gitignored via `app/.gitignore`. The google-services plugin needs it to configure the build.

CI (`.github/workflows/ci.yml`, workflow "CI") runs on PRs and on push to `main`: jobs `build` (`assembleDebug`) and `unit-tests` (`testDebugUnitTest`), which are required checks on `main`, plus a non-required `lint` (`lintDebug`, skipped when `release.yml` calls CI) (on PRs that only touch docs, `design/` or `.github/` other than `ci.yml` and the composite actions, both report success without running Gradle) (ruleset "main: CI must pass"; admins and deploy keys can bypass, GitHub Actions can't on a personal repo). `release.yml`'s post-release version bump pushes to main with the write deploy key in the `RELEASE_BUMP_DEPLOY_KEY` secret. Every Gradle workflow sets up its environment with the composite action `.github/actions/setup-android-env`: it writes `app/google-services.json` from the `GOOGLE_SERVICES` secret (falling back to `ci/placeholder-google-services.json` when it's empty, as on fork PRs), writes no `local.properties` (CI uses `ANDROID_HOME`), and sets up JDK 17, the SDK and `gradle/actions/setup-gradle`. `gradle.properties` turns on Gradle's build cache, configuration cache and parallel builds. CI saves the build cache in the Actions cache, and only main writes it (PRs, forks included, restore it read-only). That's safe because no build input is secret: the token lives in Remote Config. Keep it that way: never put a secret into `BuildConfig` or resources. The release job doesn't write the cache (`cache-read-only`), so its R8 `mapping.txt` stays out of it. CI doesn't save the configuration cache: setup-gradle would need a `cache-encryption-key` secret, and in the release job the cache would hold the signing passwords. Keep `android-actions/setup-android` at v4 or later: v3 tries to install the `tools` SDK package by default, Google no longer serves it, and the step fails. Overview and secrets: `.github/README.md`.

- `ci.yml`'s `review` job (same-repo, non-draft PRs, including `claude[bot]` and Dependabot PRs: inside `claude-code-action` git/gh use the Claude App token, so Claude's PRs trigger CI) runs Claude after build/tests and keeps one summary comment per PR up to date (summary, risk, CI result, findings). The workflow posts blocking findings as review threads, resolves earlier threads the review judged fixed, and uploads `review.json` for the agent judge. Review criteria and the risk rubric live in `.github/review-guidelines.md`; edit that, not the workflow.
- **Agent loop** (`agent-issue.yml` → PR → CI/review → `agent-judge.yml` → merge, or `agent-pr-fix.yml` and back, or `needs-human`), switched by the repo variable `AGENT_LOOP_MODE` (`off`/`comment`/`fix`/`merge`). The judge's rules are plain shell in `.github/scripts/agent-judge.sh` and run from main via `workflow_run`. It merges with the owner's PAT `MERGE_TOKEN`, which bypasses the ruleset, so it checks CI itself. Only text by the owner, `claude[bot]` and `github-actions[bot]` reaches the agents (public repo). Jobs with a write token get helper scripts and output schemas through the remote `agent-prep@main` action, and run the transcript action and (when they check out PR code) `setup-android-env` from main, never from the PR, and set `GH_TOKEN` only on the steps that call `gh`, never on the Claude step, and check out with `persist-credentials: false` (otherwise Claude pushes with the job's `GITHUB_TOKEN`): the Claude App token can push `.github/scripts/` and `.github/actions/`, just not `.github/workflows/` (details in `.github/README.md`). Rules, labels and owner controls: `.github/README.md`. `agent-issue.yml` also runs on `workflow_dispatch` for weekly-review bundle issues (label `queued`): `agent-issue-drip.yml` dispatches them as agent slots free up and rejects a bundle whose agent PR was closed unmerged. `agent-audit.yml` audits the loop every Monday and posts `agent-audit` issues for the owner.
- `release.yml` (manual dispatch: track, status, optional notes) pins main HEAD and calls `ci.yml` via `workflow_call`, unless `build` and `unit-tests` already passed on that commit. It builds a signed `:app:bundleRelease` (`RELEASE_*` secrets → env vars read in `app/build.gradle.kts`; the setup action runs with `require-config: "true"`, so a missing `GOOGLE_SERVICES` fails instead of using the placeholder), uploads it to Play, and only then tags `versionName`. **Bump `versionCode`/`versionName` in `app/build.gradle.kts` on main first**: the run fails early if the tag already exists on another commit. Use status `draft` while the listing has never been published.
- `lint.yml` ("Lint automation") runs `actionlint`, shellcheck on `.github/scripts/` (tests included), the judge's decision tests (`.github/scripts/tests/test-agent-judge.sh`, a fake `gh` serving fixtures) and the weekly-review tests (`.github/scripts/tests/test-weekly-review.sh`) and a Python syntax check when `.github/` changes. It isn't a required check. Run `actionlint`, `shellcheck .github/scripts/*.sh .github/scripts/tests/*.sh .github/scripts/tests/gh` and the judge and weekly-review tests locally before pushing changes under `.github/`; add a test case for every judge rule you change.
- `claude.yml` (@claude mentions) and `claude-fix-ci.yml` (runs after a CI run on `main` and fixes failures and warnings) use `CLAUDE_CODE_OAUTH_TOKEN`.

Debug CI with `gh run list` and `gh run view <run-id> --log-failed`. The logs need auth, so the anonymous API can't read them.

## Commands

```bash
./gradlew assembleDebug                 # build debug APK
./gradlew testDebugUnitTest             # run unit tests (JUnit4 + MockK + Turbine + coroutines-test)
./gradlew :app:testDebugUnitTest --tests "pl.deniotokiari.githubcontributioncalendar.core.ResultTest"   # single class
./gradlew :app:testDebugUnitTest --tests "*ResultTest.someMethod"                                       # single test
```

There's no lint/format task configured beyond the Android defaults.

## Build logic

- Dependencies and SDK versions live in `gradle/libs.versions.toml`.
- `build-logic/` is an included build with convention plugins. `AndroidApplicationConventionPlugin` applies Android, Compose, serialization, Apollo, google-services and Crashlytics, and sets namespace to `BASE_PACKAGE_NAME` and applicationId to `APPLICATION_ID`. `AndroidLibraryConventionPlugin` derives a library's namespace from its Gradle path (`:core:misc` → `…githubcontributioncalendar.core.misc`). The Kotlin package `pl.deniotokiari.capital.gain.calculator.buildlogic` was copied from another project; it isn't a mistake in this one.
- AGP 9 compiles Kotlin itself (built-in Kotlin): don't apply `org.jetbrains.kotlin.android`. Configure Kotlin through the `KotlinAndroidProjectExtension` (`kotlin { compilerOptions { … } }`). KGP stays on the classpath for the compose and serialization plugins. Use only the public `com.android.build.api.dsl` types: AGP 9 removed the old `com.android.build.gradle.*` extensions and internal helpers such as `gradleLocalProperties`.
- Apollo Kotlin 5 (plugin/packages `com.apollographql.apollo`, not v3's `apollo3`) generates GraphQL client code into `pl.deniotokiari.githubcontributioncalendar.service.github` from `app/src/main/graphql/` (`schema.graphqls` + `QueryUserContribution.graphql`).

## Architecture

Layered clean architecture under `app/src/main/java/pl/deniotokiari/githubcontributioncalendar/`, wired with **Koin**. Each layer has its own module (`appModule`, `dataModule`, `domainModule`, `workModule`, `uiModule`), all started in `GitHubContributionCalendarApplication`.

- **Error handling**: no exceptions cross layer boundaries. Everything returns `core/Result<V, E>` (`Success`/`Failed`), chained with `flatMap`/`mapSuccess`/`mapFailure`/`fold`. Data sources wrap calls in `catchingData { … }` (`core/CatchingData.kt`): it returns `Result<T, DataError>` and rethrows `CancellationException`, which `runCatching` would swallow; don't use `runCatching` in the data layer. Stores parse persisted entries one at a time and log the bad ones, so one malformed entry doesn't hide the rest. Domain use cases map `DataError` → `DomainError` with `DataError.toDomain()`. Follow this pattern when adding code.
- **Use cases** implement `core/UseCase<Params, Result>` (suspend `invoke`) or `FlowUseCase`.
- **Data layer**:
  - `GitHubService` (Apollo) fetches contribution-day colors for a date range. `GitHubRemoteDataSource.getDateRangesFor` splits the Remote Config `years` into rolling 365-day ranges (the API's one-year limit), one query each, oldest first: the last range covers the 365 days ending at "now", and each earlier one ends right before the next starts. Timestamps are sent without an offset, which GitHub reads as UTC. The results are flattened into a single color list.
  - Two Preferences DataStores, injected via Koin qualifiers: `named("contribution")` caches contributions per user (`GitHubLocalDataSource`), and `named("widgetConfiguration")` stores per-widget config under the key `"<userName>:<widgetId>"` (`WidgetConfigurationDataStore`).
  - `WidgetDataSource` reads and writes **Glance widget state** (`AppWidget.USER_NAME_KEY`, `WIDGET_ID_KEY`, `CONFIG_KEY`, `COLORS_KEY`) and triggers widget re-renders. It looks up glance ids through `GlanceIdProvider`, not `GlanceAppWidgetManager` directly: the manager's static initializer needs `android.app.ActivityThread`, so it can't be mocked in JVM unit tests. Widget state is a second copy of config/contributions, separate from the DataStores, so use cases update both.
  - `AppConfigurationRemoteDataSource` reads Firebase Remote Config keys `years`, `repeat_interval` (hours), `support_email`, `github_token` (no default, must never be in the APK) and `github_url`.
- **Widget flow**: `AppWidgetReceiver` (Glance) → `AppWidgetConfigurationActivity`/`ViewModel` runs `SetUpWidgetUseCase` (fetch contributions → write Glance state + config store → update widget) and schedules `UpdateAppWidgetWorker`. The worker is a unique periodic WorkManager job that runs `UpdateAllWidgetsUseCase` on the Remote Config interval. WorkManager's default initializer is removed in the manifest, and workers are built by Koin's `workManagerFactory()` (`workerOf`).
- **UI**: single `MainActivity` with Compose Navigation (routes in `ui/navigation/`, screens in `ui/compose/`, Koin `viewModelOf` ViewModels). `LocalNavController` provides the nav controller. ViewModels launch background work on the injected `AppDispatchers.background`, never a hard-coded `Dispatchers.Default`. Work that must outlive a screen (widget setup after the configuration activity closes) runs in the injected `ApplicationScope`, not `GlobalScope`. Tests pass `MainDispatcherRule` (`testutil/`) dispatchers and `runTest(rule.dispatcher)`, so delays run on virtual time.
- Logging goes through `core.misc.Logger`: Logcat in debug, Crashlytics in release. Analytics and Crashlytics collection are disabled in debug builds.

## Design

- `design/v14/`, `design/v15/`: screenshots and feature graphics of the shipped app. `design/redesign-v15/DESIGN.md`: the GitHub Primer-based Light/Dark token spec for the redesign (Stitch project "Commit Grid Redesign v15").
- The `design/redesign-v15/` redesign is **paused**: it copies GitHub's Primer styling, which breaks the brand rule.
- `design/v16/`: the current store assets. `assets.py` generates the launcher icon (adaptive vector + mipmap PNGs; background white, or dark via `values-night`), the 512px store icon, the feature graphic and the framed screenshots. `store-listing.md` holds the store texts. `test_assets.py` checks the specs and the brand rule. Setup is in `design/v16/README.md`.
- GitHub's API returns contribution colors from the light palette only. A dark theme needs a light→dark level mapping in code, not the API colors as-is.
