# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project

Android app (Kotlin, Jetpack Compose) that shows GitHub contribution calendars as home-screen widgets (Glance). Modules: `:app` and `:core:misc` (just the `Logger` interface).

Published on Google Play as **Commit Grid Widget**, applicationId `pl.deniotokiari.commitgrid` (`APPLICATION_ID` in build-logic `Libs.kt`). The namespace and Kotlin packages stay `pl.deniotokiari.githubcontributioncalendar` (`BASE_PACKAGE_NAME`). The old listing under that id was removed after a GitHub trademark claim.

**Brand rule:** nothing users see may use GitHub's name, logo, Octocat, github.com screenshots or Primer UI styling. That covers the app name, icon, strings, store title, descriptions, graphics and screenshots. The only exception is the disclaimer line in the long store description. Widget blocks keep the contribution colors the API returns; that's user data, not branding.

## Build setup

The build requires two untracked files:
- `local.properties` — only needs `sdk.dir` unless `ANDROID_HOME` is set, or Gradle fails with "SDK location not found". The GitHub token and URL are not build inputs: the app reads Remote Config keys `github_token` and `github_url` at runtime (`github_url` defaults to `https://api.github.com/graphql`; `github_token` has no default, so set it in the Firebase console before a release).
- `app/google-services.json` — Firebase config (Analytics, Crashlytics, Remote Config). Gitignored via `app/.gitignore`. The google-services plugin needs it to configure the build. Without the real one, `cp ci/placeholder-google-services.json app/google-services.json` builds and tests (what CI does for forks).

## CI and automation

CI (`ci.yml`) runs `build` (`assembleDebug`), `unit-tests` (`testDebugUnitTest`), `android-test` (`ciGroupDebugAndroidTest` on a managed emulator) and `lint` (`lintDebug` and `ktlintCheck`) on every PR and push to `main`; all four must pass. Nothing fixes a red `main` automatically. A Claude review then comments on the PR, and the agent loop may merge it without the owner. For a change, that means:

