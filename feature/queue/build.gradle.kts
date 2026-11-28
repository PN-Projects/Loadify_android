plugins {
    alias(libs.plugins.loadify.android.feature)
}

android {
    testOptions.unitTests.isIncludeAndroidResources = true
}

// Active tab: running cards, waiting list, failures.
dependencies {
    implementation(project(":core:algo"))
    implementation(project(":core:data"))
    implementation(project(":core:download"))
}
