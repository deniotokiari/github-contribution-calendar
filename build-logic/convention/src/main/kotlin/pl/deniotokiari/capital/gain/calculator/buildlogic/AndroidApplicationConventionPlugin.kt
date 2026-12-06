package pl.deniotokiari.capital.gain.calculator.buildlogic

import com.android.build.api.dsl.ApplicationExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinAndroidProjectExtension

class AndroidApplicationConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        with(pluginManager) {
            apply("com.android.application")
            apply("com.apollographql.apollo")
            apply("com.google.gms.google-services")
            apply("com.google.firebase.crashlytics")
            apply("org.jetbrains.kotlin.plugin.compose")
            apply("org.jetbrains.kotlin.plugin.serialization")
        }

        extensions.configure<ApplicationExtension> {
            namespace = BASE_PACKAGE_NAME
            compileSdk = libs.findVersion("compile-sdk").get().requiredVersion.toInt()
            compileSdkMinor = libs.findVersion("compile-sdk-minor").get().requiredVersion.toInt()

            defaultConfig {
                applicationId = APPLICATION_ID
                minSdk = libs.findVersion("min-sdk").get().requiredVersion.toInt()
                targetSdk = libs.findVersion("target-sdk").get().requiredVersion.toInt()
            }

            buildTypes {
                release {
                    isMinifyEnabled = true
                    isShrinkResources = true
                    isDebuggable = false
                    proguardFiles(
                        getDefaultProguardFile("proguard-android-optimize.txt"),
                        "proguard-rules.pro",
                    )
                }
            }

            compileOptions {
                sourceCompatibility = JavaVersion.VERSION_17
                targetCompatibility = JavaVersion.VERSION_17
            }

            buildFeatures {
                compose = true
                buildConfig = true
            }

            packaging {
                resources {
                    excludes += "/META-INF/{AL2.0,LGPL2.1}"
                }
            }

            testOptions {
                // Needs androidTestUtil(orchestrator) and clearPackageData in app/build.gradle.kts.
                execution = "ANDROIDX_TEST_ORCHESTRATOR"
                animationsDisabled = true
                managedDevices {
                    localDevices.create("pixel6Api34") {
                        device = "Pixel 6"
                        apiLevel = 34
                        systemImageSource = providers.gradleProperty("uiTest.imageSource").getOrElse("aosp-atd")
                    }
                    groups.create("ci") { targetDevices.add(localDevices.getByName("pixel6Api34")) }
                }
            }
        }

        extensions.configure<KotlinAndroidProjectExtension> {
            compilerOptions {
                jvmTarget.set(JvmTarget.JVM_17)
            }
        }
    }
}
