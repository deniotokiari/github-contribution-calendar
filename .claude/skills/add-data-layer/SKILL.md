---
name: add-data-layer
description: Use when writing or reviewing code in data/, domain/, core/, work/ or a ViewModel under app/src/main/java/pl/deniotokiari/githubcontributioncalendar/ - data sources, DataStores, repositories, use cases, Koin modules, the widget data flow, WorkManager workers, dispatchers and coroutine scopes - or when tempted to throw across layers, use runCatching, hard-code Dispatchers, use GlobalScope, or return Pair/Triple.
---

# Data, domain and widget code: the project's rules

These rules bind like `CLAUDE.md`: the PR review enforces them.

## Error handling

No exceptions cross a layer boundary. Every layer returns `core/Result<V, E>` (`Success` / `Failed`),
chained with `flatMap`, `mapSuccess`, `mapFailure`, `fold`.

| Layer | Returns | Rules |
|---|---|---|
| Data source / repository (`data/`) | `Result<T, DataError>` | Wrap calls in `catchingData { … }` (`core/CatchingData.kt`). Never `runCatching` in the data layer: it swallows `CancellationException`, and `catchingData` rethrows it |
| Store (DataStore) | `Result<…, DataError>` | Parse persisted entries one at a time and log a bad one through `core.misc.Logger`, so one malformed entry doesn't hide the rest. `fromLocalModel` returns null for a missing or malformed value |
| Use case (`domain/usecase/`) | `Result<T, DomainError>` | Implement `core/UseCase<Params, Result>` (suspend `invoke`) or `FlowUseCase`. Map errors with `DataError.toDomain()`: `.mapFailure { it.toDomain() }` |
| Model | named classes | Use named types (`StoredWidgetConfiguration`, `UserName`, `WidgetId`), never `Pair` or `Triple` |

```kotlin
// data/repository/AppConfigurationRepository.kt
fun getSupportEmail(): Result<String, DataError> =
    catchingData { appConfigurationRemoteDataSource.getSupportEmail() }

// domain/usecase/GetSupportEmailUseCase.kt
class GetSupportEmailUseCase(
    private val appConfigurationRepository: AppConfigurationRepository,
) : UseCase<Unit, Result<Email, DomainError>> {
    override suspend fun invoke(params: Unit): Result<Email, DomainError> =
        appConfigurationRepository
            .getSupportEmail()
            .mapFailure { it.toDomain() }
            .mapSuccess(::Email)
}
```

## Contributions data

- `GitHubService` (Apollo) fetches contribution-day colors for a date range.
  `GitHubRemoteDataSource.getDateRangesFor` splits the Remote Config `years` into rolling 365-day ranges
  (the API's one-year limit), one query each, oldest first: the last range covers the 365 days ending at
  "now", and each earlier one ends right before the next starts. Timestamps are sent without an offset,
  which the API reads as UTC. The results are flattened into a single color list.
- Two Preferences DataStores, injected by Koin qualifier: `named("contribution")` caches contributions
  per user (`GitHubLocalDataSource`), and `named("widgetConfiguration")` stores per-widget config under
  the key `"<userName>:<widgetId>"` (`WidgetConfigurationDataStore`). A key or format change needs a
  migration (High risk).

## Widgets

- `WidgetRepository` is the domain's only entry point for widgets: glance ids and user names, render
  triggers (`updateWidget` / `updateAllWidgets`) and per-widget config.
- The app DataStores are the single source of truth for config and contributions. `WidgetDataSource`
  keeps only the Glance widget state identity (`AppWidget.USER_NAME_KEY`, `WIDGET_ID_KEY`) and triggers
  re-renders. `AppWidget.provideGlance` reads config and contributions from the repositories, so a use
  case writes the DataStores and then calls `updateWidget`. Don't put config or colors into Glance
  state. Old installs still hold unused `config` / `colors` keys in their Glance state; nothing reads
  them.
- `WidgetDataSource` looks up glance ids through `GlanceIdProvider`, never `GlanceAppWidgetManager`
  directly: the manager's static initializer needs `android.app.ActivityThread`, so it can't be mocked in
  JVM unit tests.
- Flow: `AppWidgetReceiver` (Glance) → `AppWidgetConfigurationActivity` / ViewModel runs
  `SetUpWidgetUseCase` (fetch contributions → write Glance state and config store → update widget) and
  schedules `UpdateAppWidgetWorker`.

## WorkManager

`UpdateAppWidgetWorker` is a unique periodic job that runs `UpdateAllWidgetsUseCase` on the Remote
Config interval (`repeat_interval`, hours). WorkManager's default initializer is removed in the
manifest, and workers are built by Koin's `workManagerFactory()` (`workerOf`). Change the unique work
name, policy, interval or constraints only on purpose, and say why in the PR.

## Wiring, dispatchers and scopes

- Use cases: `factoryOf(::MyUseCase)` in `domain/DomainModule.kt`. Data sources and repositories:
  `data/DataModule.kt`. ViewModels: `viewModelOf` in the UI module.
- ViewModels launch background work on the injected `AppDispatchers.background`, never a hard-coded
  `Dispatchers.Default` (or any other `Dispatchers.*`).
- Work that must outlive a screen (widget setup after the configuration activity closes) runs in the
  injected `ApplicationScope`, never `GlobalScope`.

## Tests

Each new use case or repository gets a JVM test in `app/src/test/` (JUnit4, MockK, Turbine,
coroutines-test) covering both the Success and the Failed path; see `GetSupportEmailUseCaseTest`
(given / when / then). Tests pass `MainDispatcherRule` (`testutil/`) dispatchers and
`runTest(rule.dispatcher)`, so delays run on virtual time.

```bash
./gradlew :app:testDebugUnitTest --tests "*GetSupportEmailUseCaseTest"
```
