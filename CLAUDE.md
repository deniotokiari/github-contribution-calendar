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

## CI and automation

CI (`ci.yml`) runs `build` (`assembleDebug`), `unit-tests` (`testDebugUnitTest`), `android-test` (`ciGroupDebugAndroidTest` on a managed emulator) and `lint` (`lintDebug`) on every PR and push to `main`; all four must pass. Nothing fixes a red `main` automatically. A Claude review then comments on the PR, and the agent loop may merge it without the owner. For a change, that means:

- Never edit `.github/workflows/` from an agent run (the token can't push there). Anything under `.github/` or `.claude/` (skills, settings), `.mcp.json` or this file is High risk and goes to the owner.
- Never put a secret into `BuildConfig` or resources. No build input is secret (the GitHub token comes from Remote Config at runtime), which is why CI can share its build cache.
- Don't weaken, skip or delete tests. UI behavior changes need an instrumented test (see UI tests below).
- Keep agent changes small: new dependencies, plugins or repositories, `gradle.properties`, version/signing lines and diffs over 400 changed lines outside tests make a PR High risk.
- Releasing: bump `versionCode`/`versionName` in `app/build.gradle.kts` on main first, then dispatch `release.yml` (steps: the `release` skill).
- PRs that change only `*.md`, `design/` or `.github/` (except `ci.yml` and `.github/actions/`) skip Gradle: the four checks pass without building. Run the relevant checks locally: `.venv/bin/pytest -q` in `design/v16/` for design changes (CI never runs it). `.github/` changes get `lint.yml` (actionlint, zizmor, shellcheck), which isn't required.

How it works (workflows, the agent loop and its judge, tokens and the threat model, secrets, labels, owner controls, debugging): `.github/README.md`. Debug CI with `gh run list` and `gh run view <run-id> --log-failed` (the logs need auth).

## Commands

```bash
./gradlew assembleDebug                 # build debug APK
./gradlew testDebugUnitTest             # run unit tests (JUnit4 + MockK + Turbine + coroutines-test)
./gradlew :app:testDebugUnitTest --tests "pl.deniotokiari.githubcontributioncalendar.core.ResultTest"   # single class
./gradlew :app:testDebugUnitTest --tests "*ResultTest.someMethod"                                       # single test
./gradlew pixel6Api34DebugAndroidTest   # UI tests on a Gradle-managed emulator (needs KVM/HW accel; first run downloads the image; -PuiTest.imageSource=aosp if no ATD image for your CPU)
./gradlew ciGroupDebugAndroidTest       # same suite via the `ci` device group (what CI will run)
```

`./gradlew ktlintCheck` checks formatting (rules in `.editorconfig`), `./gradlew ktlintFormat` fixes it. There is no ktlint step in CI yet (agents can't edit `.github/workflows/`). Android lint: `./gradlew lintDebug` (a required CI check: run it before pushing).

## Build logic

- Dependencies and SDK versions live in `gradle/libs.versions.toml`.
- `build-logic/` is an included build with convention plugins. `AndroidApplicationConventionPlugin` applies Android, Compose, serialization, Apollo, google-services and Crashlytics, and sets namespace to `BASE_PACKAGE_NAME` and applicationId to `APPLICATION_ID`. `AndroidLibraryConventionPlugin` derives a library's namespace from its Gradle path (`:core:misc` → `…githubcontributioncalendar.core.misc`). The Kotlin package `pl.deniotokiari.capital.gain.calculator.buildlogic` was copied from another project; it isn't a mistake in this one.
- AGP 9 compiles Kotlin itself (built-in Kotlin): don't apply `org.jetbrains.kotlin.android`. Configure Kotlin through the `KotlinAndroidProjectExtension` (`kotlin { compilerOptions { … } }`). KGP stays on the classpath for the compose and serialization plugins. Use only the public `com.android.build.api.dsl` types: AGP 9 removed the old `com.android.build.gradle.*` extensions and internal helpers such as `gradleLocalProperties`.
- Apollo Kotlin 5 (plugin/packages `com.apollographql.apollo`, not v3's `apollo3`) generates GraphQL client code into `pl.deniotokiari.githubcontributioncalendar.service.github` from `app/src/main/graphql/` (`schema.graphqls` + `QueryUserContribution.graphql`).

## Architecture

Layered clean architecture under `app/src/main/java/pl/deniotokiari/githubcontributioncalendar/`, wired with **Koin**. Each layer has its own module (`appModule`, `dataModule`, `domainModule`, `workModule`, `uiModule`), all started in `GitHubContributionCalendarApplication`.

- **Error handling**: no exceptions cross layer boundaries. Everything returns `core/Result<V, E>` (`Success`/`Failed`), chained with `flatMap`/`mapSuccess`/`mapFailure`/`fold`. Data sources wrap calls in `catchingData { … }` (`core/CatchingData.kt`): it returns `Result<T, DataError>` and rethrows `CancellationException`, which `runCatching` would swallow; don't use `runCatching` in the data layer. Stores parse persisted entries one at a time and log the bad ones, so one malformed entry doesn't hide the rest. Domain use cases map `DataError` → `DomainError` with `DataError.toDomain()`. Follow this pattern when adding code (examples and wiring: the `add-data-layer` skill).
- **Use cases** implement `core/UseCase<Params, Result>` (suspend `invoke`) or `FlowUseCase`.
- **Data layer**:
  - `GitHubService` (Apollo) fetches contribution-day colors for a date range. `GitHubRemoteDataSource.getDateRangesFor` splits the Remote Config `years` into rolling 365-day ranges (the API's one-year limit), one query each, oldest first: the last range covers the 365 days ending at "now", and each earlier one ends right before the next starts. Timestamps are sent without an offset, which GitHub reads as UTC. The results are flattened into a single color list.
  - Two Preferences DataStores, injected via Koin qualifiers: `named("contribution")` caches contributions per user (`GitHubLocalDataSource`), and `named("widgetConfiguration")` stores per-widget config under the key `"<userName>:<widgetId>"` (`WidgetConfigurationDataStore`).
  - `WidgetRepository` is the domain's only entry point for widgets: glance ids and user names, render triggers (`updateWidget`/`updateAllWidgets`) and per-widget config. The app DataStores are the single source of truth for config and contributions. `WidgetDataSource` keeps only the **Glance widget state identity** (`AppWidget.USER_NAME_KEY`, `WIDGET_ID_KEY`) and triggers re-renders. `AppWidget.provideGlance` reads config and contributions from the repositories, so use cases write the DataStores and then call `updateWidget`. Old installs still hold unused `config`/`colors` keys in their Glance state; nothing reads them. `WidgetDataSource` looks up glance ids through `GlanceIdProvider`, not `GlanceAppWidgetManager` directly: the manager's static initializer needs `android.app.ActivityThread`, so it can't be mocked in JVM unit tests. `fromLocalModel` returns null for a missing or malformed value; use named classes such as `StoredWidgetConfiguration`, not `Pair`/`Triple`.
  - `AppConfigurationRemoteDataSource` reads Firebase Remote Config keys `years`, `repeat_interval` (hours), `support_email`, `github_token` (no default, must never be in the APK) and `github_url`.
- **Widget flow**: `AppWidgetReceiver` (Glance) → `AppWidgetConfigurationActivity`/`ViewModel` runs `SetUpWidgetUseCase` (fetch contributions → write Glance state + config store → update widget) and schedules `UpdateAppWidgetWorker`. The worker is a unique periodic WorkManager job that runs `UpdateAllWidgetsUseCase` on the Remote Config interval. WorkManager's default initializer is removed in the manifest, and workers are built by Koin's `workManagerFactory()` (`workerOf`).
- **UI**: single `MainActivity` with Compose Navigation (routes in `ui/navigation/`, screens in `ui/compose/`, Koin `viewModelOf` ViewModels). `LocalNavController` provides the nav controller. ViewModels launch background work on the injected `AppDispatchers.background`, never a hard-coded `Dispatchers.Default`. Work that must outlive a screen (widget setup after the configuration activity closes) runs in the injected `ApplicationScope`, not `GlobalScope`. Tests pass `MainDispatcherRule` (`testutil/`) dispatchers and `runTest(rule.dispatcher)`, so delays run on virtual time.
- Logging goes through `core.misc.Logger`: Logcat in debug, Crashlytics in release. Analytics and Crashlytics collection are disabled in debug builds.

## UI tests

- A change to UI behavior in `app/src/main/java/**/ui/` (not `ui/viewmodel/`, `ui/theme/`) comes with a new or updated instrumented test in `app/src/androidTest/`; run `./gradlew pixel6Api34DebugAndroidTest` before pushing. The judge gives a `ui/` change without an androidTest change a fix round.
- Tests seed data with `ScenarioSeeder` (`testutil/`), never the network, find nodes by string resource, wait with `waitForText` and render widgets with `renderWidget`. Helpers, examples and run commands: the `ui-test` skill.

## Skills

`.claude/skills/` holds the how-to guides that load when a task needs them: `ui-test`, `add-data-layer`, `release`, `store-assets`, `stitch-redesign`. The agent loop's instructions are skills too, each read by its workflow from main's copy and never triggered on their own: `pr-review` (CI review and review eval; `/pr-review` reviews locally the way CI does) `issue-fix` (`agent-issue.yml`), `pr-fix` (`agent-pr-fix.yml`), `weekly-review` (`weekly-review.yml`: `angle.md` for each angle, `triage.md`), `agent-audit` (`agent-audit.yml`) and `release-notes` (`release.yml`'s notes job). This file keeps the facts and rules; a skill adds the steps and examples. Skills are agent config: a change to one is High risk, like this file.

## Design

- `design/v14/`, `design/v15/`: screenshots and feature graphics of the shipped app.
- `design/v17/`: the in-app redesign for release 17; new design work and assets for that release go here, not in `v16/`. `DESIGN.md` is the Primer-based Light/Dark token spec, and `screens/` holds the exported mockups (Stitch workflow and its gotchas: the `stitch-redesign` skill). The owner chose to keep the Primer styling despite the brand rule; visible text still follows it (no "GitHub", no "Octocat").
- `design/v17/store/`: the v17 store screenshots and listing; they reuse the v16 frame, icon and feature graphic.
- `design/v16/`: the v16 store assets and `assets.py`, the generator for the launcher icon, store icon, feature graphic and framed screenshots; `test_assets.py` checks the specs and the brand rule. Generating and checking assets: the `store-assets` skill.
- GitHub's API returns contribution colors from the light palette only. A dark theme needs a light→dark level mapping in code, not the API colors as-is.
