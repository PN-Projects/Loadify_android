plugins {
    alias(libs.plugins.loadify.android.feature)
}

android {
    testOptions.unitTests.isIncludeAndroidResources = true
}

// Get → Analyzing → Options, playlist picker and batch review.
dependencies {
    implementation(project(":core:algo"))
    implementation(project(":core:data"))
    implementation(project(":core:download"))
}
