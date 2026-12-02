pluginManagement {
    includeBuild("build-logic")
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    // Repositories are declared once here; modules may not add their own, which
    // keeps the dependency supply chain auditable.
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "Loadify"

include(":app")
include(":feature:get")
include(":feature:queue")
include(":feature:history")
include(":feature:settings")
include(":core:ui")
include(":core:model")
include(":core:algo")
include(":core:engine")
include(":core:storage")
include(":core:data")
include(":core:download")
include(":core:update")
include(":core:testing")
