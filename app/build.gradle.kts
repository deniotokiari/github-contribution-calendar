import pl.deniotokiari.capital.gain.calculator.buildlogic.implementation

plugins {
    alias(libs.plugins.common.android.aplication.convention)
}

android {
    // CI release signing: the release workflow decodes the keystore and exports these.
    // Without them (local builds) the release build type stays unsigned, as before.
    val releaseKeystore = System.getenv("RELEASE_KEYSTORE_FILE")?.let(::file)?.takeIf { it.exists() }
    if (releaseKeystore != null) {
        signingConfigs {
            create("release") {
                storeFile = releaseKeystore
                storePassword = System.getenv("RELEASE_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("RELEASE_KEY_ALIAS")
                keyPassword = System.getenv("RELEASE_KEY_PASSWORD")
            }
        }
        buildTypes.getByName("release").signingConfig = signingConfigs.getByName("release")
    }

    defaultConfig {
        versionCode = 17
        versionName = "1.1.1"

        testInstrumentationRunner = "pl.deniotokiari.githubcontributioncalendar.testutil.UiTestRunner"
        // Orchestrator itself is enabled in AndroidApplicationConventionPlugin (testOptions.execution).
        testInstrumentationRunnerArguments["clearPackageData"] = "true"
        // Golden test output (actual/expected/diff PNGs) goes through Test Storage, which survives clearPackageData.
        testInstrumentationRunnerArguments["useTestStorageService"] = "true"

        vectorDrawables {
            useSupportLibrary = true
        }
    }
}

dependencies {
    implementation(libs.activity.compose)
    implementation(libs.apollo.runtime)
    implementation(libs.bundles.glance)
    implementation(libs.bundles.koin)
    implementation(libs.core.ktx)
    implementation(libs.data.store)
    implementation(libs.firebase.analytics)
    implementation(libs.firebase.config)
    implementation(libs.firebase.crashlytics)
    implementation(libs.kotlin.serialization)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.lifecycle.runtime.ktx)
    implementation(libs.material3)
    implementation(libs.material.icons.core)
    implementation(libs.navigation.compose)
    implementation(libs.ui)
    implementation(libs.ui.graphics)
    implementation(libs.ui.tooling.preview)
    implementation(libs.work)
    implementation(platform(libs.compose.bom))
    implementation(platform(libs.firebase.bom))

    debugImplementation(libs.ui.test.manifest)
    debugImplementation(libs.ui.tooling)

    // Testing dependencies
    testImplementation(libs.junit)
    testImplementation(libs.koin.test)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
    testImplementation(libs.androidx.arch.core.testing)
    testImplementation(libs.kotlin.test.junit)

    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.espresso.intents)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.rules)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.ui.test.junit4)
    androidTestImplementation(libs.koin.test)
    androidTestImplementation(libs.androidx.test.services.storage)
    // Orchestrator: execution mode is set in AndroidApplicationConventionPlugin; this supplies the util APK.
    androidTestUtil(libs.androidx.test.orchestrator)
    androidTestUtil(libs.androidx.test.services)

    implementation(project(":core:misc"))
}

apollo {
    service("github") {
        packageName.set("pl.deniotokiari.githubcontributioncalendar.service.github")
    }
}
