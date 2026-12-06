// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    alias(libs.plugins.com.android.application) apply false
    alias(libs.plugins.com.google.gms.google.services) apply false
    alias(libs.plugins.com.google.firebase.crashlytics) apply false
    alias(libs.plugins.compose.compiler) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.com.apollographql.apollo) apply false
    alias(libs.plugins.ktlint) apply false
}

// `./gradlew ktlintCheck` checks formatting, `./gradlew ktlintFormat` fixes it.
subprojects {
    apply(plugin = "org.jlleitschuh.gradle.ktlint")
}
