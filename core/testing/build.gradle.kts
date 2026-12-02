plugins {
    alias(libs.plugins.loadify.android.library)
}

// Fakes and test rules shared by every module's tests.
dependencies {
    api(project(":core:model"))
    api(project(":core:engine"))
    api(project(":core:data"))
    api(project(":core:storage"))
    api(project(":core:download"))
    api(project(":core:update"))
    api(libs.kotlinx.coroutines.test)
    api(libs.junit4)
}
