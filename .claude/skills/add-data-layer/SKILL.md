---
name: add-data-layer
description: Use when adding or changing a data source, DataStore store, repository, use case or Koin module under app/src/main/java/pl/deniotokiari/githubcontributioncalendar/ (data/, domain/, core/), when handling errors across layers, or when tempted to throw, use runCatching, or return Pair/Triple from the data layer.
---

# Data and domain layer pattern

No exceptions cross a layer boundary. Every layer returns `core/Result<V, E>` (`Success` / `Failed`),
chained with `flatMap`, `mapSuccess`, `mapFailure`, `fold`.

## By layer

| Layer | Returns | Rules |
|---|---|---|
| Data source / repository (`data/`) | `Result<T, DataError>` | Wrap calls in `catchingData { … }` (`core/CatchingData.kt`). Never `runCatching`: it swallows `CancellationException`, and `catchingData` rethrows it |
| Store (DataStore) | `Result<…, DataError>` | Parse persisted entries one at a time and log a bad one through `core.misc.Logger`, so one malformed entry doesn't hide the rest. `fromLocalModel` returns null for a missing or malformed value |
| Use case (`domain/usecase/`) | `Result<T, DomainError>` | Implement `core/UseCase<Params, Result>` (suspend `invoke`) or `FlowUseCase`. Map errors with `.mapFailure { it.toDomain() }` |
| Model | named classes | Use named types (`StoredWidgetConfiguration`, `UserName`, `WidgetId`), never `Pair` or `Triple` |

## Example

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

## Wiring (Koin)

- Use cases: `factoryOf(::MyUseCase)` in `domain/DomainModule.kt`.
- Data sources and repositories: `data/DataModule.kt`. The two Preferences DataStores are injected by
  qualifier: `named("contribution")` (contributions per user) and `named("widgetConfiguration")`
  (config under `"<userName>:<widgetId>"`).
- ViewModels: `viewModelOf` in the UI module. Background work goes on the injected
  `AppDispatchers.background`, and work that must outlive a screen on the injected `ApplicationScope`.

## Widgets

`WidgetRepository` is the domain's only entry point for widgets. The app DataStores are the single
source of truth for config and contributions, so a use case writes them and then calls `updateWidget`.
Don't put config or colors into Glance state. Look up glance ids through `GlanceIdProvider`, never
`GlanceAppWidgetManager`, which can't be mocked in JVM tests.

## Tests

Each new use case or repository gets a JVM test in `app/src/test/` (JUnit4, MockK, Turbine,
coroutines-test) covering both the Success and the Failed path. See `GetSupportEmailUseCaseTest`
(given / when / then). Code that delays: use `MainDispatcherRule` and `runTest(rule.dispatcher)`.

```bash
./gradlew :app:testDebugUnitTest --tests "*GetSupportEmailUseCaseTest"
```

## High risk: goes to the owner

A DataStore key or format change without a migration, a GraphQL query or schema change, a Remote Config
key or default change, a new dependency.
