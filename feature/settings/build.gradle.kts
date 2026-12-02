plugins {
    alias(libs.plugins.loadify.android.feature)
}

android {
    testOptions.unitTests.isIncludeAndroidResources = true
}

// Settings tab, pickers, save location, engine update, About.
dependencies {
    implementation(project(":core:algo"))
    implementation(project(":core:data"))
    implementation(project(":core:download"))
    implementation(project(":core:update"))
}
