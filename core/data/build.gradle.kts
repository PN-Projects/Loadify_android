plugins {
    alias(libs.plugins.loadify.android.library)
    alias(libs.plugins.loadify.hilt)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.room)
}

// Room + DataStore + repositories + local logging.
dependencies {
    api(project(":core:model"))
    implementation(project(":core:algo"))
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    api(libs.androidx.paging.runtime)
    implementation(libs.androidx.datastore.preferences)

    testImplementation(project(":core:testing"))
    testImplementation(libs.androidx.paging.testing)
    testImplementation(libs.androidx.test.ext.junit)
}

room {
    // Exported schemas are committed and drive migration tests.
    schemaDirectory("$projectDir/schemas")
}
