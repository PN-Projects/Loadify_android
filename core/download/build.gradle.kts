plugins {
    alias(libs.plugins.loadify.android.library)
    alias(libs.plugins.loadify.hilt)
}

// Foreground service, scheduler, job runner, notifications.
dependencies {
    api(project(":core:model"))
    api(project(":core:data"))
    // ProbeRepository takes WebUrl (core:algo) in its public API.
    api(project(":core:algo"))
    implementation(project(":core:engine"))
    implementation(project(":core:storage"))
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.core.ktx)

    testImplementation(project(":core:testing"))
}
