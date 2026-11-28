plugins {
    alias(libs.plugins.loadify.android.library)
    alias(libs.plugins.loadify.hilt)
    alias(libs.plugins.kotlin.serialization)
}

android {
    defaultConfig {
        // `./gradlew liveSmoke` runs only @LiveSmoke instrumented tests (real network, manual);
        // every other connected run excludes them.
        val live = providers.gradleProperty("loadify.liveSmoke").isPresent
        testInstrumentationRunnerArguments[if (live) "annotation" else "notAnnotation"] =
            "io.loadify.core.engine.LiveSmoke"
    }
    packaging {
        // youtubedl-android executes its native binaries from nativeLibraryDir, so they must be
        // extracted at install time (library README).
        jniLibs.useLegacyPackaging = true
    }
}

// The only module that touches youtubedl-android.
dependencies {
    api(project(":core:model"))
    implementation(project(":core:algo"))
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)

    implementation(libs.youtubedl.library)
    implementation(libs.youtubedl.ffmpeg)
    implementation(libs.youtubedl.aria2c)

    constraints {
        // Security: replace vulnerable transitive versions pulled in by youtubedl-android.
        implementation(libs.jackson.databind) {
            because("youtubedl-android pins 2.11.1 (published CVEs); its BOM aligns core/annotations")
        }
        implementation(libs.commons.io) { because("youtubedl-android pins 2.5 (published CVEs)") }
        implementation(libs.commons.compress) { because("youtubedl-android pins 1.12 (published CVEs)") }
    }

    testImplementation(project(":core:testing"))
    testImplementation(libs.okhttp.mockwebserver)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.kotest.assertions)
}