- Never edit `.github/workflows/` from an agent run (the token can't push there). Anything under `.github/` or `.claude/` (skills, settings), `.mcp.json` or this file is High risk and goes to the owner.
- Never put a secret into `BuildConfig` or resources. No build input is secret (the GitHub token comes from Remote Config at runtime), which is why CI can share its build cache.
- Don't weaken, skip or delete tests. An instrumented test for a UI behavior change is welcome but not required; nothing blocks a merge for lacking one.
- Version/signing lines, removed or ignored tests, and the agent-config paths above make a PR High risk. Build, dependency, manifest and large changes don't: the review rates them and may merge them when clean.
- Releasing: main already holds the next version (bump `versionCode`/`versionName` in `app/build.gradle.kts` only for a minor or major), then dispatch `release.yml` and approve the `release` environment (steps and recovery: the `release` skill).
- PRs run only the checks their paths need (the `changes` job; table in `.github/README.md`): `*.md`, `design/` or `.github/` (except `ci.yml` and `.github/actions/`) skip Gradle entirely, test-only changes run just that suite, and any main source or build change runs all four. Skipped checks still pass. Run the relevant checks locally: `.venv/bin/pytest -q` in `design/v16/` and `../../v16/.venv/bin/pytest -q` in `design/v17/store/` for design changes (CI never runs them). `.github/` changes get `lint.yml` (actionlint, zizmor, shellcheck), which isn't required.

How it works (workflows, the agent loop and its judge, tokens and the threat model, secrets, labels, owner controls, debugging): `.github/README.md`. Debug CI with `gh run list` and `gh run view <run-id> --log-failed` (the logs need auth).

## Commands

```bash
./gradlew assembleDebug                 # build debug APK
./gradlew testDebugUnitTest             # run unit tests (JUnit4 + MockK + Turbine + coroutines-test)
./gradlew :app:testDebugUnitTest --tests "pl.deniotokiari.githubcontributioncalendar.core.ResultTest"   # single class
./gradlew :app:testDebugUnitTest --tests "*ResultTest.someMethod"                                       # single test
./gradlew pixel6Api34DebugAndroidTest   # UI tests on a Gradle-managed emulator (needs KVM/HW accel; first run downloads the image; -PuiTest.imageSource=aosp if no ATD image for your CPU)
./gradlew ciGroupDebugAndroidTest       # same suite via the `ci` device group (what CI will run)
scripts/record-goldens.sh               # re-record golden screenshots (pixel6Api34 + swiftshader); review the PNGs, then commit
```

Golden screenshot tests (`ui/golden/` in androidTest, helper `testutil/Golden.kt`) compare renders with `app/src/androidTest/assets/goldens/*.png` and run in `android-test`. Record goldens only with `scripts/record-goldens.sh`: it uses the `pixel6Api34` managed device with `-Pandroid.testoptions.manageddevices.emulator.gpu=swiftshader_indirect`, which renders the same on a Mac and on CI. A failure writes `_actual`, `_expected` and `_diff` PNGs to `app/build/outputs/managed_device_android_test_additional_output/`. A golden change is a visual change: review the images, never re-record just to turn a check green.

`./gradlew ktlintCheck` checks formatting (rules in `.editorconfig`), `./gradlew ktlintFormat` fixes it. The `lint` CI job (required) runs `ktlintCheck` too, on every change that touches Kotlin (tests included), so run `ktlintFormat` before pushing. Android lint: `./gradlew lintDebug` (also in that required job: run it before pushing).

## Build logic

- Dependencies and SDK versions live in `gradle/libs.versions.toml`.
- `build-logic/` is an included build with convention plugins. `AndroidApplicationConventionPlugin` applies Android, Compose, serialization, Apollo, google-services and Crashlytics, and sets namespace to `BASE_PACKAGE_NAME` and applicationId to `APPLICATION_ID`. `AndroidLibraryConventionPlugin` derives a library's namespace from its Gradle path (`:core:misc` → `…githubcontributioncalendar.core.misc`). The Kotlin package `pl.deniotokiari.capital.gain.calculator.buildlogic` was copied from another project; it isn't a mistake in this one.
- AGP 9 compiles Kotlin itself (built-in Kotlin): don't apply `org.jetbrains.kotlin.android`. Configure Kotlin through the `KotlinAndroidProjectExtension` (`kotlin { compilerOptions { … } }`). KGP stays on the classpath for the compose and serialization plugins. Use only the public `com.android.build.api.dsl` types: AGP 9 removed the old `com.android.build.gradle.*` extensions and internal helpers such as `gradleLocalProperties`.
- Apollo Kotlin 5 (plugin/packages `com.apollographql.apollo`, not v3's `apollo3`) generates GraphQL client code into `pl.deniotokiari.githubcontributioncalendar.service.github` from `app/src/main/graphql/` (`schema.graphqls` + `QueryUserContribution.graphql`).

## Architecture

Layered clean architecture under `app/src/main/java/pl/deniotokiari/githubcontributioncalendar/` (`data/`, `domain/`, `ui/`, `core/`, plus `network/` for the Apollo client and `analytics/`), wired with **Koin**: `appModule`, `dataModule`, `domainModule`, `workModule` and `uiModule`, all started in `GitHubContributionCalendarApplication`. The UI is a single `MainActivity` with Compose Navigation (routes in `ui/navigation/`, screens in `ui/compose/`, `LocalNavController` provides the nav controller). Home-screen widgets are Glance; a periodic WorkManager job refreshes them. Logging goes through `core.misc.Logger`: Logcat in debug, Crashlytics in release. Analytics and Crashlytics collection are disabled in debug builds. Firebase Remote Config supplies `years`, `repeat_interval` (hours), `support_email`, `github_url` and `github_token` (no default: it must never be in the APK).

**The coding rules live in two skills, and they bind like this file** (the PR review enforces them):

- `add-data-layer`: error handling (`Result`, `catchingData`, never `runCatching`, `DataError.toDomain()`), use cases, the DataStores and their keys, the widget data flow (`WidgetRepository`, Glance state vs DataStores, `GlanceIdProvider`), WorkManager, Koin wiring, dispatchers (`AppDispatchers`, never hard-coded) and scopes (`ApplicationScope`, never `GlobalScope`), unit tests.
- `ui-test`: how instrumented tests in `app/src/androidTest/` are written (seed data with `ScenarioSeeder`, never the network). A UI change doesn't need one to merge; add one when it's cheap and guards real behavior.

Read the one that fits before writing or reviewing such code.

## Skills

`.claude/skills/` holds the how-to guides that load when a task needs them: `ui-test`, `add-data-layer`, `release`, `store-assets`, `stitch-redesign`. The agent loop's instructions are skills too, each read by its workflow from main's copy and never triggered on their own: `pr-review` (CI review and review eval; `/pr-review` reviews locally the way CI does), `issue-fix` (`agent-issue.yml`), `pr-fix` (`agent-pr-fix.yml`), `weekly-review` (`weekly-review.yml`: `angle.md` for each angle, `triage.md`), `agent-audit` (`agent-audit.yml`) and `release-notes` (`release.yml`'s notes job). This file keeps the project facts; `add-data-layer` and `ui-test` hold the coding rules (see Architecture); the other skills hold steps and examples. Skills are agent config: a change to one is High risk, like this file.

## Design

- `design/v14/`, `design/v15/`: screenshots and feature graphics of the shipped app.
- `design/v17/`: the in-app redesign for release 17; new design work and assets for that release go here, not in `v16/`. `DESIGN.md` is the Primer-based Light/Dark token spec, and `screens/` holds the exported mockups (Stitch workflow and its gotchas: the `stitch-redesign` skill). The owner chose to keep the Primer styling despite the brand rule; visible text still follows it (no "GitHub", no "Octocat").
- `design/v17/store/`: the v17 store screenshots and listing; they reuse the v16 frame, icon and feature graphic.
- `design/v16/`: the v16 store assets and `assets.py`, the generator for the launcher icon, store icon, feature graphic and framed screenshots; `test_assets.py` checks the specs and the brand rule. Generating and checking assets: the `store-assets` skill.
- GitHub's API returns contribution colors from the light palette only. A dark theme needs a light→dark level mapping in code, not the API colors as-is.
