plugins {
    alias(libs.plugins.loadify.android.library)
    alias(libs.plugins.loadify.hilt)
    alias(libs.plugins.kotlin.serialization)
}

// In-app updates from the project's GitHub Releases: check, download, verify, hand to Android's
// package installer. Talks to GitHub and PackageInstaller only.
dependencies {
    api(project(":core:model"))
    implementation(project(":core:algo"))
    implementation(project(":core:data"))
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)

    testImplementation(project(":core:testing"))
    testImplementation(libs.okhttp.mockwebserver)
}
