import io.loadify.buildlogic.lib
import io.loadify.buildlogic.libs
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.dependencies

/**
 * `:feature:*` modules: Compose UI + Hilt ViewModels + type-safe navigation routes.
 * Features see only the design system, the domain model and repository interfaces.
 */
class AndroidFeatureConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("loadify.android.library")
            pluginManager.apply("loadify.android.compose")
            pluginManager.apply("loadify.hilt")
            pluginManager.apply("org.jetbrains.kotlin.plugin.serialization")
            dependencies {
                add("implementation", project(":core:ui"))
                add("implementation", project(":core:model"))
                add("implementation", libs.lib("androidx-lifecycle-runtime-compose"))
                add("implementation", libs.lib("androidx-lifecycle-viewmodel-compose"))
                add("implementation", libs.lib("androidx-navigation-compose"))
                add("implementation", libs.lib("androidx-hilt-navigation-compose"))
                add("implementation", libs.lib("kotlinx-serialization-json"))
                add("implementation", libs.lib("kotlinx-collections-immutable"))
                add("testImplementation", project(":core:testing"))
                // SavedStateHandle(route = …) for ViewModels that read type-safe route arguments.
                add("testImplementation", libs.lib("androidx-navigation-testing"))
            }
        }
    }
}
