plugins {
    alias(libs.plugins.loadify.android.library)
    alias(libs.plugins.loadify.hilt)
}

// StorageWriter strategies: MediaStore, SAF tree, legacy path.
dependencies {
    api(project(":core:model"))
    implementation(project(":core:algo"))
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.documentfile)

    testImplementation(project(":core:testing"))
    androidTestImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.kotest.assertions)
}
