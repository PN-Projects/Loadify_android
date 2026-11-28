plugins {
    alias(libs.plugins.loadify.jvm.library)
    alias(libs.plugins.kover)
}

// Pure-Kotlin algorithms and data structures. No Android imports.
dependencies {
    api(project(":core:model"))
}

// Line coverage on :core:algo must stay at or above 90 %.
kover {
    reports {
        verify {
            rule {
                minBound(90)
            }
        }
    }
}

tasks.named("check") {
    dependsOn("koverVerify")
}
