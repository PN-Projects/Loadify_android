plugins {
    alias(libs.plugins.loadify.android.feature)
}

android {
    testOptions.unitTests.isIncludeAndroidResources = true
}

// History tab: paged, searchable list of finished downloads.
dependencies {
    implementation(project(":core:algo"))
    implementation(project(":core:data"))
    implementation(project(":core:download"))
    implementation(libs.androidx.paging.compose)
    testImplementation(libs.androidx.paging.testing)
}
