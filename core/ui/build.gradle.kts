plugins {
    alias(libs.plugins.loadify.android.library)
    alias(libs.plugins.loadify.android.compose)
    alias(libs.plugins.roborazzi)
}

// Design system only: tokens, typography, components, icons. No business logic.
dependencies {
    implementation(project(":core:model"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    api(libs.kotlinx.collections.immutable)
    // Thumbnails only: bounded, clearable cache; no other network use from UI.
    api(libs.coil.compose)
    implementation(libs.coil.network.okhttp)

    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
}

android {
    testOptions.unitTests.isIncludeAndroidResources = true
}
