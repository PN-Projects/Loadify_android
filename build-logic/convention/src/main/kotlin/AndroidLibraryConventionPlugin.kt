import com.android.build.api.dsl.LibraryExtension
import io.loadify.buildlogic.configureAndroidCommon
import io.loadify.buildlogic.configureQuality
import io.loadify.buildlogic.enforceModuleGraph
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure

/** Android library modules (`:core:*` with Android APIs, `:feature:*` via the feature plugin). */
class AndroidLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("com.android.library")
            extensions.configure<LibraryExtension> {
                configureAndroidCommon(this)
                // Namespace derives from the Gradle path: :core:data -> io.loadify.core.data
                namespace = "io.loadify" + path.replace(':', '.')
                // Modules that need R8 keep rules ship them via consumer-rules.pro, which is
                // picked up when the file exists.
                val consumerRules = file("consumer-rules.pro")
                if (consumerRules.exists()) defaultConfig.consumerProguardFiles(consumerRules)
            }
            configureQuality()
            enforceModuleGraph()
        }
    }
}
