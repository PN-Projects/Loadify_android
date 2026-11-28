plugins {
    alias(libs.plugins.loadify.jvm.library)
    alias(libs.plugins.kotlin.serialization)
}

// Pure-Kotlin domain types shared by every layer. No Android imports.
dependencies {
    api(libs.kotlinx.coroutines.core)
    api(libs.kotlinx.serialization.json)
}
