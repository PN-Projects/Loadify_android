import io.loadify.buildlogic.configureKotlinCompiler
import io.loadify.buildlogic.configureQuality
import io.loadify.buildlogic.enforceModuleGraph
import io.loadify.buildlogic.lib
import io.loadify.buildlogic.libs
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.api.tasks.testing.Test
import org.gradle.jvm.toolchain.JavaLanguageVersion
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.withType

/** Pure-Kotlin modules (`:core:model`, `:core:algo`): no Android, JUnit 5 + kotest-property. */
class JvmLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("org.jetbrains.kotlin.jvm")
            extensions.configure<JavaPluginExtension> {
                toolchain.languageVersion.set(JavaLanguageVersion.of(17))
            }
            configureKotlinCompiler()
            dependencies {
                add("testImplementation", platform(libs.lib("junit-bom")))
                add("testImplementation", libs.lib("junit-jupiter"))
                add("testRuntimeOnly", libs.lib("junit-platform-launcher"))
                add("testImplementation", libs.lib("kotest-assertions"))
                add("testImplementation", libs.lib("kotest-property"))
                add("testImplementation", libs.lib("kotlinx-coroutines-test"))
            }
            tasks.withType<Test>().configureEach {
                useJUnitPlatform()
            }
            configureQuality()
            enforceModuleGraph()
        }
    }
}
