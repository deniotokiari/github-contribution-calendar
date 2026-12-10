# PR review guidelines

The Claude review in `.github/workflows/ci.yml` follows this file (its steps and output shape are in `.claude/skills/pr-review/SKILL.md`). Edit it to change what the review
looks for; no workflow change needed. Project facts (architecture, brand rule, build setup) are in
`CLAUDE.md`; the coding rules (error handling, widget data flow, WorkManager, dispatchers, UI tests) are in
the `add-data-layer` and `ui-test` skills under `.claude/skills/`.

Your result also drives the agent loop: blocker and should-fix findings become review threads that
block an automatic merge until they're resolved, and a High risk stops the merge for the owner. The
judge raises risk to High on its own for what it can recognize without a model (`.github/`, `CLAUDE.md`,
`.claude/`, `.mcp.json`, manifest, R8 rules, build-logic, Gradle wrapper, `gradle.properties`, GraphQL, golden screenshots, version/signing lines,
new dependencies/plugins/repositories, Dependabot majors, fewer or ignored tests, diffs over 400 lines
outside tests); the rest of the rubric is yours to apply. Don't lower your risk because the judge may
raise it: judge the change yourself.

## Severity

- **blocker**: will break users, data, the release or the brand rule. Must be fixed before merge.
- **should-fix**: a real defect or a design problem that will cost later. Fix now unless there's a reason.
- **consider**: a worthwhile improvement; fine to skip.

Don't raise formatting, naming taste or anything a formatter would fix.

## Risk rubric

- **Low**: docs, tests, refactors with no behavior change and good test coverage, isolated UI tweaks.
- **Medium**: new behavior in one layer, dependency minor/patch bumps, new screens, changes to error
  handling, anything without tests that touches data or domain code.
- **High**: anything on this list:
  - Widget state vs DataStore drift: Glance widget state (`AppWidget.*_KEY`) and the DataStores are two
    copies; a change that updates one but not the other.
  - DataStore key or format changes (`"<userName>:<widgetId>"`, serialized config/colors) without a
    migration: existing installs lose widgets or crash on upgrade.
  - WorkManager: unique periodic work name, policy, interval or constraints; workers that can't be built
    by Koin's `workManagerFactory()`.
  - GraphQL query, schema or Remote Config keys (`years`, `repeat_interval`, `support_email`) and their
    defaults.
  - R8/ProGuard and kotlinx.serialization: classes that need keep rules, renamed serialized fields.
  - Manifest: permissions, exported components, receivers, initializers.
  - Background work, network or wakeups that cost battery or data.
  - Major dependency upgrades, Gradle/AGP/Kotlin version changes, build-logic changes.
  - Release signing, `versionCode`/`versionName`, CI workflows, `CLAUDE.md` (it steers the agents and
    this review).
  - Anything users see that could break the brand rule.

## Kotlin

- Null safety: no `!!` on values that can be null at runtime; no platform types leaking.
- Prefer immutable data (`val`, read-only collections, `data class`/`value class`) and exhaustive `when`
  over sealed types.
- No swallowed exceptions; `runCatching` must not hide `CancellationException` in suspend code.
- Extension functions and scope functions used for clarity, not cleverness.

## Coroutines and Flow

- Structured concurrency: no `GlobalScope`, no unscoped `CoroutineScope()`; ViewModels use
  `viewModelScope`, workers use `CoroutineWorker`.
- Dispatchers: blocking IO off the main thread; dispatchers injected where tests need control.
- Flows collected lifecycle-aware in UI (`collectAsStateWithLifecycle`); `stateIn`/`shareIn` with a
  sensible `SharingStarted`.
- Cancellation respected; no `runBlocking` in app code.

## Android, Compose and Glance

- Compose: state hoisted, stable parameters, no work or allocation in composition that belongs in
  `remember`/ViewModel, side effects in the right effect API, previews still compile.
- Lifecycle and configuration changes: state survives rotation/process death where users would expect it.
- Glance: widget updates go through the widget state and trigger a re-render; sizes, empty and error
  states handled; no heavy work in `provideGlance`.
- Strings in resources, not hardcoded; content descriptions for icons; dark theme (API colors are the
  light palette only, see CLAUDE.md).
- No context or view leaks (activities held in singletons, Koin `single` holding an Activity).

## Architecture and patterns

- Layers: UI → domain (use cases) → data. UI doesn't call data sources; domain doesn't import Android or
  data types.
- Dependency direction: code in `data/`, `domain/`, `ui/` etc. doesn't import from the app root files
  (`AppModule.kt`, the `Application` class); shared constants live with the layer that owns them. A new
  import against that direction is at least a `consider`.
- Errors: no exceptions across layers. Data returns `Result<V, DataError>` via `runCatching { }.fold(…)`;
  domain maps to `DomainError`; chain with `flatMap`/`mapSuccess`/`mapFailure`/`fold`.
- Use cases implement `UseCase`/`FlowUseCase`, do one thing, and are registered in `domainModule`.
- Koin: new classes wired in the right module (`appModule`, `dataModule`, `domainModule`, `workModule`,
  `uiModule`), correct scope (`single` vs `factory`), ViewModels via `viewModelOf`.
- SOLID and DRY within reason: a class with one reason to change, dependencies on abstractions where tests
  need them, no copy-paste of logic that already exists. Don't push abstraction the change doesn't need.
- Logging through `core.misc.Logger`, never `println`/`Log` directly.

## Tests

- New or changed behavior in domain/data code has unit tests (JUnit4, MockK, Turbine, coroutines-test).
- Tests check behavior, not implementation details; one reason to fail each.
- Tests aren't weakened, skipped or deleted to make CI pass.
- Coroutine tests use `runTest` and test dispatchers, no real delays.
- A change to UI behavior (`ui/` except `ui/viewmodel/` and `ui/theme/`) needs an instrumented
  test in `app/src/androidTest`. The judge adds that finding itself (`.github/scripts/ui-test-gap.sh`, for
  `ui/` changes except `ui/viewmodel/` and `ui/theme/` without an androidTest change), so don't post a thread
  for a missing UI test. A golden screenshot (`app/src/androidTest/assets/goldens/*.png`) doesn't count as
  that test.
- Golden screenshots are reference images of the UI. A PR that changes one changes what the app looks
  like: say what changed visually and whether the PR means to change it. A golden re-recorded with no UI
  change in the PR, or only to turn `android-test` green, is a blocker.
- Do judge the UI tests the PR does include: they use the testutil fakes and helpers (`ScenarioSeeder`,
  `waitForText`/`ComposeTestHelpers`, `renderWidget`), no network, no sleeps, string resources instead of
  hard-coded text, and they pin the changed behavior. A test that can't fail is a finding.

## Out of scope

- Code the PR didn't change, unless the change makes it wrong.
- Generated Apollo code.
