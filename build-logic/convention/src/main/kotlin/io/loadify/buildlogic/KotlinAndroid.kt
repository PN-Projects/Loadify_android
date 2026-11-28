package io.loadify.buildlogic

import com.android.build.api.dsl.CommonExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Project
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile

/** Shared Android settings for application and library modules. */
internal fun Project.configureAndroidCommon(extension: CommonExtension) {
    extension.apply {
        compileSdk = LoadifySdk.COMPILE
        compileSdkMinor = LoadifySdk.COMPILE_MINOR
        defaultConfig.apply {
            minSdk = LoadifySdk.MIN
            testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        }
        compileOptions.apply {
            sourceCompatibility = JavaVersion.VERSION_17
            targetCompatibility = JavaVersion.VERSION_17
        }
        lint.apply {
            // Lint warnings are errors. Version-freshness checks are disabled
            // because versions are pinned deliberately in the catalog.
            warningsAsErrors = true
            abortOnError = true
            checkDependencies = false
            disable += setOf(
                "GradleDependency",
                "NewerVersionAvailable",
                "AndroidGradlePluginVersion",
                "OldTargetApi",
            )
        }
        testOptions.apply {
            unitTests.isIncludeAndroidResources = true
        }
        packaging.resources.excludes += setOf(
            "/META-INF/{AL2.0,LGPL2.1}",
            "/META-INF/LICENSE.md",
            "/META-INF/LICENSE-notice.md",
        )
    }
    configureKotlinCompiler()
    addAndroidUnitTestDependencies()
    // KSP/Hilt generate test source directories even in modules that have no tests yet, which
    // trips Gradle 9's "no tests discovered" guard. Real test discovery is still verified by the
    // per-module test counts in CI reports.
    tasks.withType<Test>().configureEach {
        failOnNoDiscoveredTests.set(false)
    }
}

/** Kotlin compiler settings shared by Android and JVM modules. */
internal fun Project.configureKotlinCompiler() {
    tasks.withType<KotlinJvmCompile>().configureEach {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
            allWarningsAsErrors.set(true)
        }
    }
}

/**
 * Android local unit tests run on JUnit 4 because Robolectric (Room, Compose screenshot tests)
 * requires it; kotest supplies assertions and property testing on top.
 */
private fun Project.addAndroidUnitTestDependencies() {
    dependencies {
        add("testImplementation", libs.lib("junit4"))
        add("testImplementation", libs.lib("kotest-assertions"))
        add("testImplementation", libs.lib("kotest-property"))
        add("testImplementation", libs.lib("kotlinx-coroutines-test"))
        add("testImplementation", libs.lib("turbine"))
        add("testImplementation", libs.lib("robolectric"))
        add("androidTestImplementation", libs.lib("androidx-test-ext-junit"))
        add("androidTestImplementation", libs.lib("androidx-test-runner"))
    }
}
