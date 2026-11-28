// Root build: declares plugin versions once (apply false) so every module
// resolves the same plugin classpath. No cross-project configuration here;
// shared setup lives in build-logic convention plugins.
plugins {
    base
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.android.test) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.compose.compiler) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.room) apply false
    alias(libs.plugins.detekt) apply false
    alias(libs.plugins.ktlint) apply false
    alias(libs.plugins.kover) apply false
    alias(libs.plugins.roborazzi) apply false
}

// `./gradlew check` also runs build-logic's own tests (the module-graph rules).
tasks.named("check") {
    dependsOn(gradle.includedBuild("build-logic").task(":convention:check"))
}

// `./gradlew liveSmoke` runs the @LiveSmoke instrumented tests against real sites on a
// connected device. Manual only; never part of `check` or CI.
tasks.register<Exec>("liveSmoke") {
    group = "verification"
    description = "Runs live-site smoke tests on a connected device (manual, never CI)."
    // Absolute path: Exec does not search the working directory for a bare "gradlew.bat" on Windows.
    val wrapper = if (System.getProperty("os.name").startsWith("Windows")) "gradlew.bat" else "gradlew"
    workingDir = rootDir
    commandLine(
        rootDir.resolve(wrapper).absolutePath,
        ":core:engine:connectedDebugAndroidTest",
        ":app:connectedDebugAndroidTest",
        "-Ploadify.liveSmoke=true",
    )
}
