---
name: ui-test
description: Use when writing or fixing an instrumented test in app/src/androidTest/, or when deciding whether a change to UI behavior under app/src/main/java/**/ui/ (screens, navigation, Glance widget rendering) is worth one.
---

# Instrumented UI tests

The rules below bind like `CLAUDE.md` for any instrumented test you write.

## When to add one

Optional. A change to UI behavior under `app/src/main/java/**/ui/` doesn't need an instrumented test to
merge, and neither the review nor the judge blocks on one. Add or update a test when it's cheap and guards
behavior that could regress silently. Don't weaken or delete existing tests. ViewModel logic gets JVM unit
tests in `app/src/test/`.

## Rules

- Seed data with `ScenarioSeeder`. Never the network: `UiTestRunner` starts `UiTestApplication`, whose
  Koin graph binds `FakeGitHubRemoteDataSource`, `FakeAppConfigurationRemoteDataSource`,
  `FakeGlanceIdProvider` and `NoOpAnalytics` (`testutil/TestModule.kt`).
- Find nodes by string resource, `str(R.string.x)`, never a literal. That keeps the tests valid when
  copy changes and in other locales.
- Wait with `compose.waitForText(text)` (15 s timeout), not `Thread.sleep`.
- Render widgets with `renderWidget(widgetId, size, night)`, or `renderWidgetSession` to watch
  recompositions. Check `hasText`, `hasContentDescription`, `hasProgressBar`, `imageRgbColors`.
- App data is cleared between tests (`IsolationTest` guards that), so each test seeds what it needs.
- Use fixed values from `Fixtures` (users, colors, support email) and widget ids from `TestWidgets`
  (`WITH_DATA`, `EMPTY`, `FAILING`, `UNCONFIGURED`, `LOADING`, `SETTING_UP`).

## Helpers (`app/src/androidTest/java/pl/deniotokiari/githubcontributioncalendar/testutil/`)

| Helper | What it does |
|---|---|
| `ScenarioSeeder(context).widget(user, widgetId, contributions, configured, identity)` | Writes Glance identity, the config store and the contributions cache. `contributions = null`: load fails (retry state); empty list: "no data" state |
| `launchMainActivity()` | Starts `MainActivity`; close the scenario in `@After` |
| `str(id, args)` | String from the app under test |
| `ComposeTestRule.waitForText(text)` | Waits until a node with that text exists |
| `renderWidget(...)` / `renderWidgetSession(...)` | Runs `AppWidget`'s composition and inflates the RemoteViews |

## Screen test shape

```kotlin
@RunWith(AndroidJUnit4::class)
class AboutScreenTest {
    @get:Rule val compose = createEmptyComposeRule()
    private var scenario: ActivityScenario<MainActivity>? = null

    @After fun tearDown() { scenario?.close() }

    @Test
    fun backFromAboutReturnsHome() {
        scenario = launchMainActivity()
        compose.waitForText(str(R.string.add_widget))
        compose.onNodeWithContentDescription(str(R.string.about_button_description)).performClick()
        compose.waitForText(str(R.string.short_about))
        compose.onNodeWithContentDescription(str(R.string.back_button_description)).performClick()
        compose.waitForText(str(R.string.add_widget))
    }
}
```

Widget test shape (`ui/widget/AppWidgetRenderTest.kt`):

```kotlin
@Test
fun emptyContributionsShowNoData() = runBlocking {
    seeder.widget(Fixtures.USER_EMPTY, TestWidgets.EMPTY, Contributions(emptyList()))
    val rendered = renderWidget(TestWidgets.EMPTY)
    assertTrue(rendered.hasText(context.getString(R.string.no_data_for, Fixtures.USER_EMPTY)))
}
```

For external intents (email, browser), add `IntentsRule` and stub them with
`intending(not(isInternal()))`, as `AboutScreenTest` does.

## Running

```bash
./gradlew pixel6Api34DebugAndroidTest   # local, Gradle-managed emulator (needs hardware acceleration)
./gradlew ciGroupDebugAndroidTest       # what CI runs
# no ATD image for your CPU: add -PuiTest.imageSource=aosp
```

Run it before pushing. CI's `android-test` job is required.
